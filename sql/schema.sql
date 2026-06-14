-- =====================================================================
-- Smart Expense Tracker - SQL Server schema (single source of truth)
--
-- Run once in SSMS. Drops and re-creates every application table, so do
-- NOT run on a database that holds data you want to keep.
--
-- Tables:
--   Users               accounts + admin flag
--   Categories          expense categories (seeded)
--   Expenses            individual spends
--   Budgets             monthly category limits
--   RecurringExpenses   "repeat this expense" rules (scheduler-driven)
--   PeopleLedger        IOUs to / from people
--   Loans               bank loans with EMI + payment tracking
--   Investments         stocks / funds / FDs with live or manual prices
--   AuditLog            security-interesting events
-- =====================================================================

IF DB_ID('ExpenseTrackerDB') IS NULL
    CREATE DATABASE ExpenseTrackerDB;
GO

USE ExpenseTrackerDB;
GO

SET QUOTED_IDENTIFIER ON;
GO

-- Drop in dependency order (children first) so FKs don't complain.
IF OBJECT_ID('dbo.AuditLog',          'U') IS NOT NULL DROP TABLE dbo.AuditLog;
IF OBJECT_ID('dbo.Investments',       'U') IS NOT NULL DROP TABLE dbo.Investments;
IF OBJECT_ID('dbo.Loans',             'U') IS NOT NULL DROP TABLE dbo.Loans;
IF OBJECT_ID('dbo.PeopleLedger',      'U') IS NOT NULL DROP TABLE dbo.PeopleLedger;
IF OBJECT_ID('dbo.RecurringExpenses', 'U') IS NOT NULL DROP TABLE dbo.RecurringExpenses;
IF OBJECT_ID('dbo.Budgets',           'U') IS NOT NULL DROP TABLE dbo.Budgets;
IF OBJECT_ID('dbo.Expenses',          'U') IS NOT NULL DROP TABLE dbo.Expenses;
IF OBJECT_ID('dbo.Categories',        'U') IS NOT NULL DROP TABLE dbo.Categories;
IF OBJECT_ID('dbo.Users',             'U') IS NOT NULL DROP TABLE dbo.Users;
GO

-- ---------------------------------------------------------------- Users
CREATE TABLE dbo.Users (
    user_id        INT IDENTITY(1,1) PRIMARY KEY,
    username       VARCHAR(50)  NOT NULL UNIQUE,
    email          VARCHAR(100) NOT NULL UNIQUE,
    password_hash  VARCHAR(255) NOT NULL,
    is_admin       BIT          NOT NULL CONSTRAINT DF_Users_IsAdmin DEFAULT 0,
    created_at     DATETIME     NOT NULL DEFAULT GETDATE()
);
GO

-- ---------------------------------------------------------- Categories
CREATE TABLE dbo.Categories (
    category_id   INT IDENTITY(1,1) PRIMARY KEY,
    name          VARCHAR(50)  NOT NULL UNIQUE,
    description   VARCHAR(255) NULL
);
GO

INSERT INTO dbo.Categories (name, description) VALUES
    ('Food',          'Groceries, restaurants, snacks'),
    ('Transport',     'Fuel, taxi, public transport'),
    ('Entertainment', 'Movies, games, subscriptions'),
    ('Utilities',     'Electricity, water, internet'),
    ('Healthcare',    'Medicines, doctor visits'),
    ('Shopping',      'Clothes, gadgets, household'),
    ('Education',     'Books, courses, tuition'),
    ('Other',         'Miscellaneous');
GO

-- ------------------------------------------------------------- Expenses
CREATE TABLE dbo.Expenses (
    expense_id    INT IDENTITY(1,1) PRIMARY KEY,
    user_id       INT            NOT NULL,
    category_id   INT            NOT NULL,
    amount        DECIMAL(10, 2) NOT NULL CHECK (amount > 0),
    description   VARCHAR(255)   NULL,
    expense_date  DATE           NOT NULL,
    created_at    DATETIME       NOT NULL DEFAULT GETDATE(),
    CONSTRAINT FK_Expenses_Users      FOREIGN KEY (user_id)     REFERENCES dbo.Users(user_id),
    CONSTRAINT FK_Expenses_Categories FOREIGN KEY (category_id) REFERENCES dbo.Categories(category_id)
);
CREATE INDEX IX_Expenses_User_Date ON dbo.Expenses(user_id, expense_date DESC);
CREATE INDEX IX_Expenses_Category  ON dbo.Expenses(category_id);
GO

