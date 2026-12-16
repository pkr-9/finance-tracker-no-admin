-- Synthetic source-format fixtures. Never execute against an existing database.
TRUNCATE transactions, budgets, recurring_expenses, users CASCADE;
INSERT INTO users(id, username, email, password) VALUES
('00000000-0000-0000-0000-000000000001', 'fixture-alice', 'alice@example.invalid', 'synthetic-disabled-password'),
('00000000-0000-0000-0000-000000000002', 'fixture-bob', 'bob@example.invalid', 'synthetic-disabled-password');
INSERT INTO transactions(id, user_id, title, amount, type, category, date, notes) VALUES
('00000000-0000-0000-0000-000000000011','00000000-0000-0000-0000-000000000001','Salary',1000.10,'INCOME','Salary','2024-02-01','Fixture'),
('00000000-0000-0000-0000-000000000012','00000000-0000-0000-0000-000000000001','Groceries',123.45,'EXPENSE','Food','2024-02-29','Leap day'),
('00000000-0000-0000-0000-000000000013','00000000-0000-0000-0000-000000000001','Tea',0.10,'EXPENSE','Food','2024-02-15',NULL),
('00000000-0000-0000-0000-000000000014','00000000-0000-0000-0000-000000000001','Outside month',99.99,'EXPENSE','Food','2024-03-01',NULL),
('00000000-0000-0000-0000-000000000015','00000000-0000-0000-0000-000000000002','Private expense',999.99,'EXPENSE','Food','2024-02-29',NULL);
INSERT INTO budgets(id, user_id, category, limit_amount, month) VALUES
('00000000-0000-0000-0000-000000000021','00000000-0000-0000-0000-000000000001','Food',200.00,'2024-02-01');
INSERT INTO recurring_expenses(id, user_id, title, amount, frequency, day_of_period, category) VALUES
('00000000-0000-0000-0000-000000000031','00000000-0000-0000-0000-000000000001','Month-end rent',50.25,'MONTHLY',31,'Rent'),
('00000000-0000-0000-0000-000000000032','00000000-0000-0000-0000-000000000001','Monday travel',10.10,'WEEKLY',1,'Travel');
