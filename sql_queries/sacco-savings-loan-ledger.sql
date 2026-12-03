-- CREATE DATABASE sacco_savings_loan_ledger_db;

-- Create ENUM Types
CREATE TYPE "transaction_category_enum" AS ENUM ('DEPOSIT', 'WITHDRAWAL', 'DISBURSEMENT', 'LOAN_REPAYMENT', 'PENALTY', 'LOAN_INTEREST');
CREATE TYPE "entry_status_enum" AS ENUM ('PENDING', 'POSTED', 'REVERSED');
CREATE TYPE "loan_schedule_status_enum" AS ENUM ('PENDING', 'PAID', 'OVERDUE', 'PARTIAL');
CREATE TYPE "loan_penalty_status_enum" AS ENUM ('PENDING', 'PAID','PARTIAL');
CREATE TYPE "loan_status_enum" AS ENUM ('PENDING', 'ACTIVE', 'CLOSED', 'DEFAULTED', 'REJECTED');
CREATE TYPE "loan_classification_enum" AS ENUM ('PERFORMING', 'WATCH', 'SUBSTANDARD', 'DOUBTFUL', 'LOSS', 'UNCLASSIFIED');
CREATE TYPE "account_type_enum" AS ENUM ('SAVINGS', 'SHARES', 'DEPOSIT', 'LOAN', 'BANK_ASSET', 'BANK_EXPENSE', 'BANK_LIABILITY', 'INTEREST');
CREATE TYPE "account_category_enum" AS ENUM ('ASSET', 'LIABILITY', 'EQUITY', 'REVENUE', 'EXPENSE');

-- Create Tables
CREATE TABLE "general_ledger"(
    "id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY NOT NULL,
    "transaction_id" VARCHAR(255) NOT NULL,
    "transaction_reference" VARCHAR(255) NOT NULL,
    "account_no" VARCHAR(255) NOT NULL,
    -- "account_type" VARCHAR(255) NOT NULL,
    "transaction_category" "transaction_category_enum" NOT NULL,
    "debit_amount" DECIMAL(15, 2) NOT NULL,
    "credit_amount" DECIMAL(15, 2) NOT NULL,
    -- "running_balance" DECIMAL(15, 2) NOT NULL,
    "entry_status" "entry_status_enum" NOT NULL,
    -- "transaction_date_time" TIMESTAMP(0) WITH TIME ZONE NOT NULL,
    "date_created" TIMESTAMP(0) WITH TIME ZONE NOT NULL,
    "date_modified" TIMESTAMP(0) WITH TIME ZONE NOT NULL
);

-- ALTER TABLE "general_ledger" ADD CONSTRAINT "general_ledger_transaction_id_unique" UNIQUE("transaction_id");
-- ALTER TABLE "general_ledger" ADD CONSTRAINT "general_ledger_transaction_reference_unique" UNIQUE("transaction_reference");

CREATE TABLE "penalties"(
    "id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY NOT NULL,
    "penalty_id" VARCHAR(255) NOT NULL,
    "installment_id" VARCHAR(255) NOT NULL,
    "amount" DECIMAL(15, 2) NOT NULL,
    "status" "loan_penalty_status_enum" NOT NULL,
    "date_created" TIMESTAMP(0) WITH TIME ZONE NOT NULL,
    "date_modified" TIMESTAMP(0) WITH TIME ZONE NOT NULL
);

ALTER TABLE "penalties" ADD CONSTRAINT "penalties_penalty_id_unique" UNIQUE("penalty_id");

CREATE TABLE "loans_schedule"(
    "id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY NOT NULL,
    "installment_id" VARCHAR(255) NOT NULL,
    "loan_account_no" VARCHAR(255) NOT NULL,
    -- "installment_number" INTEGER NOT NULL,
    "due_date" DATE NOT NULL,
    "principal_amount" DECIMAL(15, 2) NOT NULL,
    "interest_amount" DECIMAL(15, 2) NOT NULL,
    "total_installment" DECIMAL(15, 2) NOT NULL,
    "status" "loan_schedule_status_enum" NOT NULL,
    "date_created" TIMESTAMP(0) WITH TIME ZONE NOT NULL,
    "date_modified" TIMESTAMP(0) WITH TIME ZONE NOT NULL
);