-- -------------------------------------------------------------- Budgets
CREATE TABLE dbo.Budgets (
    budget_id     INT IDENTITY(1,1) PRIMARY KEY,
    user_id       INT            NOT NULL,
    category_id   INT            NULL,                  -- NULL = overall monthly budget
    monthly_limit DECIMAL(10, 2) NOT NULL CHECK (monthly_limit > 0),
    month         INT            NOT NULL CHECK (month BETWEEN 1 AND 12),
    year          INT            NOT NULL,
    CONSTRAINT FK_Budgets_Users      FOREIGN KEY (user_id)     REFERENCES dbo.Users(user_id),
    CONSTRAINT FK_Budgets_Categories FOREIGN KEY (category_id) REFERENCES dbo.Categories(category_id),
    CONSTRAINT UQ_Budget UNIQUE (user_id, category_id, month, year)
);
GO

-- ---------------------------------------------------- RecurringExpenses
-- A scheduler ticks hourly and inserts an Expense row each time a rule's
-- next_due is on or before today, then advances next_due by cadence.
CREATE TABLE dbo.RecurringExpenses (
    recurring_id  INT IDENTITY(1,1) PRIMARY KEY,
    user_id       INT            NOT NULL,
    category_id   INT            NOT NULL,
    amount        DECIMAL(10, 2) NOT NULL CHECK (amount > 0),
    description   VARCHAR(255)   NULL,
    cadence       VARCHAR(20)    NOT NULL CHECK (cadence IN ('DAILY','WEEKLY','MONTHLY')),
    next_due      DATE           NOT NULL,
    last_run      DATE           NULL,
    active        BIT            NOT NULL DEFAULT 1,
    created_at    DATETIME       NOT NULL DEFAULT GETDATE(),
    CONSTRAINT FK_Recurring_Users      FOREIGN KEY (user_id)     REFERENCES dbo.Users(user_id),
    CONSTRAINT FK_Recurring_Categories FOREIGN KEY (category_id) REFERENCES dbo.Categories(category_id)
);
CREATE INDEX IX_Recurring_User_Due ON dbo.RecurringExpenses(user_id, next_due);
CREATE INDEX IX_Recurring_Due      ON dbo.RecurringExpenses(active, next_due);
GO

-- --------------------------------------------------------- PeopleLedger
-- IOUs.  direction:  GIVE = user gave money out (asset, to receive back)
--                    TAKE = user took money in  (liability, to pay back)
--        status:     PENDING | SETTLED
--        due_date:   optional return-by date; NULL = open-ended
CREATE TABLE dbo.PeopleLedger (
    ledger_id    INT IDENTITY(1,1) PRIMARY KEY,
    user_id      INT             NOT NULL,
    person_name  VARCHAR(120)    NOT NULL,
    amount       DECIMAL(10, 2)  NOT NULL CHECK (amount > 0),
    direction    VARCHAR(10)     NOT NULL CHECK (direction IN ('GIVE','TAKE')),
    txn_date     DATE            NOT NULL,
    due_date     DATE            NULL,
    note         VARCHAR(500)    NULL,
    status       VARCHAR(10)     NOT NULL DEFAULT 'PENDING'
                 CHECK (status IN ('PENDING','SETTLED')),
    created_at   DATETIME        NOT NULL DEFAULT GETDATE(),
    settled_at   DATETIME        NULL,
    CONSTRAINT FK_Ledger_Users FOREIGN KEY (user_id) REFERENCES dbo.Users(user_id)
);
CREATE INDEX IX_Ledger_User_Status ON dbo.PeopleLedger(user_id, status);
CREATE INDEX IX_Ledger_User_Person ON dbo.PeopleLedger(user_id, person_name);
CREATE INDEX IX_Ledger_User_Date   ON dbo.PeopleLedger(user_id, txn_date);
CREATE INDEX IX_PeopleLedger_DueDate ON dbo.PeopleLedger(user_id, due_date)
    WHERE due_date IS NOT NULL;
