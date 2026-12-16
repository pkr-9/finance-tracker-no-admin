package com.tracker.finance.modules.reporting.application;
import com.tracker.finance.modules.ledger.application.LedgerReportRead.Measure;
import java.util.*;
import static com.tracker.finance.modules.reporting.application.ReportViews.*;
/** Extension owned by M10/M11/M12/M13/M14, not an actual-money accumulator.
 * Runs in the authorized report transaction. Reauthorize every additional area; never expose private bridges.
 * Account-filtered household shares are excluded before invoking the provider. No zero-valued fake provider is shipped.
 * Actual measures must be posted through ledger effects; opting in only enables their presentation. */
public interface ReportContribution {
    record Context(UUID actorId,ReportScope scope) {}
    default boolean supports(Context context){return true;}
    String id();
    SectionGroup group();
    default Set<Measure> actualMeasures(){return Set.of();}
    /** Bounded to 100 supplemental rows per provider. Never merge expected/outstanding into actual totals. */
    List<ProjectionItem> read(Context context);
    default boolean complete(Context context){return true;}
    default String coverageNote(Context context){return null;}
}
