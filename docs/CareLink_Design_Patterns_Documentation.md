# CareLink — Design Patterns Documentation

**Project:** Community Relief Inventory & Volunteer Coordination System (Design Patterns 2026 — Project 5)  
**Stack:** Java 21, JavaFX 21, SQLite (JDBC), Maven, JUnit 5 · **UML Diagram:** [`CareLink_UML_Class_Diagram.drawio`](CareLink_UML_Class_Diagram.drawio)  
**Note:** Prototype uses fictional demo data only and is not a live emergency-response service.

## 1. Setup & Demo Accounts

```bash
rm -f carelink.db   # Optional: start from a clean database
./mvnw javafx:run   # Launch desktop application
./mvnw test         # Run 38 JUnit 5 verification tests
```

| Role | Email | Password |
|---|---|---|
| Coordinator | `coordinator@carelink.com` | `coord123` |
| Warehouse Staff | `warehouse@carelink.com` | `warehouse123` |
| Donor | `donor@carelink.com` | `donor123` |
| Volunteer | `volunteer@carelink.com` | `volunteer123` |

## 2. GoF Design Pattern Matrix (7 Core + 2 Bonus)

| Pattern | Design Problem | Participating Classes | Usage Scenario | Benefit / Trade-off |
|---|---|---|---|---|
| **Adapter**<br>Structural · Tabs 1, 2 | Partner feeds arrive in incompatible formats (Food Bank key=value vs. Community Center 12-field pipe lines with inverted priority). | `PartnerIntakeSource (Target)`<br>`FoodBankFeedAdapter, CommunityCenterFeedAdapter`<br>`FoodBankFeed, CommunityCenterFeed (Adaptees)`<br>`PartnerImportService (Client)` | PartnerImportService reads both feeds through PartnerIntakeSource and saves normalized PENDING requests. | **+ Benefit:** Isolates format parsing and priority normalization; new feeds require no service changes.<br>**− Trade-off:** Adds an adapter class and DTO per external feed layout. |
| **Composite**<br>Structural · Tabs 1, 2 | Aid kits contain both individual supply items and reusable nested sub-kits that must expand recursively into SKU totals. | `KitComponent (Component)`<br>`SupplyItem (Leaf)`<br>`AidKit (Composite)`<br>`KitComponentEntry, AidKitService` | AidKit.expand() computes flattened item quantities for tree previews, buildable counts, and request expansion. | **+ Benefit:** Uniform recursive API; editing a shared sub-kit updates all parent kit previews automatically.<br>**− Trade-off:** Requires BFS cycle checks (wouldCreateCycle) and tree assembly from DB rows. |
| **Builder**<br>Creational · Tabs 1, 2 | Constructing an immutable FEFO allocation plan requires splitting multiple requests across stock lots without exceeding demand or stock. | `AllocationPlanner (Director)`<br>`AllocationPlanBuilder (Builder)`<br>`AllocationPlan, Line, UnmetNeed (Product)` | AllocationPlanner feeds request lines and earliest-expiry lots into AllocationPlanBuilder to produce an immutable AllocationPlan. | **+ Benefit:** Enforces demand/lot invariants during construction; preview and apply() use the exact same immutable plan.<br>**− Trade-off:** Adds a dedicated Director/Builder pair instantiated per preview. |
| **Strategy**<br>Behavioral · Tabs 1, 3 | Coordinators must compare interchangeable allocation rules (FIFO, Urgency-First, Fair-Share) on the same stock before reserving. | `AllocationService (Context)`<br>`AllocationPolicy (Strategy)`<br>`FifoAllocation, UrgencyFirstAllocation, FairShareAllocation` | AllocationService.preview() delegates quantity selection to the active policy without mutating stock until apply(). | **+ Benefit:** Swappable, stateless, independently tested policies with no branching in AllocationService.<br>**− Trade-off:** UI must instantiate concrete policies; all strategies share one fixed input signature. |
| **State**<br>Behavioral · Tabs 1, 3 | Deliveries must enforce strict lifecycle transitions (SCHEDULED, PICKED_UP, FAILED, HANDED_OFF) and block invalid actions. | `Delivery (Context)`<br>`DeliveryState (State)`<br>`ScheduledState, PickedUpState, FailedState, HandedOffState`<br>`DeliveryAction, DeliveryService` | Delivery restores its singleton state from SQLite current_state, delegates transitions, and drives button enablement via allowedActions(). | **+ Benefit:** Eliminates scattered state conditionals; singleton states keep UI and domain rules synchronized.<br>**− Trade-off:** Splits transition logic across four small state classes instead of one switch block. |
| **Command**<br>Behavioral · Tabs 1, 4 | Dispatch staff operations (schedule, handoff, cancel, retry) must be decoupled from UI handlers and recorded in an audit log. | `DispatchCommandExecutor (Invoker)`<br>`DispatchCommand (Command)`<br>`SchedulePickup, ConfirmHandoff, CancelDispatch, RetryDispatch`<br>`DispatchService (Receiver)` | DeliveriesPage wraps actions in concrete commands executed via DispatchCommandExecutor and logged to dispatch_history. | **+ Benefit:** Uniform command contract decouples UI actions from execution and standardizes audit history.<br>**− Trade-off:** Adds four thin command classes; DB audit writes remain in the receiver for transaction atomicity. |
| **Observer**<br>Behavioral · Tabs 1, 4 | Committed request, shortage, and handoff changes must notify partner inboxes, live status views, and shortage panels independently. | `ReliefEventPublisher (Subject)`<br>`ReliefEventListener (Observer)`<br>`PartnerInbox, RequestStatusView, ShortageAlertPanel`<br>`ReliefEvent (Payload)` | AppContext subscribes all three observers at startup; services call publish() only after connection.commit(). | **+ Benefit:** Loose coupling between domain transactions and notification channels; post-commit publishing prevents phantom alerts.<br>**− Trade-off:** Synchronous listener iteration can slow callers if an observer performs heavy work. |
| **Chain of Responsibility** *(Bonus)*<br>Behavioral · Tabs 1, 3 | Request verification shares baseline checks while enforcing different partner rules for refrigerated food vs. shelter requests. | `VerificationHandler (Abstract Handler)`<br>`RequiredFieldsCheck, PartnerEligibilityCheck`<br>`ColdStorageCheck, ShelterProgramCheck`<br>`AssistanceRequestService (Client)` | forRequest() links common checks with type-specific checks, short-circuiting on failure and logging each step. | **+ Benefit:** Single-responsibility rule handlers; dynamically composes per-type pipelines with step-level audit records.<br>**− Trade-off:** Short-circuiting reports one failure per review pass and adds four small handler classes. |
| **Singleton** *(Bonus)*<br>Creational · Tabs 1, 2 | All DAOs and transactional services must obtain SQLite connections from one central gateway that resolves the DB URL and enforces foreign keys. | `DatabaseConnection (Singleton)`<br>`INSTANCE, getInstance(), getConnection()`<br>`DatabaseInitializer, DAOs & Services (Clients)` | Callers obtain connections via getInstance() and getConnection() so PRAGMA foreign_keys = ON and the active DB URL apply uniformly. | **+ Benefit:** Centralizes JDBC URL resolution and PRAGMA foreign_keys = ON across all 17 DAOs and services.<br>**− Trade-off:** Introduces global state that complicates DAO mocking (mitigated via -Dcarelink.db.url in tests). |

