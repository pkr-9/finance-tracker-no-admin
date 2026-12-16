import { formatMoney } from '../../shared/money';
import type { Allocation, SplitPreview } from './householdApi';

export function AllocationView({ allocation }: { allocation: Allocation | SplitPreview }) {
  const saved = !('sharingDisclosure' in allocation);
  const refund = saved && allocation.kind === 'HOUSEHOLD_REFUND';
  return <div>
    <h3>{refund ? 'Who received the refund' : 'Who paid'}</h3>
    {allocation.payers.length === 0 ? <p>No purchase allocation for this funding movement.</p> :
      <ul>{allocation.payers.map((payer, index) =>
        <li key={payer.id ?? index}>{payer.displayName}{payer.sharedAccountId && ' (joint funds)'}: {formatMoney(payer.amount)}</li>
      )}</ul>}
    {allocation.shares.length > 0 && <>
      <h3>{refund ? 'Whose spending was reduced' : 'Who consumed it'}</h3>
      <ul>{allocation.shares.map(share =>
        <li key={share.participantId}>
          {share.displayName}: {formatMoney(share.amount)}
          {share.responsibleAdultId !== share.participantId && <> · Responsibility: {share.responsibleAdultName}</>}
        </li>
      )}</ul>
    </>}
    {allocation.obligations.length > 0 && <>
      <h3>{saved ? 'Balance change in this revision' : 'Member balances from this purchase'}</h3>
      <p>{saved
        ? 'A positive change increases a member’s balance. A negative change decreases it. See Household for current balances.'
        : 'Positive means the member is owed money. Negative means they owe money. Only the part paid by members affects these balances.'}</p>
      <ul>{allocation.obligations.map(obligation =>
        <li key={obligation.participantId}>{obligation.displayName}: {formatMoney(obligation.amount)}</li>
      )}</ul>
    </>}
  </div>;
}
