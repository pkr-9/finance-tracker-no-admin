import assert from 'node:assert/strict';
import { expect } from '@playwright/test';

export async function businessWorkflow({page,request,root,home,today,bank}){
  const category=(await request(root+'/categories')).find(c=>c.applicableTo==='EXPENSE');
  async function expense(title,amount){
    return request(root+'/transactions',{type:'EXPENSE',accountId:bank.id,categoryId:category.id,date:today,amount,title});
  }
  const mixed=await expense('Shared internet','1000');
  const travel=await expense('Client travel','1200');
  const laptop=await expense('Work laptop','2000');
  await page.goto(home+'/business');
  await page.getByRole('combobox',{name:'Recorded cost',exact:true}).selectOption(mixed.id);
  await page.getByRole('button',{name:'Edit classification'}).click();
  await page.getByLabel('Business use (%)').fill('50');
  await page.getByLabel('Reason',{exact:true}).fill('Half used for client work');
  await page.getByRole('button',{name:'Save classification'}).click();
  await expect(page.getByRole('button',{name:'Edit classification'})).toBeVisible();
  assert.equal((await request(root+'/transactions/'+mixed.id+'/business-classification')).businessUsePercent,'50.00');

  await page.goto(home+'/claims');await page.getByRole('button',{name:'Add claim',exact:true}).click();
  await page.getByRole('combobox',{name:'Client',exact:true}).selectOption({label:'Example studio'});
  await page.getByRole('combobox',{name:'Recorded cost',exact:true}).selectOption(travel.id);
  await page.getByLabel('Expected reimbursement (INR)').fill('1200');
  await page.getByRole('button',{name:'Save claim'}).click();
  await page.getByRole('link',{name:'Allocate recovery'}).click();
  await page.getByLabel('Receiving account').selectOption(bank.id);
  await page.getByLabel('Cash received (INR)').fill('1200');
  await page.getByLabel('Payment title').fill('Travel reimbursed');
  await page.getByLabel('Recovery allocated (INR)').fill('1200');
  await page.getByRole('button',{name:'Save receipt',exact:true}).click();
  await page.getByRole('heading',{name:'Allocation history'}).waitFor();
  const claims=(await request(root+'/reimbursement-claims')).items;
  assert.equal(claims[0].outstanding,'0.00');assert.equal(claims[0].recovered,'1200.00');

  await page.goto(home+'/equipment');await page.getByRole('button',{name:'Add equipment'}).click();
  await page.getByRole('combobox',{name:'Recorded cost',exact:true}).selectOption(laptop.id);
  await page.getByLabel('Description',{exact:true}).fill('Work laptop');
  await page.getByLabel('Business use (%)').fill('75');
  await page.getByRole('button',{name:'Save equipment'}).click();
  await expect(page.getByRole('heading',{name:'Work laptop',exact:true})).toBeVisible();

  await page.goto(home+'/tax');await page.getByRole('button',{name:'Set annual estimate'}).click();
  await page.getByLabel('Estimated annual liability (INR)').fill('20000');
  await page.getByRole('button',{name:'Save annual estimate'}).click();
  await expect(page.getByRole('button',{name:'Set annual estimate'})).toBeVisible();
  await page.getByRole('button',{name:'Record or link tax payment'}).click();
  await page.getByLabel('Paying account').selectOption(bank.id);
  await page.getByLabel('Amount paid (INR)').fill('1000');
  await page.getByRole('button',{name:'Save tax payment'}).click();
  await expect(page.getByRole('button',{name:'Record or link tax payment'})).toBeVisible();
  const year=Number(today.slice(0,4))-(Number(today.slice(5,7))<4?1:0),planPath=root+'/tax-plans/'+year;
  let plan=await request(planPath);
  assert.equal(plan.remainingPlanningAmount,'18500.00');
  assert.equal(plan.recordedWithholding,'500.00');assert.equal(plan.recordedTaxPayments,'1000.00');
  await page.getByRole('button',{name:'Plan a payment date'}).click();
  await page.getByLabel('Planned payment date').fill(today);
  await page.getByLabel('Planned amount (INR)').fill('5000');
  await page.getByRole('button',{name:'Save planned date'}).click();
  await expect(page.getByRole('button',{name:'Plan a payment date'})).toBeVisible();
  assert.equal((await request(planPath)).remainingPlanningAmount,'18500.00');
  await page.getByRole('button',{name:/^Edit /}).click();
  await page.getByLabel('Completed with payment').selectOption(plan.payments[0].id);
  await page.getByRole('button',{name:'Save planned date'}).click();
  await expect(page.getByRole('button',{name:'Plan a payment date'})).toBeVisible();
  assert.equal((await request(planPath)).plannedPayments[0].completedPaymentId,plan.payments[0].id);
  await page.getByRole('button',{name:/^Unlink payment from /}).click();
  await page.getByLabel('Unlink reason').fill('Review separately');
  await page.getByRole('button',{name:'Confirm unlink'}).click();
  await expect(page.getByRole('button',{name:'Plan a payment date'})).toBeVisible();
  plan=await request(planPath);
  assert.equal(plan.remainingPlanningAmount,'19500.00');assert.equal(plan.recordedTaxPayments,'0.00');
  assert.equal(plan.plannedPayments[0].completedPaymentId,null);
  await page.getByRole('button',{name:/^Remove /}).click();
  await page.getByRole('button',{name:'Confirm removal'}).click();
  await expect(page.getByText('No planned dates.')).toBeVisible();

  const summary=await request(root+'/reports/summary?from='+today+'&to='+today);
  assert.equal(summary.income.amount,'9000.00');
  assert.equal(summary.consumption.amount,'500.00');
  assert.equal(summary.reimbursableCosts.amount,'1200.00');
  assert.equal(summary.reimbursementRecovery.amount,'1200.00');
  assert.equal(summary.capitalPurchases.amount,'2000.00');
  assert.equal(summary.taxPayments.amount,'1000.00');
  assert.equal((await request(root+'/accounts/'+bank.id)).position,'5000.00');
  await page.goto(home+'/business');
  await expect(page.getByRole('heading',{name:'Business summary'})).toBeVisible();
  assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
  console.log('Packaged M14 passed: classification, recovery receipt, equipment, tax estimate/payment/unlink/planning, separate reports, exact cash and mobile layout.');
}
