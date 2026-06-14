# Smart Expense Tracker

A multi-user web application for tracking personal expenses, setting category
budgets, and reviewing spending trends. Built end-to-end as a learning project
with **plain Java 17 + Servlet/JSP on embedded Jetty + SQL Server**, no
heavyweight framework on the back end.

> The original brief asked for an "AI-Powered Smart Expense Tracker". The
> rules engine that suggests categories and flags overspending is rule-based,
> not a large-language-model call — it makes deterministic decisions from the
> user's own history. That keeps the app self-contained (no API keys, no
> network round-trip) while still giving the "smart" UX of auto-categorisation
> and budget warnings.

---

## What the app does

### Core
- **Accounts**: register, log in, log out. Passwords are stored with
  PBKDF2-HMAC-SHA256 (150 000 iterations + per-account random salt).
- **Expenses**: add / edit / delete, with category, amount, date, and
  description. List view supports keyword + category + date-range filtering.
- **Recurring expenses**: schedule monthly / weekly templates; a background
  scheduler materialises due rows on every server start and once an hour
  afterwards.
- **Budgets**: per-category monthly limits plus an optional overall cap.
  The home page shows progress bars + a warning when you cross 80% / 100%.

### Reports & insights
- **Charts**: a hand-rolled SVG pie + bar report (no JS chart library).
- **Insights**: top-3 categories, month-over-month delta, and "you spent
  more on X than usual" callouts driven by your last 90 days.

### Admin & operations
- **Admin role**: a flag on the user row unlocks `/admin`, where an
  administrator can promote/demote other users and view a 100-row audit log.
  Self-toggle is blocked to prevent single-admin lockout.
- **Audit log**: LOGIN_OK, LOGIN_FAIL, REGISTER, LOGOUT, ADMIN_TOGGLE,
  PWD_RESET_REQ, PWD_RESET_DONE. Writes are best-effort: an audit failure
  never blocks the user's actual request.
- **Password reset**: hashed-token flow (SHA-256 stored, raw token issued
  once), single-use, 30-minute TTL. The "if an account exists, a link has
  been generated" UX deliberately denies account enumeration, and reset
  links are never rendered back in the browser.
- **CSV import / export**: round-trippable export, line-level error reporting
  on import, inserted in a single transaction.

### Security baseline
- PBKDF2 password hashing with legacy salted-SHA-256 verification fallback,
  so old rows still log in but get re-hashed on next password change.
- Session-based auth with an `AuthFilter` allow-list of public paths.
- Synchronizer-token CSRF protection on every POST except a tiny set of
  pre-auth pages (`/login`, `/register`, `/forgot`).
- Generic `"Invalid credentials"` message on both wrong-password and
  unknown-username paths.
- Input validation (length, range, allowed characters) at the service
  boundary; SQL is parameterised end-to-end.

---

## Tech stack

| Layer | Choice | Why |
|---|---|---|
| Language | Java 17 | LTS + records + `String::lines` |
| Build | Maven 3.9.x | exec:java for dev, shade for the console fat-jar |
| Web | Embedded Jetty 11 (jakarta.*) + Apache Jasper + JSTL 2.0 | One `mvn exec:java` boots everything; no external Tomcat |
| DB | SQL Server (Express works) via mssql-jdbc 12.6 | Matches the brief |
| Pool | HikariCP 5.1 | Pool-aware connection handout, fast |
| Logging | SLF4J 2.0 + slf4j-simple | Single binding, zero config |
| Tests | JUnit 5.10 with hand-rolled fakes | No Mockito ⇒ fast cold start |

Connection pool defaults live in `DBConnection`. Credentials are read from
environment variables `DB_URL`, `DB_USER`, `DB_PASSWORD`, falling back to the
development defaults (`localhost\SQLEXPRESS`, sa) when unset.

---

## Project layout

```
src/main/java/com/expensetracker/
    ai/         rule-based suggestion + insight engine
    dao/        DAO interfaces
    dao/impl/   JDBC implementations (parameterised SQL only)
    exception/  AuthenticationException, InvalidInputException, DatabaseException
    main/       ExpenseTrackerApp (console CLI from earlier phases)
    model/      User, Expense, Category, Budget, RecurringExpense, AuditEvent
    service/    business logic + validation (UserService, ExpenseService, ...)
    util/       PasswordUtil, InputValidator, Csv, DBConnection, ...
    web/        Jetty bootstrap, servlets, filters, AppContext wiring

src/main/webapp/WEB-INF/views/   JSPs (JSTL + EL only, no scriptlets)
src/main/webapp/static/          stylesheet + favicon

sql/    schema.sql (single file: every table + seed categories + indexes)
src/test/java/...   JUnit 5 suite (37 tests, no DB required)
```

