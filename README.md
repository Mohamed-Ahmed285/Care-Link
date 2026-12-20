# CareLink — Community Relief Inventory & Volunteer Coordination System

Java 21 + JavaFX 21 desktop prototype backed by SQLite (JDBC) and JUnit 5.

> **Disclaimer:** All accounts, partners, donations, stock lots, feeds, and relief requests are fictional demo data created for academic demonstration (Design Patterns 2026 — Project 5). This prototype is not a live emergency-response service.

## Run & Test

```bash
# Start from a fresh database (optional)
rm -f carelink.db

# Launch the desktop application (creates carelink.db from schema.sql + seed.sql)
./mvnw javafx:run

# Run all 38 JUnit 5 tests (each test runs against an isolated temporary SQLite database)
./mvnw test
```

*(On Windows, use `mvnw.cmd` or `mvn` if Maven is installed globally. You can also switch to the minimal seed via `-Dcarelink.seed.script=/database/seed-minimal.sql`.)*

## Demo Logins (Fictional Data)

| Role | Email | Password | Primary Workspace |
|---|---|---|---|
| Coordinator | `coordinator@carelink.com` | `coord123` | Accounts, Partners, Partner Data Import, Requests, Volunteers, Inventory, Deliveries, Reports |
| Warehouse Staff | `warehouse@carelink.com` | `warehouse123` | View Stock, Manage Stock, Aid Kits, Reservations |
| Donor | `donor@carelink.com` | `donor123` | Make Donation, My Donations, Donation History |
| Volunteer | `volunteer@carelink.com` | `volunteer123` | My Availability |

*(Passwords are stored as plain text for demo convenience only.)*

## Implemented GoF Design Patterns (7 Core + 2 Bonus)

| # | Pattern | Category | Tier | Key Participating Classes |
|---|---|---|---|---|
| 1 | **Adapter** | Structural | Core | `PartnerIntakeSource`, `FoodBankFeedAdapter`, `CommunityCenterFeedAdapter`, `FoodBankFeed`, `CommunityCenterFeed`, `PartnerImportService` |
| 2 | **Composite** | Structural | Core | `KitComponent`, `SupplyItem`, `AidKit`, `KitComponentEntry`, `AidKitService` |
| 3 | **Builder** | Creational | Core | `AllocationPlanner`, `AllocationPlanBuilder`, `AllocationPlan` (`Line`, `UnmetNeed`) |
| 4 | **Strategy** | Behavioral | Core | `AllocationService`, `AllocationPolicy`, `FifoAllocation`, `UrgencyFirstAllocation`, `FairShareAllocation` |
| 5 | **State** | Behavioral | Core | `Delivery`, `DeliveryState`, `ScheduledState`, `PickedUpState`, `FailedState`, `HandedOffState`, `DeliveryService` |
| 6 | **Command** | Behavioral | Core | `DispatchCommandExecutor`, `DispatchCommand`, `SchedulePickup`, `ConfirmHandoff`, `CancelDispatch`, `RetryDispatch`, `DispatchService` |
| 7 | **Observer** | Behavioral | Core | `ReliefEventPublisher`, `ReliefEventListener`, `PartnerInbox`, `RequestStatusView`, `ShortageAlertPanel`, `ReliefEvent` |
| 8 | **Chain of Responsibility** | Behavioral | **Bonus** | `VerificationHandler`, `RequiredFieldsCheck`, `PartnerEligibilityCheck`, `ColdStorageCheck`, `ShelterProgramCheck`, `AssistanceRequestService` |
| 9 | **Singleton** | Creational | **Bonus** | `DatabaseConnection` (`INSTANCE`, `getInstance()`, `getConnection()` with `PRAGMA foreign_keys = ON`) |

## Documentation & UML Deliverables

- **UML Class Diagram (draw.io, 4 Tabs):** [`docs/CareLink_UML_Class_Diagram.drawio`](docs/CareLink_UML_Class_Diagram.drawio)
- **Pattern Matrix & Runnable Scenarios (PDF):** [`docs/CareLink_Design_Patterns_Documentation.pdf`](docs/CareLink_Design_Patterns_Documentation.pdf)
- **Pattern Matrix & Runnable Scenarios (Markdown):** [`docs/CareLink_Design_Patterns_Documentation.md`](docs/CareLink_Design_Patterns_Documentation.md)
