package com.tracker.finance.modules.privacy.application;
import static com.tracker.finance.modules.privacy.application.PrivacyViews.*;
import com.tracker.finance.modules.identity.application.ActorContext;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.modules.workspace.application.WorkspaceAccess;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.RequestCommand;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
@Service public final class PrivacyService {
 private final PrivacyStore store;private final ObjectProvider<DeletionManifest> manifests;private final ActorContext actors;private final WorkspaceAccess areas;private final CommandExecutor commands;private final TransactionTemplate tx;
 public PrivacyService(PrivacyStore store,ObjectProvider<DeletionManifest> manifests,ActorContext actors,WorkspaceAccess areas,CommandExecutor commands,PlatformTransactionManager manager){this.store=store;this.manifests=manifests;this.actors=actors;this.areas=areas;this.commands=commands;tx=new TransactionTemplate(manager);tx.setTimeout(30);}
 public Preview preview(){return tx.execute(s->store.preview(actors.requireVerified()));}
 private UUID hint(){return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());}
 public DeletionReceipt delete(Deletion input,RequestCommand command){
  UUID user=hint();commands.execute(new CommandExecutor.Intent(user,command.key(),"PRIVACY_DELETE",null,command.digest()),()->{actors.requireVerified();actors.requireRecent();},()->{
   DeletionReceipt receipt=store.begin(user,input);manifest().record(new DeletionManifest.Entry(user,receipt.requestId(),"USER",receipt.requestedAt(),receipt.requestedAt(),receipt.purgeDueAt(),null));return new ResourceReference("DELETION",receipt.requestId());
  });return store.status(input.receiptToken());
 }
 public ClosureView close(UUID workspace,Closure input,RequestCommand command){
  UUID actor=hint();commands.execute(new CommandExecutor.Intent(actor,command.key(),"WS_CLOSE",workspace,command.digest()),()->{
   actors.requireRecent();var grant=areas.requireMember(workspace);if(!grant.role().equals("OWNER"))throw new PlatformException(403,"OWNER_REQUIRED","Only the area owner can do this.");
  },()->{ClosureView receipt=store.close(workspace,actor,input);manifest().record(store.entry("WORKSPACE",workspace));return new ResourceReference("CLOSURE",workspace);});
  return tx.execute(s->{areas.requireMember(workspace);return store.close(workspace,actor,input);});
 }
 public DeletionReceipt status(String receipt){return store.status(receipt);}
 private DeletionManifest manifest(){var result=manifests.getIfAvailable();if(result==null)throw new PlatformException(503,"PRIVACY_STORAGE_UNAVAILABLE","Privacy storage is temporarily unavailable. Try again later.");return result;}
}
