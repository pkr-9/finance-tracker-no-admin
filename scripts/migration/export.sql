-- Run ONLY against an isolated restored source or a frozen reviewed source.
-- Output contains private identities/password hashes: encrypted storage, never Git/logs.
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SELECT json_build_object('format',1,
 'users',(SELECT coalesce(json_agg(r ORDER BY id),'[]') FROM (SELECT id,username,email,password FROM users) r),
 'transactions',(SELECT coalesce(json_agg(r ORDER BY id),'[]') FROM (SELECT id,user_id,title,amount::text,type,category,date::text,notes FROM transactions) r),
 'budgets',(SELECT coalesce(json_agg(r ORDER BY id),'[]') FROM (SELECT id,user_id,category,limit_amount::text,month::text FROM budgets) r),
 'recurring_expenses',(SELECT coalesce(json_agg(r ORDER BY id),'[]') FROM (SELECT id,user_id,title,amount::text,frequency,day_of_period,category FROM recurring_expenses) r));
COMMIT;
