-- Preserve V14's checksum for existing databases. Including the workspace in the
-- window partition lets PostgreSQL push scoped report predicates below WindowAgg.
CREATE OR REPLACE VIEW freelance_cost_effects AS
    WITH costs AS (
      SELECT f.*,coalesce(l.target_event_id,f.event_id) cost_id,
        coalesce(c.nature,CASE WHEN f.effect_type='TAX_PAYMENT' THEN 'TAX' ELSE 'OPERATING' END) nature,coalesce(c.business_use_percent,100) percent,
        sum(-f.amount) OVER (PARTITION BY f.workspace_id,l.target_event_id ORDER BY f.effective_date,f.event_id ROWS UNBOUNDED PRECEDING) refund_through
      FROM ledger_original_effects f JOIN workspaces w ON w.id=f.workspace_id AND w.kind='FREELANCE'
      LEFT JOIN event_links l ON l.workspace_id=f.workspace_id AND l.source_event_id=f.event_id AND l.link_type='REFUND_OF'
      LEFT JOIN business_classifications c ON c.workspace_id=f.workspace_id AND c.event_id=coalesce(l.target_event_id,f.event_id)
      WHERE f.effect_type IN ('CONSUMPTION','TAX_PAYMENT')
    )
    SELECT *,CASE WHEN amount<0 THEN
      -(round(refund_through*percent/100,2)-round((refund_through+amount)*percent/100,2))
      ELSE round(amount*percent/100,2) END business_amount
    FROM costs;
