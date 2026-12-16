-- Append only to the exact, previously qualified three-person synthetic run.
-- The caller verifies the project, live image IDs, loopback port and schema.
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '120s';
SELECT id FROM identity_registration_gate WHERE id=1 FOR UPDATE;
CREATE TEMP TABLE baseline ON COMMIT DROP AS
SELECT u.id, u.normalized_username, u.password_hash, p.privacy_version, p.terms_version
FROM identity_users u JOIN policy_acceptances p ON p.user_id=u.id
WHERE normalized_username=:'owner' AND normalized_email=:'owner'||'@example.invalid'
  AND u.status='ACTIVE' AND email_verified_at IS NOT NULL;
DO $$
BEGIN
  IF (SELECT count(*) FROM baseline) <> 1 OR
     (SELECT count(*) FROM identity_users) <> 3 OR
     (SELECT count(*) FROM workspaces) <> 3 OR
     (SELECT count(*) FROM identity_users u, baseline b WHERE
        u.normalized_username IN (b.normalized_username, replace(b.normalized_username,'_owner','_member'),
          replace(b.normalized_username,'_owner','_third')) AND
        u.normalized_email=u.normalized_username||'@example.invalid') <> 3 OR
     EXISTS (SELECT FROM legacy_migration_runs) THEN
    RAISE EXCEPTION 'Only the unscaled M21 synthetic journey is eligible';
  END IF;
END $$;

-- No password material leaves PostgreSQL. The isolated synthetic identities
-- share the one-time owner fixture password, with independent sessions.
CREATE TEMP TABLE actors ON COMMIT DROP AS
SELECT n, gen_random_uuid() AS uid, gen_random_uuid() AS w,
       replace(normalized_username,'_owner','_scale'||n) AS username
FROM baseline CROSS JOIN generate_series(1,97) AS n;
INSERT INTO identity_users(id,normalized_email,normalized_username,display_name,password_hash,
                           email_verified_at,status,adult_attested_at)
SELECT uid,username||'@example.invalid',username,'Test adult '||n,password_hash,now(),'ACTIVE',now()
FROM actors CROSS JOIN baseline;
INSERT INTO policy_acceptances(user_id,terms_version,privacy_version,accepted_at)
SELECT uid,terms_version,privacy_version,now() FROM actors CROSS JOIN baseline;
INSERT INTO workspaces(id,kind,owner_user_id,name,timezone,label_actor_id)
SELECT w,'PERSONAL',uid,'Scale area '||n,'Asia/Kolkata',uid FROM actors WHERE n<=20;
INSERT INTO memberships(workspace_id,user_id,role)
SELECT w,uid,'OWNER' FROM actors WHERE n<=20;
INSERT INTO memberships(workspace_id,user_id,role)
SELECT h.id,a.uid,'MEMBER' FROM actors a CROSS JOIN workspaces h
WHERE a.n<=7 AND h.kind='HOUSEHOLD' AND h.owner_user_id=(SELECT id FROM baseline);
INSERT INTO participants(id,workspace_id,user_id,kind)
SELECT gen_random_uuid(),m.workspace_id,m.user_id,'ADULT'
FROM memberships m JOIN actors a ON a.uid=m.user_id;

CREATE TEMP TABLE banks ON COMMIT DROP AS
SELECT a.*, k, gen_random_uuid() AS bank, gen_random_uuid() AS opening
FROM actors a CROSS JOIN LATERAL generate_series(1,CASE WHEN n IN (8,9) THEN 20 ELSE 1 END) AS k
WHERE n<=20;
INSERT INTO accounts(id,workspace_id,name,normalized_name,type,opening_date,created_by,label_actor_id)
SELECT bank,w,'Bank '||k,'bank '||k,'BANK','2024-01-01',uid,uid FROM banks;
INSERT INTO categories(id,workspace_id,name,normalized_name,applicable_type,archived,label_actor_id)
SELECT gen_random_uuid(),w,'Historical','historical','EXPENSE',true,uid FROM actors WHERE n IN (8,9);

CREATE TEMP TABLE entries ON COMMIT DROP AS
SELECT uid,w,bank,opening AS event,gen_random_uuid() AS revision,'OPENING' AS kind,
       'Opening balance' AS title,0::numeric AS amount,date '2024-01-01' AS day,null::uuid AS category
FROM banks
UNION ALL
SELECT b.uid,b.w,bank,gen_random_uuid(),gen_random_uuid(),'EXPENSE',
       CASE WHEN i=1 THEN 'Review entry' ELSE 'Groceries '||(i%12) END,
       100.00, date '2024-02-01'+(i%29),c.id
FROM generate_series(1,9980) AS i
JOIN banks b ON b.k=1+(i-1)%20 AND b.n IN (8,9)
JOIN categories c ON c.workspace_id=b.w AND c.applicable_type='EXPENSE'
  AND c.archived=(i%10=0);
INSERT INTO financial_events(id,workspace_id,kind,creator_user_id,source,command_id,operation_group_id)
SELECT event,w,kind,uid,'MANUAL',gen_random_uuid(),event FROM entries;
INSERT INTO event_revisions(id,workspace_id,event_id,revision_no,effective_date,title,amount,kind,actor_user_id)
SELECT revision,w,event,1,day,title,amount,kind,uid FROM entries;
UPDATE financial_events e SET current_revision_id=x.revision FROM entries x WHERE x.event=e.id;
INSERT INTO account_postings(id,workspace_id,account_id,event_id,revision_id,signed_amount,effective_date)
SELECT gen_random_uuid(),w,bank,event,revision,-amount,day FROM entries;
INSERT INTO report_effects(id,workspace_id,account_id,event_id,revision_id,category_id,effect_type,signed_amount,effective_date)
SELECT gen_random_uuid(),w,bank,event,revision,category,'CONSUMPTION',amount,day FROM entries WHERE kind='EXPENSE';
UPDATE accounts a SET opening_event_id=b.opening FROM banks b WHERE b.bank=a.id;
UPDATE usage_counters u SET active_event_count=x.total,account_count=x.accounts
FROM (SELECT w,count(*) total,count(DISTINCT bank) accounts FROM entries GROUP BY w) x WHERE u.workspace_id=x.w;

DO $$
BEGIN
  IF (SELECT count(*) FROM identity_users)<>100 OR
     (SELECT count(*) FROM memberships m JOIN workspaces w ON m.workspace_id=w.id WHERE w.kind='HOUSEHOLD')<>10 OR
     (SELECT count(*) FROM usage_counters WHERE active_event_count=10000 AND account_count=20)<>2 OR
     (SELECT sum(amount) FROM entries)<>1996000 THEN
    RAISE EXCEPTION 'Scale fixture counts disagree';
  END IF;
END $$;
SET CONSTRAINTS ALL IMMEDIATE;
-- This one transaction changes the ledger from a handful of rows to more
-- than 20,000. Collect statistics before timing queries instead of racing
-- autovacuum. Keep cold bulk-load observations separate in the report.
ANALYZE financial_events;
ANALYZE event_revisions;
ANALYZE account_postings;
ANALYZE report_effects;
COMMIT;
