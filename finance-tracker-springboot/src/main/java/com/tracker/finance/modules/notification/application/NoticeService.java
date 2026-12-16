package com.tracker.finance.modules.notification.application;

import com.tracker.finance.modules.identity.application.ActorContext;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.modules.workspace.application.NotificationAudience;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public final class NoticeService {
    public record NoticeView(UUID id,String type,String title,String path,Instant createdAt,Instant readAt) {}
    public record NoticePage(List<NoticeView> items,String nextCursor) {}
    private final NoticeStore store; private final NotificationPreferenceStore preferences; private final NotificationAudience audience;
    private final Map<String,NoticeSource> sources=new HashMap<>(); private final ActorContext actors; private final CommandExecutor commands;
    private final JobStore jobs; private final ObjectProvider<CursorCodec> cursors; private final Clock clock; private final TransactionTemplate tx;
    public NoticeService(NoticeStore store,NotificationPreferenceStore preferences,NotificationAudience audience,List<NoticeSource> sources,
            ActorContext actors,CommandExecutor commands,JobStore jobs,ObjectProvider<CursorCodec> cursors,Clock clock,PlatformTransactionManager manager) {
        this.store=store;this.preferences=preferences;this.audience=audience;this.actors=actors;this.commands=commands;this.jobs=jobs;this.cursors=cursors;this.clock=clock;tx=new TransactionTemplate(manager);tx.setTimeout(15);
        for(var source:sources)for(String type:source.types())if(this.sources.put(type,source)!=null)throw new IllegalArgumentException("Duplicate notice source");
    }
    public JobHandler handler(String type) {
        return new JobHandler() { public String type(){return type;} public JobStore.Weight weight(){return JobStore.Weight.LIGHT;}
            public void handle(UUID reference,JobStore.Lease lease){fanout(type,reference,lease);} };
    }
    public void fanout(String type,UUID reference,JobStore.Lease lease) {
        var source=sources.get(type); if(source==null)throw new IllegalArgumentException("Unregistered notice source");
        var hint=source.resolve(type,reference).orElse(null);if(hint==null)return;
        var members=hint.workspace()==null?List.of(new NotificationAudience.Member(hint.recipient(),0)):audience.members(hint.workspace(),hint.happenedAt());
        for(var member:members)tx.executeWithoutResult(status->{
            // Same identity-before-job order as private purge; fence only after obtaining both.
            var recipient=store.lockRecipient(member.user()).orElse(null);if(recipient==null)return;jobs.requireOwned(lease);
            var event=source.resolve(type,reference).orElse(null);
            if(event==null||event.happenedAt().isBefore(clock.instant().minus(Duration.ofDays(30)))||!source.permits(event,member.user()))return;
            if(event.workspace()!=null&&!audience.current(event.workspace(),member.user(),member.version()))return;
            if(member.user().equals(event.actor()))return;
            var settings=preferences.loadOrCreate(member.user()).settings();
            if(!settings.inAppOptional()&&!settings.emailDigest())return;
            Instant now=clock.instant();
            store.insert(new NoticeStore.Notice(UUID.randomUUID(),0,member.user(),recipient.securityVersion(),event.workspace(),event.workspace()==null?null:member.version(),
                type,reference,event.version(),settings.inAppOptional(),settings.emailDigest(),now,now.plus(Duration.ofDays(90)),null));
        });
    }
    /** Caller holds the recipient identity lock; used before every read and digest provider call. */
    public Optional<NoticeSource.Event> visible(NoticeStore.Notice notice,NoticeStore.Recipient recipient,boolean email) {
        var saved=preferences.find(recipient.id());if(saved.isEmpty())return Optional.empty();var setting=saved.get().settings();
        if(email?(!notice.emailEligible()||!setting.emailDigest()):(!notice.inApp()||!setting.inAppOptional()))return Optional.empty();
        return authorized(notice,recipient);
    }
    public Optional<NoticeSource.Event> authorized(NoticeStore.Notice notice,NoticeStore.Recipient recipient) {
        if(!notice.user().equals(recipient.id())||notice.securityVersion()!=recipient.securityVersion()||!notice.expiresAt().isAfter(clock.instant()))return Optional.empty();
        if(notice.workspace()!=null&&!audience.current(notice.workspace(),recipient.id(),notice.membershipVersion()))return Optional.empty();
        var source=sources.get(notice.type());if(source==null)return Optional.empty();
        return source.resolve(notice.type(),notice.reference()).filter(e->e.version()>=notice.version()&&Objects.equals(e.workspace(),notice.workspace())&&source.permits(e,recipient.id()));
    }
    private PlatformException missing(){return new PlatformException(404,"RESOURCE_NOT_FOUND","This notification is unavailable.");}
    private NoticeView view(NoticeStore.Notice n,NoticeSource.Event e){return new NoticeView(n.id(),n.type(),e.title(),e.path(),n.createdAt(),n.readAt());}
    public NoticePage list(boolean unread,String cursor,Integer requested) {
        return tx.execute(status->{
            UUID user=actors.requireVerified();var recipient=store.lockRecipient(user).orElseThrow(this::missing);
            int limit=CursorCodec.limit(requested);String scope="notifications:"+user+":"+unread;
            long before=Long.MAX_VALUE;
            if(cursor!=null)try{before=Long.parseLong(cursors.getObject().decode(scope,cursor));if(before<1)throw new NumberFormatException();}
                catch(NumberFormatException ex){throw PlatformException.invalid("INVALID_CURSOR");}
            var rows=store.page(user,before,unread,limit+1,clock.instant());var items=new ArrayList<NoticeView>();
            for(var n:rows.stream().limit(limit).toList())visible(n,recipient,false).ifPresent(e->items.add(view(n,e)));
            String next=rows.size()>limit?cursors.getObject().encode(scope,Long.toString(rows.get(limit-1).sequence())):null;
            return new NoticePage(List.copyOf(items),next);
        });
    }
    private NoticeStore.Notice owned(UUID user,UUID id) {
        var recipient=store.lockRecipient(user).orElseThrow(this::missing);var n=store.find(user,id).orElseThrow(this::missing);
        visible(n,recipient,false).orElseThrow(this::missing);return n;
    }
    public NoticeView read(UUID id,RequestCommand command) {
        UUID user=tx.execute(status->actors.requireVerified());
        commands.execute(new CommandExecutor.Intent(user,command.key(),"NOTICE_READ",null,command.digest()),()->{actors.requireVerified();owned(user,id);},
            ()->{store.read(user,id,clock.instant());return new ResourceReference("NOTIFICATION",id);});
        return tx.execute(status->{actors.requireVerified();var n=owned(user,id);return view(n,visible(n,store.lockRecipient(user).orElseThrow(this::missing),false).orElseThrow(this::missing));});
    }
}
