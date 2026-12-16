package com.tracker.finance.modules.freelance.application;

import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.modules.workspace.application.WorkspaceAccess;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.*;
import java.time.*;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public final class FreelanceAccess {
    private final WorkspaceAccess access;
    private final CommandExecutor commands;
    private final TransactionTemplate tx;
    private final AuditWriter audit;
    private final OutboxWriter outbox;
    private final Clock clock;
    private final FreelanceStore store;
    private final ObjectProvider<CursorCodec> cursors;
    public FreelanceAccess(WorkspaceAccess access,CommandExecutor commands,PlatformTransactionManager manager,
            AuditWriter audit,OutboxWriter outbox,Clock clock,FreelanceStore store,ObjectProvider<CursorCodec> cursors){
        this.access=access; this.commands=commands; this.audit=audit; this.outbox=outbox; this.clock=clock; this.store=store; this.cursors=cursors;
        tx=new TransactionTemplate(manager);tx.setTimeout(30);
    }
    UUID actor(){return Identifiers.uuid(SecurityContextHolder.getContext().getAuthentication().getName());}
    private void authorize(UUID w,boolean write){
        var g=write?access.requireOwner(w):access.requireMember(w);
        if(!"FREELANCE".equals(g.kind()) || !"OWNER".equals(g.role()))
            throw new PlatformException(404,"RESOURCE_NOT_FOUND","This freelance area is unavailable.");
    }
    <T> T read(UUID w,Supplier<T> effect){return tx.execute(status->{authorize(w,false);return effect.get();});}
    <T> T edit(UUID w,Supplier<T> effect){return tx.execute(status->{authorize(w,true);return effect.get();});}
    UUID command(UUID w,String operation,RequestCommand request,Supplier<UUID> effect){
        var intent=new CommandExecutor.Intent(actor(),request.key(),operation,w,request.digest());
        return commands.execute(intent,()->authorize(w,true),()->new ResourceReference(operation,effect.get())).resource().id();
    }
    void changed(String type,String action,UUID id,long version){
        audit.append(actor(),action,new ResourceReference(type,id),UUID.randomUUID());
        outbox.append(action,id,version,id);
    }
    LocalDate today(UUID w){return LocalDate.now(clock.withZone(store.zone(w)));}
    static PlatformException conflict(String code,String message){return new PlatformException(409,code,message);}
    UUID after(String scope,String cursor){return cursor==null?null:Identifiers.uuid(cursors.getObject().decode(actor()+":"+scope,cursor));}
    String cursor(String scope,UUID id){return cursors.getObject().encode(actor()+":"+scope,id.toString());}
}