GO

-- ---------------------------------------------------------------- Loans
-- Bank loans with auto-computed EMI.  emis_paid + last_paid_month track
-- which months have been marked paid; status flips to CLOSED on the last
-- payment.
CREATE TABLE dbo.Loans (
    loan_id           INT IDENTITY(1,1) PRIMARY KEY,
    user_id           INT             NOT NULL,
    loan_type         VARCHAR(40)     NOT NULL,
    bank_name         VARCHAR(120)    NOT NULL,
    principal_amount  DECIMAL(14, 2)  NOT NULL CHECK (principal_amount > 0),
    interest_rate     DECIMAL(6, 3)   NOT NULL CHECK (interest_rate >= 0),
    tenure_months     INT             NOT NULL CHECK (tenure_months > 0),
    start_date        DATE            NOT NULL,
    emi_amount        DECIMAL(14, 2)  NOT NULL CHECK (emi_amount > 0),
    emis_paid         INT             NOT NULL DEFAULT 0 CHECK (emis_paid >= 0),
    last_paid_month   CHAR(7)         NULL,                 -- 'YYYY-MM' or NULL
    status            VARCHAR(10)     NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE','CLOSED')),
    note              VARCHAR(500)    NULL,
    created_at        DATETIME2       NOT NULL DEFAULT SYSDATETIME(),
    CONSTRAINT FK_Loans_Users FOREIGN KEY (user_id) REFERENCES dbo.Users(user_id)
);
CREATE INDEX IX_Loans_User      ON dbo.Loans(user_id, status);
CREATE INDEX IX_Loans_StartDate ON dbo.Loans(user_id, start_date DESC);
GO

-- ---------------------------------------------------------- Investments
-- Stocks / funds / FDs / gold etc.
-- ticker_symbol: live price via Yahoo Finance (e.g. RELIANCE.NS, AAPL)
-- manual_price : used when ticker_symbol is NULL (e.g. FDs)
CREATE TABLE dbo.Investments (
    investment_id     INT IDENTITY(1,1) PRIMARY KEY,
    user_id           INT             NOT NULL,
    asset_name        VARCHAR(120)    NOT NULL,
    ticker_symbol     VARCHAR(40)     NULL,
    investment_type   VARCHAR(40)     NOT NULL,
    quantity          DECIMAL(18, 6)  NOT NULL CHECK (quantity > 0),
    purchase_price    DECIMAL(14, 4)  NOT NULL CHECK (purchase_price > 0),
    purchase_date     DATE            NOT NULL,
    manual_price      DECIMAL(14, 4)  NULL,
    note              VARCHAR(500)    NULL,
    created_at        DATETIME2       NOT NULL DEFAULT SYSDATETIME(),
    CONSTRAINT FK_Investments_Users FOREIGN KEY (user_id) REFERENCES dbo.Users(user_id)
);
CREATE INDEX IX_Investments_User ON dbo.Investments(user_id, purchase_date DESC);
GO

-- ------------------------------------------------------------- AuditLog
-- Security-interesting events.  user_id is nullable because failed-login
-- attempts have no known user.
CREATE TABLE dbo.AuditLog (
    audit_id    BIGINT IDENTITY(1,1) PRIMARY KEY,
    user_id     INT          NULL,
    action      VARCHAR(40)  NOT NULL,           -- LOGIN_OK, LOGIN_FAIL, REGISTER, PWD_RESET, ...
    detail      VARCHAR(255) NULL,
    occurred_at DATETIME     NOT NULL CONSTRAINT DF_Audit_When DEFAULT GETDATE(),
    CONSTRAINT FK_Audit_Users FOREIGN KEY (user_id) REFERENCES dbo.Users(user_id)
);
CREATE INDEX IX_Audit_When      ON dbo.AuditLog(occurred_at DESC);
CREATE INDEX IX_Audit_User_When ON dbo.AuditLog(user_id, occurred_at DESC);
GO

PRINT 'ExpenseTrackerDB schema created successfully.';