The architecture is the same in every direction: **UI servlet → Service → DAO
interface → DAO impl**. Services are wired once in `AppContext` and surfaced
through the `Services` accessor — that's our hand-rolled DI container and the
seam every test takes advantage of.

Optional policy: set `auth.allowedEmailDomains` in `db.properties` (comma-
separated) to allow registration only from approved email domains.

For production-like forgot-password behavior, configure SMTP keys in
`db.properties` (`smtp.host`, `smtp.port`, `smtp.username`, `smtp.password`,
`smtp.fromEmail`, etc.). When configured, reset links are sent only by email
and are not shown in the browser.

Google OAuth login/signup is also supported. Configure
`google.oauth.clientId` and `google.oauth.clientSecret` in `db.properties`,
then add the callback URL below in Google Cloud Console:

`http://localhost:8080/oauth/google/callback`

---

## Getting started

### Prerequisites
- JDK 17 (Temurin / Oracle / Microsoft — any 17 LTS works)
- Maven 3.9+
- SQL Server (Express is fine). Default expected instance: `localhost\SQLEXPRESS`.

### 1. Create the database

Open SSMS (or `sqlcmd`) and run the single schema script:

```sql
:r sql/schema.sql       -- creates DB + every table + seed categories
```

Or from PowerShell:
```powershell
sqlcmd -S localhost\SQLEXPRESS -U sa -P '<your-password>' -i sql\schema.sql
```

### 2. Configure credentials (optional)

The app reads:
```
DB_URL       (default: jdbc:sqlserver://localhost\SQLEXPRESS;databaseName=ExpenseTrackerDB;encrypt=true;trustServerCertificate=true)
DB_USER      (default: sa)
DB_PASSWORD  (no default — set this in production)
```

### 3. Run the web app

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17.0.19'
$env:Path      = "C:\Maven\apache-maven-3.9.16\bin;$env:JAVA_HOME\bin;$env:Path"

mvn exec:java
```

Then browse to <http://localhost:8080/>. Register an account on the first
visit. To promote yourself to admin:

```powershell
sqlcmd -S localhost\SQLEXPRESS -U sa -P '<pw>' -d ExpenseTrackerDB `
       -Q "UPDATE dbo.Users SET is_admin = 1 WHERE username = '<your-name>'"
```

Log out and back in (the user object is snapshotted at login time, so the new
flag is picked up on the next session).

### 4. Run the tests

```powershell
mvn test
```

Expect 37 tests passing in a few seconds. The suite does **not** touch SQL
Server — services are exercised against in-memory DAO fakes. Two warnings
about "simulated DB failure" are expected; they come from the AuditService
test that deliberately throws to prove the service swallows the error.

### 5. Smoke-test the running server

Three PowerShell scripts at the repo root drive the live HTTP API for the
features that are hardest to cover with JUnit:

| Script | What it covers |
|---|---|
| `smoke-csv.ps1`   | CSV export → re-import round-trip |
| `smoke-chart.ps1` | SVG chart rendering + content-type sanity |
| `smoke-admin.ps1` | admin role gating, audit log, password-reset flow |

Each script is self-cleaning and PowerShell 5.1 compatible. Start the server
in one terminal, then run a script from another.

---

## Design decisions worth knowing

- **No ORM**. JDBC + `PreparedStatement` keeps SQL inspectable and forces
  parameterisation. Every DAO method is a few lines.
- **Constructor injection + a tiny `AppContext`** instead of Spring. The whole
  wiring lives in one readable class and every service is trivially testable.
- **Filters are policy, servlets are mechanism**. `AuthFilter` does
  session-required gating, `CsrfFilter` does double-submit token checking,
  `AccessLogFilter` does timing. Servlets just translate request ↔ service.
- **Best-effort auditing**. `AuditService.record()` is wrapped in a try/catch
  that downgrades any failure to a JUL warning. Auditing must not be a single
  point of failure for the login button.
- **No JavaScript build tool**. There's a couple of `<script>` snippets and
  one SVG chart rendered server-side. The point was to demonstrate the Java
  side, not to ship a React app.

---

## Maintenance commands

```powershell
mvn clean                          # remove target/
mvn package                        # build target/expense-tracker.jar (web)
                                   #   + target/expense-tracker-jar-with-dependencies.jar (console CLI)
mvn test                           # 37 unit tests
mvn -q exec:java                   # start the web app (quiet)
java -jar target/expense-tracker-jar-with-dependencies.jar    # original console UI
```

---

## License

Educational project. Use freely.
