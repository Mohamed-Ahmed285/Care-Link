# Teammate 1 changes - what other teammates need to know

## Shared schema changes (`schema.sql`) - delete your local carelink.db after merging
- `partners`: new columns `has_cold_storage`, `shelter_program_approved` (eligibility data for T3's `ColdStorageCheck` / `ShelterProgramCheck`).
- `assistance_requests`: `request_type` now also allows `FOOD` and `HYGIENE`; new column `requires_refrigeration`.
- `availability_slots`: status now also allows `BOOKED`.
- New table `account_permissions` (INTAKE / REVIEW / DISPATCH per account).
- New table `mock_partner_feeds` (fictional sample feed records, filled by `seed.sql`).

## Contracts
- **T1 -> T3 (intake):** `service/RequestIntakeGateway.submit(PartnerIntakeRecord, partnerId)` saves a `PENDING` request.
  Default implementation: `JdbcRequestIntakeGateway` (request + item line in one transaction; item line only if the
  item name matches `supply_items`, otherwise the item is kept in `details`). T3 may replace it with their own service.
  Request types: `FOOD`, `HYGIENE`, `SHELTER`. Urgency: 1-5, 5 = most urgent (please confirm with T4's urgency-first policy).
- **T1 -> T5 (dispatch):** `service/AvailabilityService` -> `findAvailableVolunteers`, `findCoveringSlot`, `bookSlot`, `releaseSlot`
  (require the DISPATCH permission; coordinators have it automatically).
- **Permissions:** `service/PermissionService.hasPermission(account, Permission.X)` / `requirePermission(...)`.
  Coordinators hold every permission; coordinators assign INTAKE / REVIEW / DISPATCH on the Accounts page.

## Other changes
- seed.sql is now loaded on startup (`DatabaseInitializer`); the DB URL can be set with `-Dcarelink.db.url=...` (used by tests).
- Passwords are stored as plain text (password hashing was removed). New volunteer sign-ups automatically get a volunteer profile.
- New screens: Accounts & roles, Partners, Volunteers (+ availability), My Availability, Partner Data Import (results table).
  Pages now open inside the dashboard instead of in a second window.
- Removed the fake dashboard Strategy / Factory classes (replaced by plain `dashboard/RoleDashboards` configuration) and the template `HelloController`.
- Tests: `src/test` (adapters, import service, accounts, permissions, partners, availability).

## Dependency injection (no more hidden `new` calls)
- New composition root `AppContext` builds every DAO and service once and wires them together. It is the only place that calls `new XService(...)`.
- Services no longer have no-arg constructors that secretly create their DAOs; they must be given their collaborators.
- FXML controllers are created through `ui/ViewLoader` (an `FXMLLoader` with a controller factory), so `LoginController`, `SignupController`, `PartnerImportController` and `DashboardController` receive their services through constructors.
- `ui/PageFactory` builds the programmatic pages (Accounts, Partners, Volunteers, My Availability) and passes them their services; the pages take their services in the constructor.
- Tests get their services from `new AppContext()`.
- Still not injected: the DAOs call `DatabaseConnection.getInstance()` directly (next step: inject a connection provider).
