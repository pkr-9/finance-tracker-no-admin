import type { Columns, Mapping } from './importApi';
const text=(data:FormData,name:string)=>String(data.get(name)??'').trim();
export function mappingFields(data:FormData):Mapping {
  const column=(name:string,required=false)=>{const value=text(data,name);if(!value){if(required)throw new Error('Choose every required column.');return undefined;}const number=Number(value);if(!Number.isInteger(number)||number<1||number>50)throw new Error('Choose a column from this file.');return number;};
  // Select values use index + 1 so the first column remains distinguishable from no selection.
  const index=(name:string,required=false)=>{const value=column(name,required);return value===undefined?undefined:value-1;};
  const amountMode=text(data,'amountMode') as Columns['amountMode'];
  const result:Columns={headerRow:true,delimiter:text(data,'delimiter') as Columns['delimiter'],dateColumn:index('dateColumn',true)!,dateFormat:text(data,'dateFormat') as Columns['dateFormat'],descriptionColumn:index('descriptionColumn',true)!,amountMode,decimalSeparator:text(data,'decimalSeparator') as Columns['decimalSeparator'],categoryColumn:index('categoryColumn'),referenceColumn:index('referenceColumn'),currencyColumn:index('currencyColumn')};
  if(amountMode==='DEBIT_CREDIT'){result.debitColumn=index('debitColumn',true);result.creditColumn=index('creditColumn',true);}
  else {result.amountColumn=index('amountColumn',true);if(amountMode==='DIRECTION'){result.directionColumn=index('directionColumn',true);const income=text(data,'incomeValue'),expense=text(data,'expenseValue');if(!income||!expense||income===expense)throw new Error('Use different income and expense labels exactly as they appear in the file.');result.directionValues={[income]:'INCOME',[expense]:'EXPENSE'};}}
  return {columns:result,incomeCategoryId:text(data,'incomeCategoryId')||null,expenseCategoryId:text(data,'expenseCategoryId')||null};
}
export async function checkFile(file:File){
  if(!file.name.toLowerCase().endsWith('.csv'))throw new Error('Choose a .csv text file.');
  if(file.size===0||file.size>5*1024*1024)throw new Error('Choose a non-empty CSV no larger than 5 MiB.');
  let contents:string;try{contents=new TextDecoder('utf-8',{fatal:true}).decode(await file.arrayBuffer());}catch{throw new Error('Save the file as UTF-8 CSV, then try again.');}
  if(contents.includes('\0'))throw new Error('Choose a UTF-8 CSV without binary content.');
}
export const explanations:Record<string,string>={
  CSV_COLUMN_COUNT:'This row has a different number of cells than the header.',INVALID_DATE:'The date does not match the chosen format or is not a calendar date.',INVALID_AMOUNT:'Use an ordinary decimal amount with up to two decimal places.',UNSUPPORTED_CURRENCY:'Only INR is supported.',CATEGORY_REQUIRED:'Choose an active category for this row.',INCOMPLETE_ROW:'Complete the date, direction, title, amount and category.',INVALID_TITLE:'Enter a title of 1–200 characters.',POSSIBLE_DUPLICATE_OR_TRANSFER:'A similar payment or transfer already exists. Review it before importing.',REPEATED_FILE_ROW:'Another row in this file looks identical. Both may be legitimate; choose explicitly.',REPEATED_FILE:'This file was uploaded before. Decide whether this is a new payment.',TRANSFER_REVIEW_REQUIRED:'This may be a transfer or credit card payment. Choose the other account or link a recorded transfer.',HOUSEHOLD_SPLIT_REQUIRED:'Choose who consumed this purchase. The selected joint account must fund the statement amount.',UNMAPPED_DIRECTION:'The income/expense label does not match your mapping.',AMBIGUOUS_DEBIT_CREDIT:'Use one positive debit or credit per row.',IMPORT_ACCOUNT_PAYER_REQUIRED:'The selected joint account must pay the entire imported amount.',IMPORTED_RECORD_CHANGED:'This record was changed or voided after import.',LINKED_RECORDS_REQUIRE_REVIEW:'A linked record needs review before this entry can be undone.',BUSINESS_CLASSIFICATION_CHANGED:'The business classification changed after import.',IMPORT_PREVIEW_EXPIRED:'The file and preview have expired; saved results remain available.',BACKGROUND_AUTHORIZATION_REVOKED:'The job stopped because its account authorization changed.'
};
export const explain=(code:string)=>explanations[code]??code.toLowerCase().replace(/_/g,' ');
