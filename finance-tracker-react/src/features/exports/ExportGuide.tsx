export function ExportGuide() {
  return <details className="prose"><summary>How to read exported data</summary>
    <p>CSV files use UTF-8, ISO dates and exact INR decimals. Text that could run as a spreadsheet formula starts with an apostrophe. Keep that protection when opening the file in a spreadsheet. Negative numeric amounts are unchanged.</p>
    <p>Each row identifies its record type, snapshot time, export schema, area, timezone and selected filters. Transaction rows contain current details and separate income, consumption, cash and business measures. Recorded amount is the current revision’s amount; it is not a spending total. Transfers and opening balances are not income or consumption. Voided entries remain visible with zero current effects.</p>
    <p>Account movements, report contributions, household payers and shares are structured JSON cells. For contribution totals, choose one scope (AREA or ACCOUNT) and one measure. Do not add overlapping measures together.</p>
    <p>Freelance CSVs also contain current full-history invoice and claim positions, marked with their own record types. These positions are separate from selected-period cash. Withholding rows use their own dates and represent noncash amounts.</p>
    <p>Account ZIP archives contain separate area folders, complete retained revisions, a scope manifest and a dictionary for every file. Sum signed postings, including reversals, to reconstruct account balances. Historical revision amounts are not additive spending.</p>
  </details>;
}