ALTER TABLE "loans_schedule" ADD CONSTRAINT "loans_schedule_installment_id_unique" UNIQUE("installment_id");

CREATE TABLE "loans"(
    "id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY NOT NULL,
    "loan_id" INT NOT NULL,
    "product_id" VARCHAR(255) NOT NULL,
    "member_no" INT NOT NULL,
    "loan_account_no" VARCHAR(255) NOT NULL,
    "loan_amount" DECIMAL(15, 2) NOT NULL,
    "loan_balance" DECIMAL(15, 2) NOT NULL,
    "loan_status" "loan_status_enum" NOT NULL,
    "loan_classification" "loan_classification_enum" NOT NULL,
    "locked_collateral_share_capital" DECIMAL(15, 2) NOT NULL,
    "loan_term_in_months" INT NOT NULL,
    "disbursement_date" TIMESTAMP(0) WITH TIME ZONE NULL,
    "date_created" TIMESTAMP(0) WITH TIME ZONE NOT NULL,
    "date_modified" TIMESTAMP(0) WITH TIME ZONE NOT NULL
);

-- ALTER TABLE "loans" ADD CONSTRAINT "loans_loan_id_unique" UNIQUE("loan_id");
ALTER TABLE "loans" ADD CONSTRAINT "loans_loan_account_no_unique" UNIQUE("loan_account_no");

CREATE TABLE "loan_products"(
    "id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY NOT NULL,
    "product_id" VARCHAR(255) NOT NULL,
    "product_name" VARCHAR(255) NOT NULL,
    "repayment_method" VARCHAR(255) NOT NULL,
    "interest_rate" DECIMAL(5, 2) NOT NULL,
    "term_in_months" INTEGER NOT NULL,
    "minimum_amount" DECIMAL(15, 2) NOT NULL,
    "maximum_amount" DECIMAL(15, 2) NOT NULL,
    "loan_multiplier_value" INTEGER NOT NULL,
    "loan_multiplier_variable" VARCHAR(255) NOT NULL,
    "penalty_percentage_on_installment" DECIMAL(5, 2) NOT NULL,
    "date_created" TIMESTAMP(0) WITH TIME ZONE NOT NULL,
    "date_modified" TIMESTAMP(0) WITH TIME ZONE NOT NULL
);

ALTER TABLE "loan_products" ADD CONSTRAINT "loan_products_product_id_unique" UNIQUE("product_id");

CREATE TABLE "shares_information"(
    "id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY NOT NULL,
    "share_price" DECIMAL(15, 2) NOT NULL,
    "date_created" TIMESTAMP(0) WITH TIME ZONE NOT NULL,
    "date_modified" TIMESTAMP(0) WITH TIME ZONE NOT NULL
);

CREATE TABLE "accounts"(
    "id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY NOT NULL,
    "member_no" INT,
    "account_id" INT NOT NULL,
    "account_no" VARCHAR(255) NOT NULL,
    "account_name" VARCHAR(255) NOT NULL,
    "available_balance" DECIMAL(15, 2) NOT NULL,
    "actual_balance" DECIMAL(15, 2) NOT NULL,
    "date_created" TIMESTAMP(0) WITH TIME ZONE NOT NULL,
    "date_modified" TIMESTAMP(0) WITH TIME ZONE NOT NULL
);

-- ALTER TABLE "accounts" ADD CONSTRAINT "accounts_account_id_unique" UNIQUE("account_id");
ALTER TABLE "accounts" ADD CONSTRAINT "accounts_account_no_unique" UNIQUE("account_no");

CREATE SEQUENCE "account_id_sequence"
START WITH 1001
INCREMENT BY 1;
CREATE TABLE "account_types"(
    "id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY NOT NULL,
    "account_id" INT DEFAULT nextval('account_id_sequence') NOT NULL,
    "account_title" VARCHAR(255) NOT NULL,
    "account_code" VARCHAR(255) NOT NULL,
    "account_type" "account_type_enum" NOT NULL,
    "account_category" "account_category_enum" NOT NULL,
    "account_description" TEXT NOT NULL,
    "date_created" TIMESTAMP(0) WITH TIME ZONE NOT NULL,
    "date_modified" TIMESTAMP(0) WITH TIME ZONE NOT NULL
);