**Bonus Patterns Justification:** **Chain of Responsibility** (8th pattern) separates shared verification (`RequiredFieldsCheck`, `PartnerEligibilityCheck`) from conditional partner checks (`ColdStorageCheck` for refrigerated food, `ShelterProgramCheck` for shelter), logging every step to `request_verifications` (UML Tabs 1 & 3; Scenario 3.8). **Singleton** (9th pattern) provides one thread-safe SQLite connection gateway (`DatabaseConnection.INSTANCE`) enforcing `PRAGMA foreign_keys = ON` and `-Dcarelink.db.url` overrides uniformly across all DAOs and services (UML Tabs 1 & 2; Scenario 3.9).

## 3. Runnable Scenarios (Fresh Database)

### 3.1 Adapter — *Structural, UML Tabs 1, 2*
1. Log in as Coordinator and open Partner Data Import.
2. Choose Food Bank → Sample 1 - refrigerated food → Load sample → Import Partner Data (click twice to see duplicate skipping).
3. Switch to Community Center → Sample 1 - shelter blankets → Load sample → Import Partner Data.
4. Open Requests → Pending & Review.
- **Verify:** Both Salma Ibrahim (FOOD, urgency 4, refrigerated) and Omar Nabil (SHELTER, priority 2 inverted to urgency 4) appear as PENDING rows in the same queue.

### 3.2 Composite — *Structural, UML Tabs 1, 2*
1. Open Inventory → Aid Kits (Composite) and note Hygiene Sub-Kit (4 units) inside Family Relief Kit (11 units) and Shelter Kit (6 units).
2. Select Hygiene Sub-Kit → select Soap (qty 2) → set New quantity = 3 → Update quantity.
3. Re-select Family Relief Kit and Shelter Kit, then try adding Family Relief Kit inside Hygiene Sub-Kit.
- **Verify:** Family Relief Kit updates to 12 units and Shelter Kit to 7 units (existing stock reservations keep their prior quantities); cyclic nesting is rejected.

