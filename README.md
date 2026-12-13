<h1 align="center">💰 Expense Tracker</h1>

<p align="center">
  Personal finance and shared expenses: budgets that project where the month will end, recurring bills, bank-statement import, and group settle-up in the provably fewest payments.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white"/>
  <img src="https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F?style=flat-square&logo=springboot&logoColor=white"/>
  <img src="https://img.shields.io/badge/Spring%20Security-JWT-6DB33F?style=flat-square&logo=springsecurity&logoColor=white"/>
  <img src="https://img.shields.io/badge/PostgreSQL-16-4169E1?style=flat-square&logo=postgresql&logoColor=white"/>
  <img src="https://img.shields.io/badge/Astro-5-BC52EE?style=flat-square&logo=astro&logoColor=white"/>
  <img src="https://img.shields.io/badge/React-18-20232A?style=flat-square&logo=react&logoColor=61DAFB"/>
  <img src="https://img.shields.io/badge/Tailwind-4-06B6D4?style=flat-square&logo=tailwindcss&logoColor=white"/>
</p>

<p align="center">
  <a href="https://razi-king.github.io/expense-tracker/login"><b>Live app</b></a> (press <i>Explore with a demo account</i>) ·
  <a href="https://razi-king.github.io/expense-tracker/how-settle-up-works"><b>How settle-up works</b></a>
</p>

## What's interesting in here

