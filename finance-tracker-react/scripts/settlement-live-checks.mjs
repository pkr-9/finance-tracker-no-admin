import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import { expect } from '@playwright/test';

// Called only by the local household smoke fixture, after both synthetic adults have shared expenses.
export async function verifySettlements({ api, origin, area, owner, other, member, page, personal, bank, failures }) {
  const root = '/workspaces/' + area.id;
  const home = origin + '/w/' + area.id;
  const list = home + '/household/settlements';
  const debtor = member.page;
  const balances = async () => (await api('GET', root + '/household/balances')).participants;
  const amount = (await balances()).find(p => p.participantId === owner.participantId).amount;
  assert.ok(!amount.startsWith('-') && amount !== '0.00');
  const cash = (await api('GET', '/workspaces/' + personal.id + '/accounts/' + bank.id)).position;
  const beforeMember = (await balances()).find(p => p.participantId === other.participantId);
  assert.equal(beforeMember.amount, '-' + amount);

  async function propose() {
    await debtor.goto(list);
    await debtor.getByRole('combobox', { name: 'Paid to', exact: true }).selectOption(owner.participantId);
    await debtor.getByLabel('Payment amount (INR)', { exact: true }).fill(amount);
    await debtor.getByRole('button', { name: 'Propose settlement', exact: true }).click();
    await debtor.waitForURL(url => url.href.startsWith(list + '/'));
    await expect(debtor.getByText('PROPOSED', { exact: true })).toBeVisible();
    await expect(debtor.getByRole('button', { name: 'Confirm payment' })).toHaveCount(0);
    return debtor.url();
  }
  async function decide(browserPage, url, action, reason, result) {
    await browserPage.goto(url);
    await browserPage.getByRole('button', { name: action, exact: true }).click();
    if (reason) await browserPage.getByLabel('Shared reason', { exact: true }).fill(reason);
    await browserPage.getByRole('checkbox', { name: 'I have reviewed this decision.' }).check();
    await browserPage.getByRole('button', { name: 'Save decision', exact: true }).click();
    await expect(browserPage.getByRole('button', { name: 'Save decision', exact: true })).toHaveCount(0);
    await expect(browserPage.getByText(result, { exact: true })).toBeVisible();
  }
  const url = await propose();
  assert.equal((await balances()).find(p => p.participantId === owner.participantId).amount, amount);
  await decide(page, url, 'Confirm payment', null, 'CONFIRMED');
  assert.ok((await balances()).every(p => p.amount === '0.00'));
  await decide(page, url, 'Request reversal', 'Returned payment', 'CONFIRMED');
  await decide(debtor, url, 'Confirm reversal', null, 'REVERSED');
  assert.equal((await balances()).find(p => p.participantId === owner.participantId).amount, amount);
  assert.equal((await api('GET', '/workspaces/' + personal.id + '/accounts/' + bank.id)).position, cash);

  const corrected = await propose();
  await decide(page, corrected, 'Confirm payment', null, 'CONFIRMED');
  await debtor.goto(home + '/history');
  await expect(debtor.getByRole('link', { name: 'reversal confirmed' }).first()).toBeVisible();
  await debtor.goto(home + '/departure');
  const downloadEvent = debtor.waitForEvent('download');
  await debtor.getByRole('button', { name: 'Download my full statement' }).click();
  const download = await downloadEvent;
  const content = await readFile(await download.path(), 'utf8');
  const statement = JSON.parse(content);
  assert.equal(statement.balance, '0.00');
  assert.equal(statement.participantId, other.participantId);
  assert.ok(statement.entries.some(entry => entry.kind === 'SETTLEMENT_REVERSAL'));
  for (const privateId of [owner.participantId, bank.id, personal.id]) assert.equal(content.includes(privateId), false);
  await debtor.setViewportSize({ width: 390, height: 844 });
  assert.equal(await debtor.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
  await debtor.screenshot({ path: '../.artifacts/m12-departure-mobile.png', fullPage: true });
  await debtor.getByRole('button', { name: 'Review departure', exact: true }).click();
  await debtor.getByRole('checkbox', { name: /I reviewed my statement/ }).check();
  await debtor.getByRole('button', { name: 'Leave household', exact: true }).click();
  await debtor.waitForURL(url => url.pathname === '/areas');
  const denied = await member.context.request.get('http://localhost:8080/api/v1' + root + '/history', { headers: { Origin: origin } });
  assert.equal(denied.status(), 404);
  await page.goto(home + '/history');
  await expect(page.getByText('member left', { exact: false }).first()).toBeVisible();
  assert.deepEqual(failures, []);
  await writeFile('../.artifacts/m12-live.json', JSON.stringify({ passed: true, checks: ['proposal without obligation effects', 'counterparty confirmation', 'two-party reversal', 'private cash preserved', 'shared history', 'own statement download', 'mobile layout', 'departure revoked access'] }, null, 2));
  console.log('Packaged M12 settlement, statement and departure checks passed.');
}
