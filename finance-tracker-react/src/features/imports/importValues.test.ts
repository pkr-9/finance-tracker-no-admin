import { expect,it } from 'vitest';
import { File } from 'node:buffer';
import { checkFile,mappingFields } from './importValues';

const form=(values:Record<string,string>)=>{const data=new FormData();for(const [key,value] of Object.entries(values))data.set(key,value);return data;};
const columns={delimiter:'COMMA',dateColumn:'1',descriptionColumn:'2',amountColumn:'3',dateFormat:'YYYY_MM_DD',decimalSeparator:'DOT',amountMode:'SIGNED'};
it('preserves explicit column positions and formats, including column 50',()=>{
  expect(mappingFields(form({...columns,currencyColumn:'50'}))).toMatchObject({columns:{dateColumn:0,descriptionColumn:1,amountColumn:2,currencyColumn:49,amountMode:'SIGNED'},incomeCategoryId:null});
  for(const value of ['','0','51','1.5'])expect(()=>mappingFields(form({...columns,dateColumn:value}))).toThrow();
});
it('requires distinct direction labels and maps both debit and credit columns',()=>{
  expect(mappingFields(form({...columns,amountMode:'DIRECTION',directionColumn:'4',incomeValue:'Cr',expenseValue:'Dr'})).columns.directionValues).toEqual({Cr:'INCOME',Dr:'EXPENSE'});
  expect(()=>mappingFields(form({...columns,amountMode:'DIRECTION',directionColumn:'4',incomeValue:'Cr',expenseValue:'Cr'}))).toThrow('different');
  expect(mappingFields(form({...columns,amountMode:'DEBIT_CREDIT',debitColumn:'3',creditColumn:'4'})).columns).toMatchObject({debitColumn:2,creditColumn:3});
});
it('rejects wrong file types, empty/oversize, invalid UTF-8 and binary data before upload',async()=>{
  const cases=[new File(['date,title\n1,x'],'statement.xlsx'),new File([],'empty.csv'),new File([new Uint8Array(5*1024*1024+1)],'large.csv'),new File([new Uint8Array([0xc3,0x28])],'bad.csv'),new File(['a\0b'],'binary.csv')];
  for(const file of cases)await expect(checkFile(file as unknown as globalThis.File)).rejects.toThrow();
  await expect(checkFile(new File(['\ufeffdate,title\n2024-01-01,घर'],'valid.CSV') as unknown as globalThis.File)).resolves.toBeUndefined();
});
