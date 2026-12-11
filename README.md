# CareLink - Community Relief Inventory & Volunteer Coordination System

Java 21 + JavaFX desktop prototype, SQLite (JDBC), JUnit 5. All data is fictional.

## Run
```
mvn javafx:run      # starts the app (creates carelink.db from schema.sql + seed.sql on first start)
mvn test            # runs the JUnit tests (each test uses its own temporary database)
```
To start again from a **fresh database**, close the app and delete `carelink.db`.
After pulling schema changes, delete your local `carelink.db` too (the schema uses `CREATE TABLE IF NOT EXISTS`).

## Demo logins (from seed.sql)
| Role | Email | Password |
|---|---|---|
| Coordinator | coordinator@carelink.com | coord123 |
| Donor | donor@carelink.com | donor123 |
| Warehouse staff | warehouse@carelink.com | warehouse123 |
| Volunteer | volunteer@carelink.com | volunteer123 |

Passwords are stored as plain text (demo project only - do not reuse real passwords).

## Teammate 1 - Accounts, partners, intake (Adapter)
Demo: log in as coordinator -> **Partner Data Import** -> choose *Food Bank* or *Community Center* ->
pick a seeded sample -> **Load sample** -> **Import**. Both feeds end up as `PENDING` rows in
`assistance_requests` (the review queue). Then open **Partners**, tick cold storage / shelter approval,
save - this is how the fictional eligibility issues are corrected for the verification chain.

| GoF role | Class |
|---|---|
| Target | `adapter/PartnerIntakeSource` |
| Adaptees | `adapter/FoodBankFeed` (key=value blocks), `adapter/CommunityCenterFeed` (12 pipe-separated fields) |
| Adapters | `adapter/FoodBankFeedAdapter`, `adapter/CommunityCenterFeedAdapter` |
| Client | `service/PartnerImportService` |

Normalised record (`model/PartnerIntakeRecord`): request type `FOOD | HYGIENE | SHELTER`,
urgency 1-5 (**5 = most urgent**; the Community Center sends priority 1 = most urgent, so it is inverted),
digits-only phone, upper-case unit, `refrigerated` flag.

See `CHANGES.md` for the contracts other teammates depend on.
