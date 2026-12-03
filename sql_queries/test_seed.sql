-- Test-only data for scripts/api_smoke_test.py: a TELLER staff user with employee_no 9001.
-- Safe to run more than once. Do not load into a production database.
INSERT INTO "users" ("employee_no", "national_id", "email_address", "phone_number", "role_id", "first_name", "middle_name", "surname", "date_created", "date_modified")
SELECT 9001, '00009001', 'test.teller@example.com', '254700009001', r.role_id::text, 'Test', '', 'Teller', NOW(), NOW()
FROM "roles" r
WHERE r.role_title = 'TELLER'
ON CONFLICT DO NOTHING;