ALTER TABLE "account_types" ADD CONSTRAINT "account_types_account_id_unique" UNIQUE("account_id");
ALTER TABLE "account_types" ADD CONSTRAINT "account_types_account_title_unique" UNIQUE("account_title");
ALTER TABLE "account_types" ADD CONSTRAINT "account_types_account_code_unique" UNIQUE("account_code");

CREATE SEQUENCE "member_no_sequence"
START WITH 1001
INCREMENT BY 1;

CREATE TABLE "members"(
    "id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY NOT NULL,
    "member_no" INT DEFAULT nextval('member_no_sequence') NOT NULL,
    "national_id" VARCHAR(255) NOT NULL,
    "email_address" VARCHAR(255) NOT NULL,
    "phone_number" VARCHAR(255) NOT NULL,
    "first_name" VARCHAR(255) NOT NULL,
    "middle_name" VARCHAR(255) NOT NULL,
    "surname" VARCHAR(255) NOT NULL,
    "date_created" TIMESTAMP(0) WITH TIME ZONE NOT NULL,
    "date_modified" TIMESTAMP(0) WITH TIME ZONE NOT NULL
);

ALTER TABLE "members" ADD CONSTRAINT "members_member_no_unique" UNIQUE("member_no");
ALTER TABLE "members" ADD CONSTRAINT "members_national_id_unique" UNIQUE("national_id");
ALTER TABLE "members" ADD CONSTRAINT "members_email_address_unique" UNIQUE("email_address");
ALTER TABLE "members" ADD CONSTRAINT "members_phone_number_unique" UNIQUE("phone_number");

CREATE SEQUENCE "user_no_sequence"
START WITH 1001
INCREMENT BY 1;
CREATE TABLE "users"(
    "id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY NOT NULL,
    "employee_no" INT DEFAULT nextval('user_no_sequence') NOT NULL,
    "national_id" VARCHAR(255) NOT NULL,
    "email_address" VARCHAR(255) NOT NULL,
    "phone_number" VARCHAR(255) NOT NULL,
    "role_id" VARCHAR(255) NOT NULL,
    "first_name" VARCHAR(255) NOT NULL,
    "middle_name" VARCHAR(255) NOT NULL,
    "surname" VARCHAR(255) NOT NULL,
    "date_created" TIMESTAMP(0) WITH TIME ZONE NOT NULL,
    "date_modified" TIMESTAMP(0) WITH TIME ZONE NOT NULL
);

ALTER TABLE "users" ADD CONSTRAINT "users_employee_no_unique" UNIQUE("employee_no");
ALTER TABLE "users" ADD CONSTRAINT "users_national_id_unique" UNIQUE("national_id");
ALTER TABLE "users" ADD CONSTRAINT "users_email_address_unique" UNIQUE("email_address");
ALTER TABLE "users" ADD CONSTRAINT "users_phone_number_unique" UNIQUE("phone_number");

CREATE SEQUENCE "role_id_sequence"
START WITH 1001
INCREMENT BY 1;
CREATE TABLE "roles"(
    "id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY NOT NULL,
    "role_id" INT DEFAULT nextval('role_id_sequence') NOT NULL,
    "role_title" VARCHAR(255) NOT NULL,
    "role_description" VARCHAR(255) NOT NULL,
    "date_created" TIMESTAMP(0) WITH TIME ZONE NOT NULL,
    "date_modified" TIMESTAMP(0) WITH TIME ZONE NOT NULL
);

ALTER TABLE "roles" ADD CONSTRAINT "roles_role_id_unique" UNIQUE("role_id");
ALTER TABLE "roles" ADD CONSTRAINT "roles_role_title_unique" UNIQUE("role_title");

