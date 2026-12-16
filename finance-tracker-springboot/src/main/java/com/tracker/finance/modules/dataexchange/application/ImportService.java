package com.tracker.finance.modules.dataexchange.application;

import static com.tracker.finance.modules.dataexchange.application.ImportViews.*;
import com.tracker.finance.modules.dataexchange.application.ImportStore.*;
import com.tracker.finance.modules.dataexchange.domain.*;
import com.tracker.finance.modules.household.application.HouseholdService;
import com.tracker.finance.modules.identity.application.*;
import com.tracker.finance.modules.ledger.application.*;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.modules.workspace.application.WorkspaceAccess;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.*;
import com.tracker.finance.shared.time.FinancialDates;
import jakarta.validation.Validator;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public final class ImportService {
    private final ImportStore store;private final CsvReader csv;private final WorkspaceAccess access;
    private final FinanceTransactionService transactions;private final HouseholdService household;
    private final LedgerCapacity capacity;private final CommandExecutor commands;private final JobStore jobs;
    private final IdentityService identity;private final ObjectProvider<PrivateObjectStore> objects;
    private final ObjectProvider<CursorCodec> cursors;private final Clock clock;private final Validator validator;
    private final TransactionTemplate tx;
    public ImportService(ImportStore store,CsvReader csv,WorkspaceAccess access,FinanceTransactionService transactions,
        HouseholdService household,LedgerCapacity capacity,CommandExecutor commands,JobStore jobs,IdentityService identity,
        ObjectProvider<PrivateObjectStore> objects,ObjectProvider<CursorCodec> cursors,Clock clock,Validator validator,PlatformTransactionManager manager){
        this.store=store;this.csv=csv;this.access=access;this.transactions=transactions;this.household=household;this.capacity=capacity;
        this.commands=commands;this.jobs=jobs;this.identity=identity;this.objects=objects;this.cursors=cursors;this.clock=clock;this.validator=validator;
        tx=new TransactionTemplate(manager);tx.setTimeout(30);
    }
    public static String digest(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}}
    private static UUID key(String text){return UUID.nameUUIDFromBytes(text.getBytes(StandardCharsets.UTF_8));}
    private UUID actor(){return Identifiers.uuid(SecurityContextHolder.getContext().getAuthentication().getName());}
    private PlatformException conflict(String code){return new PlatformException(409,code,"Review the import and its latest row results before continuing.");}
    private PlatformException missing(){return new PlatformException(404,"RESOURCE_NOT_FOUND","This import is unavailable.");}
    private Job authorized(UUID w,UUID id,boolean write){
        var grant=write?access.requireOwner(w):access.requireMember(w);
        if(!grant.role().equals("OWNER"))throw new PlatformException(403,"OWNER_REQUIRED","Only the area owner can manage imports.");
        var job=store.find(id).orElseThrow(this::missing);
        if(!job.workspace().equals(w)||!job.owner().equals(grant.actorId()))throw missing();return job;
    }
    private boolean expired(Job job){return job.purged()||!job.expiresAt().isAfter(clock.instant());}
    private void live(Job job){if(expired(job))throw new PlatformException(410,"IMPORT_PREVIEW_EXPIRED","The file and preview have expired. Saved results remain available.");}
    private void editable(Job job){live(job);if(!Set.of(State.UPLOADED,State.REVIEW_REQUIRED,State.READY).contains(job.state()))throw conflict("IMPORT_NOT_EDITABLE");}
    private UUID execute(UUID w,RequestCommand intent,String operation,Runnable auth,Supplier<UUID> effect){return commands.execute(new CommandExecutor.Intent(actor(),intent.key(),operation,w,intent.digest()),auth,()->new ResourceReference("IMPORT",effect.get())).resource().id();}
    private void enqueue(String type,UUID id,long version){jobs.enqueue(type,JobStore.Weight.HEAVY,key(id+":"+type+":"+version),id);}
    public UUID uploadOwner(UUID w,UUID account){return tx.execute(s->{UUID user=access.requireOwner(w).actorId();if(store.account(w,account).archived())throw conflict("ACCOUNT_ARCHIVED");return user;});}
    public View upload(UUID w,UUID account,byte[] bytes,CsvMapping.Delimiter delimiter,UUID commandKey){
        // Authenticate before parsing/storage; multipart byte limits also apply at the servlet boundary.
        UUID owner=uploadOwner(w,account);
        var parsed=csv.parse(bytes,delimiter);String hash=digest(bytes);
        String fingerprint=CommandExecutor.fingerprint("POST","/workspaces/"+w+"/imports",(account+":"+delimiter+":"+hash).getBytes(StandardCharsets.UTF_8));
        UUID id=execute(w,new RequestCommand(commandKey,fingerprint,null),"IMPORT_CREATE",()->access.requireOwner(w),()->{
            UUID created=UUID.randomUUID();store.create(created,w,account,owner,hash,bytes.length,delimiter,clock.instant());return created;
        });
        Job saved=tx.execute(s->authorized(w,id,true));
        if(saved.state()!=State.UPLOADING)return get(w,id);
        live(saved);
        UUID object=objects.getObject().put(owner,PrivateObjectStore.Purpose.IMPORT,bytes,Duration.between(clock.instant(),saved.expiresAt()));
        boolean kept=false;
        try{kept=Boolean.TRUE.equals(tx.execute(s->{var current=authorized(w,id,true);live(current);if(current.state()!=State.UPLOADING)return false;store.uploaded(id,object,parsed.headers(),parsed.rows().size());return true;}));}
        finally{if(!kept)try{objects.getObject().delete(owner,PrivateObjectStore.Purpose.IMPORT,object);}catch(RuntimeException ignored){/* Object metadata retains retryable cleanup. */}}
        return get(w,id);
    }
    public View get(UUID w,UUID id){return tx.execute(s->view(authorized(w,id,false)));}
    private View view(Job job){
        var count=store.summary(job.id(),expired(job));
        State state=expired(job)&&Set.of(State.UPLOADING,State.UPLOADED,State.VALIDATING,State.REVIEW_REQUIRED,State.READY).contains(job.state())?State.EXPIRED:job.state();
        return new View(job.id(),job.workspace(),job.account(),state,job.totalRows(),count.valid(),count.review(),count.skipped(),count.linked(),count.imported(),count.failed(),count.processed(),count.cancelled(),count.toImport(),count.toSkip(),count.toLink(),job.expiresAt(),expired(job),job.duplicate(),expired(job)?List.of():job.headers(),job.delimiter(),expired(job)?null:job.mapping(),job.errors(),job.version());
    }
    public Page list(UUID w,Integer requested,String cursor){return tx.execute(s->{var grant=access.requireMember(w);if(!grant.role().equals("OWNER"))throw new PlatformException(403,"OWNER_REQUIRED","Only the owner can view imports.");
        int limit=CursorCodec.limit(requested);String scope="imports:"+grant.actorId()+":"+w;UUID after=cursor==null?new UUID(0,0):Identifiers.uuid(cursors.getObject().decode(scope,cursor));
        var found=store.list(w,grant.actorId(),after,limit+1);return new Page(found.stream().limit(limit).map(this::view).toList(),found.size()>limit?cursors.getObject().encode(scope,found.get(limit-1).id().toString()):null);
    });}
    public Rows rows(UUID w,UUID id,Integer requested,String cursor,String filter){return tx.execute(s->{var job=authorized(w,id,false);if(filter!=null&&!Set.of("REVIEW","IMPORT","SKIP","LINK","IMPORTED","LINKED","SKIPPED","FAILED","CANCELLED").contains(filter))throw PlatformException.invalid("INVALID_ROW_FILTER");int limit=CursorCodec.limit(requested);String scope="import-rows:"+actor()+":"+w+":"+id+":"+job.version()+":"+filter;
        int after=cursor==null?0:Integer.parseInt(cursors.getObject().decode(scope,cursor));var results=store.receipts(id);Map<Integer,Receipt> byRow=new HashMap<>();results.forEach(r->byRow.put(r.row(),r));
        var found=expired(job)?results.stream().filter(r->r.row()>after&&(filter==null||filter.equals(r.outcome()))).limit(limit+1).map(r->new Row(r.row(),List.of(),null,null,List.of(),List.of(),null,null,null,r.outcome(),r.event(),r.undoOutcome(),r.undoError()!=null?r.undoError():r.error())).toList():store.filteredRows(id,after,limit+1,filter).stream().map(r->{var receipt=byRow.get(r.rowNumber());return receipt==null?r:new Row(r.rowNumber(),r.cells(),r.values(),r.fingerprint(),r.errors(),r.candidates(),r.decision(),r.existingEventId(),r.existingVersion(),receipt.outcome(),receipt.event(),receipt.undoOutcome(),receipt.undoError()!=null?receipt.undoError():receipt.error());}).toList();
        return new Rows(found.stream().limit(limit).toList(),found.size()>limit?cursors.getObject().encode(scope,Integer.toString(found.get(limit-1).rowNumber())):null,expired(job));
    });}
    public View mapping(UUID w,UUID id,Mapping mapping,String etag){tx.executeWithoutResult(s->{var job=authorized(w,id,true);EntityTags.check(etag,job.version());editable(job);CsvNormalizer.validate(mapping.columns(),job.headers().size());if(mapping.columns().delimiter()!=job.delimiter())throw PlatformException.invalid("CSV_DELIMITER_CHANGED");store.mapping(id,mapping);enqueue("IMPORT_VALIDATE",id,job.version()+1);});return get(w,id);}
    private void valid(Input input,Job job,boolean linking){
        valid(input,job,linking,store.account(job.workspace(),job.account()),false);
    }
    private void valid(Input input,Job job,boolean linking,Account account,boolean categoryChecked){
        if(input==null||input.type()==null||!Set.of("INCOME","EXPENSE").contains(input.type())||input.date()==null||input.amount()==null||input.title()==null)throw PlatformException.invalid("INCOMPLETE_ROW");
        var basic=new TransactionViews.CreateTransaction(TransactionViews.BasicKind.valueOf(input.type()),job.account(),input.categoryId(),input.date(),input.amount(),input.title(),null);
        if(input.title().isBlank()||input.title().length()>200)throw PlatformException.invalid("INVALID_TITLE");
        var date=FinancialDates.day(input.date());input.amount().input(false,false);
        if(account.archived())throw conflict("ACCOUNT_ARCHIVED");if(date.isBefore(account.opening()))throw PlatformException.invalid("BEFORE_ACCOUNT_OPENING");
        if(date.getYear()<1||date.getYear()>9999||date.isAfter(LocalDate.now(clock.withZone(ZoneId.of(account.timezone())))))throw PlatformException.invalid("INVALID_ACTUAL_DATE");
        if(linking)return;
        if(input.transferAccountId()!=null){if(input.transferAccountId().equals(job.account()))throw PlatformException.invalid("DISTINCT_ACCOUNTS_REQUIRED");var target=store.account(job.workspace(),input.transferAccountId());if(target.archived()||date.isBefore(target.opening()))throw PlatformException.invalid("INVALID_TRANSFER_ACCOUNT");return;}
        if(!validator.validate(basic).isEmpty())throw PlatformException.invalid("INCOMPLETE_ROW");if(!categoryChecked)store.category(job.workspace(),input.type(),null,input.categoryId());
        if(account.kind().equals("HOUSEHOLD")&&input.type().equals("EXPENSE")){
            var shared=input.household();if(shared==null||!validator.validate(shared).isEmpty())throw PlatformException.invalid("HOUSEHOLD_SPLIT_REQUIRED");
            if(!shared.date().equals(input.date())||!shared.amount().equals(input.amount())||!shared.categoryId().equals(input.categoryId())||!shared.title().equals(input.title()))throw PlatformException.invalid("HOUSEHOLD_ROW_MISMATCH");
            if(shared.payers().size()!=1||!job.account().equals(shared.payers().getFirst().sharedAccountId())||!input.amount().equals(shared.payers().getFirst().amount()))throw PlatformException.invalid("IMPORT_ACCOUNT_PAYER_REQUIRED");
            household.preview(job.workspace(),shared,null);
        }
    }
    private Input merge(Input original,Input patch){if(patch==null)return original;if(original==null)return patch;return new Input(patch.date()==null?original.date():patch.date(),patch.type()==null?original.type():patch.type(),patch.amount()==null?original.amount():patch.amount(),patch.title()==null?original.title():patch.title(),patch.categoryId()==null?original.categoryId():patch.categoryId(),patch.transferAccountId()==null?original.transferAccountId():patch.transferAccountId(),patch.household()==null?original.household():patch.household());}
    public View decisions(UUID w,UUID id,Decisions body,String etag){tx.executeWithoutResult(s->{var job=authorized(w,id,true);EntityTags.check(etag,job.version());editable(job);if(job.state()==State.UPLOADED)throw conflict("MAPPING_REQUIRED");
        var all=store.rows(id,0,CsvReader.MAX_ROWS);Map<Integer,Row> found=new HashMap<>();all.forEach(r->found.put(r.rowNumber(),r));Set<Integer> seen=new HashSet<>();
        for(var change:body.rows()){
            if(!seen.add(change.rowNumber())||!found.containsKey(change.rowNumber()))throw PlatformException.invalid("INVALID_IMPORT_ROW");var old=found.get(change.rowNumber());Input values=merge(old.values(),change.overrides());
            if(values!=null&&(Boolean.TRUE.equals(change.clearTransfer())||Boolean.TRUE.equals(change.clearHousehold())))values=new Input(values.date(),values.type(),values.amount(),values.title(),values.categoryId(),Boolean.TRUE.equals(change.clearTransfer())?null:values.transferAccountId(),Boolean.TRUE.equals(change.clearHousehold())?null:values.household());
            if(change.decision()==Decision.REVIEW)throw PlatformException.invalid("EXPLICIT_DECISION_REQUIRED");
            if(change.decision()!=Decision.SKIP){valid(values,job,change.decision()==Decision.LINK);if(change.decision()==Decision.LINK)store.validateLink(w,job.account(),values,change.existingEventId(),change.existingVersion());}
            store.row(id,new Row(old.rowNumber(),old.cells(),values,old.fingerprint(),List.of(),old.candidates(),change.decision(),change.decision()==Decision.LINK?change.existingEventId():null,change.decision()==Decision.LINK?change.existingVersion():null,null,null,null,null));
        }
        var updated=store.rows(id,0,CsvReader.MAX_ROWS);store.state(id,updated.stream().anyMatch(r->r.decision()==Decision.REVIEW)?State.REVIEW_REQUIRED:State.READY,List.of());
    });return get(w,id);}
    public View commit(UUID w,UUID id,Commit body,RequestCommand intent){execute(w,intent,"IMPORT_COMMIT",()->authorized(w,id,true),()->{
        var job=authorized(w,id,true);EntityTags.check(intent.etag(),job.version());editable(job);if(job.state()!=State.READY)throw conflict("IMPORT_REVIEW_REQUIRED");var view=view(job);
        if(view.toImport()!=body.acknowledgedCounts().imports()||view.toSkip()!=body.acknowledgedCounts().skip()||view.toLink()!=body.acknowledgedCounts().link())throw conflict("IMPORT_COUNTS_CHANGED");
        for(var row:store.rows(id,0,CsvReader.MAX_ROWS)){if(row.decision()==Decision.REVIEW)throw conflict("IMPORT_REVIEW_REQUIRED");if(row.decision()!=Decision.SKIP){valid(row.values(),job,row.decision()==Decision.LINK);if(row.decision()==Decision.LINK)store.validateLink(w,job.account(),row.values(),row.existingEventId(),row.existingVersion());}}
        if(view.toImport()>0)capacity.reserve(w,id,view.toImport(),job.expiresAt());store.confirmed(id,identity.backgroundSecurityVersion());enqueue("IMPORT_COMMIT",id,job.version()+1);return id;
    });return get(w,id);}
    public View cancel(UUID w,UUID id,RequestCommand intent){execute(w,intent,"IMPORT_CANCEL",()->authorized(w,id,true),()->{var job=authorized(w,id,true);EntityTags.check(intent.etag(),job.version());
        if(job.state()==State.UNDOING)throw conflict("IMPORT_UNDO_RUNNING");if(Set.of(State.COMPLETED,State.PARTIAL,State.CANCELLED,State.EXPIRED).contains(job.state()))return id;
        store.cancelPending(job);store.state(id,State.CANCELLED,List.of());store.releaseReservation(job);return id;
    });return get(w,id);}
    private UndoItem eligibility(Job job,Receipt receipt){
        if(!receipt.outcome().equals("IMPORTED")||receipt.event()==null)return new UndoItem(receipt.event(),receipt.row(),false,List.of("NOT_CREATED_BY_IMPORT"),receipt.undoOutcome());
        var saved=transactions.get(job.workspace(),receipt.event());var blockers=new ArrayList<String>();
        if(!saved.status().equals("POSTED")||saved.version()!=receipt.eventVersion())return new UndoItem(receipt.event(),receipt.row(),false,List.of("IMPORTED_RECORD_CHANGED"),receipt.undoOutcome());
        blockers.addAll(store.importUndoBlockers(job.workspace(),receipt.event()));
        var preview=saved.type().equals("HOUSEHOLD_EXPENSE")?household.previewVoid(job.workspace(),receipt.event()):transactions.preview(job.workspace(),receipt.event());preview.blockers().forEach(b->blockers.add(b.code()));
        return new UndoItem(receipt.event(),receipt.row(),blockers.isEmpty(),List.copyOf(new LinkedHashSet<>(blockers)),receipt.undoOutcome());
    }
    public UndoPreview undoPreview(UUID w,UUID id,Integer requested,String cursor){return tx.execute(s->{
        var job=authorized(w,id,false);int limit=CursorCodec.limit(requested);String scope="import-undo:"+actor()+":"+w+":"+id+":"+job.version();
        int after=cursor==null?0:Integer.parseInt(cursors.getObject().decode(scope,cursor));
        var found=store.receipts(id).stream().filter(r->r.row()>after&&r.outcome().equals("IMPORTED")).limit(limit+1L).toList();
        return new UndoPreview(found.stream().limit(limit).map(r->eligibility(job,r)).toList(),job.version(),found.size()>limit?cursors.getObject().encode(scope,Integer.toString(found.get(limit-1).row())):null);
    });}
    public View undo(UUID w,UUID id,Undo body,RequestCommand intent){execute(w,intent,"IMPORT_UNDO",()->authorized(w,id,true),()->{
        var job=authorized(w,id,true);EntityTags.check(intent.etag(),job.version());if(!Set.of(State.COMPLETED,State.PARTIAL,State.FAILED,State.CANCELLED,State.EXPIRED).contains(job.state()))throw conflict("IMPORT_NOT_FINISHED");
        var selected=new HashSet<>(body.eventIds());if(selected.size()!=body.eventIds().size())throw PlatformException.invalid("DUPLICATE_UNDO_EVENT");
        var receipts=store.receipts(id);for(UUID event:selected){var receipt=receipts.stream().filter(r->event.equals(r.event())&&r.outcome().equals("IMPORTED")).findFirst().orElseThrow(()->PlatformException.invalid("NOT_CREATED_BY_IMPORT"));if(!eligibility(job,receipt).eligible())throw conflict("IMPORT_UNDO_BLOCKED");}
        store.requestUndo(id,body.eventIds(),intent.key(),body.reason(),identity.backgroundSecurityVersion());enqueue("IMPORT_UNDO",id,job.version()+1);return id;
    });return get(w,id);}

    /** Each phase runs without a browser session, under the confirmation's actor/security version. */
    public void work(UUID id,JobStore.Lease lease,String phase){
        Job initial=tx.execute(s->store.find(id).orElse(null));if(initial==null)return;
        try{BackgroundActor.run(initial.owner(),initial.securityVersion()==null?-1:initial.securityVersion(),()->{
            if(phase.equals("IMPORT_VALIDATE"))validateFile(initial,lease);
            else if(phase.equals("IMPORT_COMMIT"))commitRows(initial,lease);
            else undoRows(initial,lease);return null;
        });}catch(PlatformException ex){
            if(ex.status()>=500||ex.status()==429)throw ex;
            tx.executeWithoutResult(s->{jobs.requireOwned(lease);var current=store.find(id).orElse(null);if(current!=null&&Set.of(State.VALIDATING,State.COMMITTING,State.UNDOING).contains(current.state())){if(current.state()==State.COMMITTING)store.cancelPending(current);store.state(id,store.receipts(id).stream().anyMatch(r->r.outcome().equals("IMPORTED"))?State.PARTIAL:State.FAILED,List.of(ex.code()));store.releaseReservation(current);}});
        }
    }
    private void interrupted(){if(Thread.currentThread().isInterrupted())throw PlatformException.unavailable("IMPORT_INTERRUPTED");}
    private Job checkpoint(Job initial,JobStore.Lease lease){jobs.requireOwned(lease);return authorized(initial.workspace(),initial.id(),true);}
    private void validateFile(Job initial,JobStore.Lease lease){
        Job current=tx.execute(s->{var job=checkpoint(initial,lease);if(job.state()!=State.VALIDATING)return null;live(job);return job;});if(current==null)return;
        byte[] bytes=objects.getObject().read(current.owner(),PrivateObjectStore.Purpose.IMPORT,current.object());var table=csv.parse(bytes,current.mapping().columns().delimiter());CsvNormalizer.validate(current.mapping().columns(),table.headers().size());
        tx.executeWithoutResult(s->{var job=checkpoint(initial,lease);if(job.state()!=State.VALIDATING||job.version()!=current.version())return;live(job);
            var normalized=new ArrayList<Row>();var fingerprints=new HashSet<String>();int index=0;
            // These choices cannot change while this authorized workspace transaction holds its lock.
            var account=store.account(job.workspace(),job.account());var categories=new HashMap<String,UUID>();
            for(var cells:table.rows()){
                interrupted();var parsed=CsvNormalizer.normalize(cells,table.headers().size(),job.mapping().columns());var errors=new ArrayList<>(parsed.errors());Input values=null;String fingerprint=null;List<Candidate> candidates=List.of();
                if(parsed.values()!=null){var value=parsed.values();UUID category=null;try{category=categories.computeIfAbsent(value.type()+"\n"+value.category(),k->store.category(job.workspace(),value.type(),value.category(),value.type().equals("INCOME")?job.mapping().incomeCategoryId():job.mapping().expenseCategoryId()));}catch(PlatformException ex){errors.add(ex.code());}
                    values=new Input(value.date(),value.type(),value.amount(),value.title(),category,null,null);fingerprint=digest((value.date()+"\n"+value.type()+"\n"+value.amount().value().toPlainString()+"\n"+value.reference()+"\n"+value.title()).getBytes(StandardCharsets.UTF_8));
                    if(!fingerprints.add(fingerprint))errors.add("REPEATED_FILE_ROW");if(job.duplicate())errors.add("REPEATED_FILE");
                    if(value.title().toLowerCase(Locale.ROOT).matches(".*(transfer|card payment|card repayment|credit card payoff).*"))errors.add("TRANSFER_REVIEW_REQUIRED");
                    try{valid(values,job,false,account,true);}catch(PlatformException ex){errors.add(ex.code());}
                }
                normalized.add(new Row(++index,cells,values,fingerprint,List.copyOf(new LinkedHashSet<>(errors)),candidates,errors.isEmpty()?Decision.IMPORT:Decision.REVIEW,null,null,null,null,null,null));
            }
            var dates=normalized.stream().map(Row::values).filter(Objects::nonNull).map(v->LocalDate.parse(v.date())).filter(d->d.getYear()>=1&&d.getYear()<=9999).toList();
            if(!dates.isEmpty()){
                var minimum=Collections.min(dates).minusDays(3);var maximum=Collections.max(dates).plusDays(3);
                var from=minimum.getYear()<1?LocalDate.of(1,1,1):minimum;var to=maximum.getYear()>9999?LocalDate.of(9999,12,31):maximum;
                var matches=new CandidateIndex(job.account(),store.candidateEntries(job.workspace(),from,to));
                normalized.replaceAll(row->{if(row.values()==null)return row;var input=row.values();var day=LocalDate.parse(input.date());if(day.getYear()<1||day.getYear()>9999)return row;
                    var candidates=matches.matches(day,input.type().equals("EXPENSE")?input.amount().negate():input.amount(),input.title()).stream()
                        .map(e->new Candidate(e.eventId(),e.version(),e.type(),e.date(),e.amount(),e.accountId(),job.account().equals(e.accountId())?"POSSIBLE_DUPLICATE":"POSSIBLE_TRANSFER")).toList();
                    if(candidates.isEmpty())return row;var errors=new ArrayList<>(row.errors());errors.add("POSSIBLE_DUPLICATE_OR_TRANSFER");
                    return new Row(row.rowNumber(),row.cells(),input,row.fingerprint(),List.copyOf(errors),candidates,Decision.REVIEW,null,null,null,null,null,null);
                });
            }
            store.validation(job.id(),normalized,table.headers());
        });
    }
    private void commitRows(Job initial,JobStore.Lease lease){
        // Decisions are immutable after confirmation. Only prefetch the inputs.
        // A restarted worker begins at zero and skips durable receipts, including
        // failures. Each write still owns a fresh lease, permission and expiry check.
        int after = 0;
        while (true) {
            interrupted();
            int cursor = after;
            List<Row> page = tx.execute(s -> {
                var job = checkpoint(initial, lease);
                if (job.state() != State.COMMITTING) return List.of();
                live(job);
                return store.pendingRows(job.id(), cursor);
            });
            if (page.isEmpty()) {
                finish(initial, lease, State.COMMITTING);
                return;
            }
            for (Row row : page) {
                interrupted();
                commitRow(initial, lease, row);
                after = row.rowNumber();
            }
        }
    }
    private void commitRow(Job initial, JobStore.Lease lease, Row next) {
            UUID rowKey=key(initial.id()+":row:"+next.rowNumber());
            try{commands.execute(new CommandExecutor.Intent(initial.owner(),rowKey,"IMPORT_ROW",initial.workspace(),digest((initial.id()+":"+next.rowNumber()).getBytes(StandardCharsets.UTF_8))),()->{var job=checkpoint(initial,lease);live(job);if(job.state()!=State.COMMITTING)throw conflict("IMPORT_STOPPED");},()->{
                var job=store.find(initial.id()).orElseThrow();UUID event=null;long version=0;String outcome;
                if(next.decision()==Decision.SKIP)outcome="SKIPPED";
                else if(next.decision()==Decision.LINK){valid(next.values(),job,true);store.validateLink(job.workspace(),job.account(),next.values(),next.existingEventId(),next.existingVersion());event=next.existingEventId();version=next.existingVersion();outcome="LINKED";}
                else if(next.decision()==Decision.IMPORT){valid(next.values(),job,false);var input=next.values();
                    if(input.transferAccountId()!=null){boolean out=input.type().equals("EXPENSE");event=transactions.transferImported(job.workspace(),new TransactionViews.Transfer(out?job.account():input.transferAccountId(),out?input.transferAccountId():job.account(),input.date(),input.amount(),null),rowKey,job.id());}
                    else if(input.household()!=null&&store.account(job.workspace(),job.account()).kind().equals("HOUSEHOLD")&&input.type().equals("EXPENSE"))event=household.postImported(job.workspace(),job.account(),rowKey,input.household(),job.id());
                    else event=transactions.postImported(job.workspace(),new TransactionViews.CreateTransaction(TransactionViews.BasicKind.valueOf(input.type()),job.account(),input.categoryId(),input.date(),input.amount(),input.title(),null),rowKey,job.id());
                    version=1;outcome="IMPORTED";
                }else throw conflict("IMPORT_REVIEW_REQUIRED");
                store.result(job,next,outcome,event,version,null);store.bump(job.id());return new ResourceReference("IMPORT",job.id());
            });}catch(PlatformException ex){if(ex.status()>=500||ex.status()==429||Set.of(401,403,404,410).contains(ex.status())||ex.code().equals("IMPORT_STOPPED"))throw ex;
                tx.executeWithoutResult(s->{var job=checkpoint(initial,lease);if(job.state()!=State.COMMITTING)return;live(job);store.result(job,next,"FAILED",null,0,ex.code());store.bump(job.id());});}
    }
    private void finish(Job initial,JobStore.Lease lease,State expected){tx.executeWithoutResult(s->{var job=checkpoint(initial,lease);if(job.state()!=expected)return;var receipts=store.receipts(job.id());boolean failed=receipts.stream().anyMatch(r->r.outcome().equals("FAILED")||"BLOCKED".equals(r.undoOutcome()));store.state(job.id(),failed?State.PARTIAL:State.COMPLETED,List.of());store.releaseReservation(job);});}
    private void undoRows(Job initial,JobStore.Lease lease){
        while(true){interrupted();Receipt receipt=tx.execute(s->{var job=checkpoint(initial,lease);if(job.state()!=State.UNDOING)return null;return store.receipts(job.id()).stream().filter(Receipt::undoRequested).findFirst().orElse(null);});if(receipt==null){finish(initial,lease,State.UNDOING);return;}
            UUID undoKey=key(initial.id()+":undo:"+initial.undoCommand()+":"+receipt.row());
            commands.execute(new CommandExecutor.Intent(initial.owner(),undoKey,"IMPORT_UNDO_ROW",initial.workspace(),digest(undoKey.toString().getBytes(StandardCharsets.UTF_8))),()->{var job=checkpoint(initial,lease);if(job.state()!=State.UNDOING)throw conflict("IMPORT_STOPPED");},()->{
                var job=store.find(initial.id()).orElseThrow();var allowed=eligibility(job,receipt);
                if(!allowed.eligible())store.undoResult(job.id(),receipt.row(),"BLOCKED",allowed.blockers().getFirst());
                else{var detail=transactions.get(job.workspace(),receipt.event());if(detail.type().equals("HOUSEHOLD_EXPENSE"))household.voidImported(job.workspace(),receipt.event(),receipt.eventVersion(),job.undoReason());else transactions.voidImported(job.workspace(),receipt.event(),receipt.eventVersion(),job.undoReason());store.undoResult(job.id(),receipt.row(),"UNDONE",null);}
                store.bump(job.id());return new ResourceReference("IMPORT",job.id());
            });
        }
    }
}