### Settle-up in the fewest payments
After a trip everyone has a balance. The usual method (biggest debtor pays biggest creditor, repeat) is often one payment or more from optimal. A payment can clear at most one person, and a group whose balances sum to zero always needs exactly *k − 1* payments, so the minimum is **n − (most disjoint zero-sum groups)**. [`SettleUp.java`](expense-tracker-backend/src/main/java/com/example/expensetracker/group/SettleUp.java) finds that with a bitmask DP over subsets (exact up to 18 people, greedy beyond). The tests check it against brute force on thousands of random groups. The [explainer page](https://razi-king.github.io/expense-tracker/how-settle-up-works) runs the same algorithm in the browser.

### Money is never a float
Group amounts are integer paise end to end. [`Splitter`](expense-tracker-backend/src/main/java/com/example/expensetracker/group/Splitter.java) splits equally, by exact amounts, by percentage (basis points) or by shares using largest-remainder rounding: ₹100 three ways is 33.34 + 33.33 + 33.33, and the parts always sum to the total. That property is tested on 20,000 random splits.

### Concurrency is handled by the database, not hoped for
| Situation | What makes it safe |
|---|---|
| Two people edit the same group expense | `@Version` optimistic lock → `409 Someone else changed this expense…` |
| The same statement is imported twice, or from two tabs at once | `(user, fingerprint)` unique key + `INSERT … ON CONFLICT DO NOTHING` |
| A recurring bill is caught up by the hourly job and a page load at the same moment | `(rule, date)` unique key + a `PESSIMISTIC_WRITE` lock on the rule |
| Two identical coffees on one statement | Each line's fingerprint includes its position among identical lines, so both import |

### Statement import that understands Indian bank CSVs
[`StatementParser`](expense-tracker-backend/src/main/java/com/example/expensetracker/imports/StatementParser.java) finds the header row under the bank's preamble and handles separate withdrawal/deposit columns, Dr/Cr type columns and signed amounts. It reads Indian digit grouping (`1,23,456.50`) and a dozen date formats. [`Categorizer`](expense-tracker-backend/src/main/java/com/example/expensetracker/imports/Categorizer.java) turns `UPI/412345678901/SWIGGY INSTAMART/swiggy@icici/Pay` into *Swiggy Instamart*. Categories follow how **you** filed that merchant before, and keyword rules apply only when it's new. The preview flags lines already imported, and likely duplicates of something you typed in by hand. Nothing is saved until you confirm.

### Budgets and insights compare you with yourself
Budgets project month-end spend from the current run rate, rank the riskiest first, and say how much per day is left. Insights flag a category as unusual only when it's more than two standard deviations and at least ₹500 above your own recent months, so small or new categories don't raise false alarms, and show top merchants, a weekday pattern and the share of fixed costs.

## Features

- **Overview:** monthly totals, category donut, 6-month trend, budget bars, where each expense came from (manual / recurring / imported)
- **Groups:** invite codes, guests without accounts, four split types with a live preview, settle-up plan with *mark paid*, activity log
- **Budgets**, **recurring expenses** (weekly / monthly / yearly; the 31st becomes the last day of short months; past dates are backfilled once), **statement import**, **insights**
- **One-click demo account** with four months of data, so reviewers don't need to sign up
- **Security:** stateless JWT, BCrypt, every query scoped to the signed-in user; strangers get `404` for other people's groups
- **One error shape** (`{status, error, message, fields}`) shown next to the matching field

## Tests

| Suite | What it covers |
|---|---|
| Unit (JUnit) | Splitter, SettleUp (vs brute force), StatementParser, Categorizer, Schedule, Stats |
| API (MockMvc on Postgres) | auth, CRUD, isolation, groups (splits, stale edits, settling, privacy), budgets, recurring backfill, import (learned categories, concurrent commits), insights |
| End to end ([`e2e/run.mjs`](e2e/run.mjs)) | the real API and the built site in Chromium: demo account, settle-up, percentage split validation, budgets, recurring, import + re-import, insights, mobile layout, no console errors |

All three run in GitHub Actions on every push.

## API

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/auth/register`, `/api/auth/login` | → `{token, user}` |
| `GET` `POST` `PUT` `DELETE` | `/api/expenses[/{id}]`, `/api/expenses/summary` | Your expenses and monthly summary |
| `GET` `POST` | `/api/groups`, `/api/groups/demo`, `/api/groups/join` | List, create, demo trip, join by code |
| `GET` | `/api/groups/{id}` | Members, balances, settle-up plan, expenses, activity |
| `POST` `PUT` `DELETE` | `/api/groups/{id}/members`, `/expenses[/{eid}]`, `/settlements` | Every write returns the updated group |
| `GET` `PUT` `DELETE` | `/api/budgets?month=`, `/api/budgets/{category}` | Budgets with projection |
| `GET` `POST` `PUT` `DELETE` | `/api/recurring[/{id}]` | Recurring rules |
| `POST` | `/api/imports/preview`, `/api/imports/commit` | Statement import |
| `GET` | `/api/insights?month=` | Insights |
| `GET` | `/swagger-ui.html` | Interactive docs |

All endpoints except auth need `Authorization: Bearer <token>`.

## Run locally

**Requirements:** Java 21, Maven, Node 18+, Docker (for Postgres)

```bash
docker run -d --name et-db -p 5432:5432 -e POSTGRES_USER=expense -e POSTGRES_PASSWORD=expense -e POSTGRES_DB=expensetracker postgres:16-alpine

cd expense-tracker-backend
export DATABASE_URL=jdbc:postgresql://localhost:5432/expensetracker DB_USERNAME=expense DB_PASSWORD=expense
export JWT_SECRET=$(openssl rand -base64 48)
./mvnw spring-boot:run            # http://localhost:8080, tests: ./mvnw test

cd ../expense-tracker
npm install
PUBLIC_API_BASE_URL=http://localhost:8080 npm run dev    # http://localhost:4321
```

## Deploy (free)

| Piece | Where |
|---|---|
| Frontend | GitHub Pages, via `.github/workflows/pages.yml` |
| API | Render (Docker) |
| Database | Postgres on Neon; the schema is created and migrated on start |

## Author

**Razi Ahmed** · [GitHub](https://github.com/razi-king) · [LinkedIn](https://www.linkedin.com/in/razi-ahmed-8s/)