### 3.3 Builder — *Creational, UML Tabs 1, 2*
1. On Requests, submit and approve two Milk requests: Clinic North (20) and Clinic South (25). Seeded Milk has two lots: 10 (exp +7d) and 25 (exp +30d).
2. Open Requests → Approved & Allocation → select FIFO → Preview selected policy.
- **Verify:** Planned lot allocations (FEFO) splits Clinic North across both lots (10 + 10) and assigns Clinic South 15; Unmet demand lists 10 units for Clinic South.

### 3.4 Strategy — *Behavioral, UML Tabs 1, 3*
1. In Inventory → Catalog & Donations, add item 'Baby Formula' and record one received lot of 12 units.
2. On Requests, submit and approve two requests for 10 units each: Family A (Urgency 2, older) and Family B (Urgency 5, newer).
3. In Approved & Allocation, run Preview selected policy with FIFO, then URGENCY_FIRST, then FAIR_SHARE, then click Apply plan.
- **Verify:** Previews show FIFO (10, 2), URGENCY_FIRST (2, 10), and FAIR_SHARE (6, 6) ordered by age; Apply plan commits reservations atomically (rolling back if stock changed).

### 3.5 State — *Behavioral, UML Tabs 1, 3*
1. Open Deliveries → Schedule pickup & assign volunteer for a RESERVED allocation → click Confirm pickup.
2. Click Record failure (enter any reason) → click Retry dispatch → click Confirm pickup again.
3. Click Confirm handoff and inspect the toolbar buttons.
- **Verify:** Transitions follow SCHEDULED → PICKED_UP → FAILED → SCHEDULED → PICKED_UP → HANDED_OFF; stock is consumed only once; HANDED_OFF disables all actions.

### 3.6 Command — *Behavioral, UML Tabs 1, 4*
1. On Deliveries, click Schedule pickup & assign volunteer for an unscheduled RESERVED allocation using Demo Volunteer.
2. Select that SCHEDULED delivery → click Cancel dispatch → enter 'Partner closed early'.
3. Inspect the Dispatch History tab, Reports → Delivery Outcomes, and Volunteers.
- **Verify:** Dispatch History records both SCHEDULE_PICKUP and CANCEL_DISPATCH; reserved stock is freed and the volunteer slot returns from BOOKED to AVAILABLE.

### 3.7 Observer — *Behavioral, UML Tabs 1, 4*
1. Submit and approve a Demo Food Bank request for Blankets × 40 (seeded stock is 30 → shortage of 10), then preview and Apply plan.
2. Open Deliveries → Shortage Alerts (Observer) to see the coordinator shortage alert.
3. Schedule pickup, Confirm pickup, and Confirm handoff for that allocation, then check Partner Inbox (Observer) and Request Status View (Observer).
- **Verify:** Shortage Alerts shows the 10-unit shortage; Partner Inbox logs REQUEST_UPDATE and HANDOFF_UPDATE for Demo Food Bank; Request Status View updates to HANDOFF_CONFIRMED.

### 3.8 Chain of Responsibility (Bonus) — *Behavioral, UML Tabs 1, 3*
1. Using the two requests imported in Scenario 1 (partners start with both eligibility flags unchecked), open Requests → Pending & Review.
2. Click Verify and approve on the refrigerated food request (Demo Food Bank), then on the shelter request (Demo Community Center).
3. Open Partners: enable Cold Storage on Demo Food Bank and Shelter Program approval on Demo Community Center (Save changes for each).
4. Return to Requests → Pending & Review and click Verify and approve on both requests again.
- **Verify:** Food fails at ColdStorageCheck and shelter fails at ShelterProgramCheck with distinct messages; after updating partner eligibility, both pass and become APPROVED.

### 3.9 Singleton (Bonus) — *Creational, UML Tabs 1, 2*
1. Delete carelink.db and run ./mvnw javafx:run; DatabaseInitializer and all DAOs open connections through DatabaseConnection.getInstance().
2. Run ./mvnw test where TestDatabase overrides -Dcarelink.db.url to route the same singleton gateway to isolated temp SQLite files.
- **Verify:** A single DatabaseConnection.INSTANCE serves every DAO/service, PRAGMA foreign_keys = ON is enforced on every connection, and all 38 tests pass.

## 4. Automated Test Verification

`./mvnw test` executes **38 passing JUnit 5 tests** (0 failures) against isolated temporary SQLite databases:

| Test Class | Tests | Scope |
|---|---|---|
| `AllocationServiceTest` | 4 | Builder, Strategy |
| `FairShareAllocationTest` | 5 | Strategy (Fair-Share) |
| `CompositeAidKitTest` | 6 | Composite (Aid Kits) |
| `DeliveryStateTest` | 7 | State (Transitions) |
| `DeliveryServiceTest` | 4 | State & Stock Transactions |
| `DispatchAndObserverTest` | 4 | Command, Observer |
| `InventoryServiceTest` | 7 | Donations & Stock Lots |
| `ReportServiceTest` | 1 | SQLite Reports |
