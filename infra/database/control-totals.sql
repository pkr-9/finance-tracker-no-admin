SELECT json_build_object(
  'schemaVersion',(SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank DESC LIMIT 1),
  'identities',(SELECT count(*) FROM identity_users),
  'workspaces',(SELECT count(*) FROM workspaces),
  'events',(SELECT count(*) FROM financial_events),
  'revisions',(SELECT count(*) FROM event_revisions),
  'postings',(SELECT count(*) FROM account_postings),
  'postingSum',(SELECT coalesce(sum(signed_amount),0)::text FROM account_postings),
  'postingAbsoluteSum',(SELECT coalesce(sum(abs(signed_amount)),0)::text FROM account_postings),
  'reportSum',(SELECT coalesce(sum(signed_amount),0)::text FROM report_effects),
  'obligationSum',(SELECT coalesce(sum(signed_amount),0)::text FROM obligation_entries),
  'unbalancedHouseholds',(SELECT count(*) FROM (SELECT workspace_id FROM obligation_entries GROUP BY workspace_id HAVING sum(signed_amount)<>0) invalid),
  'invoices',(SELECT count(*) FROM invoices),
  'invoiceFaceValue',(SELECT coalesce(sum(total),0)::text FROM invoices),
  'currentAllocatedCash',(SELECT coalesce(sum(a.cash),0)::text FROM receipt_invoice_allocations a JOIN freelance_receipts r ON r.event_id=a.event_id AND r.version=a.version JOIN financial_events e ON e.id=a.event_id AND e.state='POSTED'),
  'currentWithholding',(SELECT coalesce(sum(a.withholding),0)::text FROM receipt_invoice_allocations a JOIN freelance_receipts r ON r.event_id=a.event_id AND r.version=a.version JOIN financial_events e ON e.id=a.event_id AND e.state='POSTED')
);