-- Foreign Keys
ALTER TABLE "general_ledger" ADD CONSTRAINT "general_ledger_account_no_foreign" FOREIGN KEY("account_no") REFERENCES "accounts"("account_no");
-- loan accounts are also opened in "accounts", so the FK above covers them (see migrations/001)
CREATE INDEX "general_ledger_transaction_reference_idx" ON "general_ledger" ("transaction_reference");
CREATE INDEX "general_ledger_account_no_idx" ON "general_ledger" ("account_no");
ALTER TABLE "penalties" ADD CONSTRAINT "penalties_installment_id_foreign" FOREIGN KEY("installment_id") REFERENCES "loans_schedule"("installment_id");
ALTER TABLE "loans" ADD CONSTRAINT "loans_product_id_foreign" FOREIGN KEY("product_id") REFERENCES "loan_products"("product_id");
ALTER TABLE "accounts" ADD CONSTRAINT "accounts_account_id_foreign" FOREIGN KEY("account_id") REFERENCES "account_types"("account_id");
ALTER TABLE "accounts" ADD CONSTRAINT "accounts_member_no_foreign" FOREIGN KEY("member_no") REFERENCES "members"("member_no");
ALTER TABLE "loans_schedule" ADD CONSTRAINT "loans_schedule_loan_account_no_foreign" FOREIGN KEY("loan_account_no") REFERENCES "loans"("loan_account_no");
ALTER TABLE "loans" ADD CONSTRAINT "loans_member_no_foreign" FOREIGN KEY("member_no") REFERENCES "members"("member_no");
ALTER TABLE "loans" ADD CONSTRAINT "loans_loan_id_foreign" FOREIGN KEY("loan_id") REFERENCES "account_types"("account_id");

-- TO DO: Add auth_params

INSERT INTO "roles" ("role_title", "role_description", "date_created", "date_modified")
VALUES 
('ADMINISTRATOR', 'Manages system users', now(), now()),
('TREASURER', 'Manage finances and monitor accounts', now(), now()),
('TELLER', 'Perform roles on the banking floor like Onboarding Members, Processinf in person transactions, e.t.c', now(), now());

INSERT INTO "account_types" ("account_title", "account_code", "account_type", "account_category", "account_description", "date_created", "date_modified")
VALUES
('SAVINGS', 'SA', 'SAVINGS', 'LIABILITY', 'Primary savings account', now(), now()),
('SHARE CAPITAL', 'SH', 'SHARES', 'LIABILITY', 'Non withdrawable shares account', now(), now()),
('FIXED DEPOSIT', 'FD', 'DEPOSIT', 'LIABILITY', 'Withdrawable on exit deposit', now(), now()),
('LOAN', 'LN', 'LOAN', 'ASSET', 'Business loan account', now(), now()),
('INTEREST ACCOUNT', 'IA', 'INTEREST', 'REVENUE', 'Loan Interest Account', now(), now()),
('BANK CLEARING ACCOUNT INCOMING', 'BCAIN', 'BANK_LIABILITY', 'LIABILITY', 'Clearing Account', now(), now()),
('BANK CLEARING ACCOUNT OUTGOING', 'BCAOUT', 'BANK_ASSET', 'ASSET', 'Clearing Account', now(), now()),
('BANK_EXPENSE', 'BE', 'BANK_EXPENSE', 'EXPENSE', 'Expense Account', now(), now());

INSERT INTO "loan_products" ("product_id", "product_name", "repayment_method", "interest_rate", "term_in_months", "minimum_amount", "maximum_amount", "loan_multiplier_value", "loan_multiplier_variable", "penalty_percentage_on_installment", "date_created", "date_modified")
VALUES
('BLN', 'BUSINESS LOAN', 'REDUCING_BALANCE', 12, 12, 25000.00, 1000000.00, 3, 'SHARES', 5, now(), now());

INSERT INTO "shares_information" ("share_price", "date_created", "date_modified")
VALUES
(100, now(), now());

-- clearing_account and expense_account
INSERT INTO "accounts" ("account_id", "account_no", "account_name", "available_balance", "actual_balance", "date_created", "date_modified")
VALUES
((SELECT account_id FROM account_types WHERE account_code = 'BCAIN'), 'BCAIN-001', 'BANK CLEARING ACCOUNT INCOMING', 0.00, 0.00, now(), now()),
((SELECT account_id FROM account_types WHERE account_code = 'BCAOUT'), 'BCAOUT-001', 'BANK CLEARING ACCOUNT OUTGOING', 500000.00, 500000.00, now(), now()),
((SELECT account_id FROM account_types WHERE account_code = 'BE'), 'BE-001', 'BANK EXPENSE', 0.00, 0.00, now(), now());