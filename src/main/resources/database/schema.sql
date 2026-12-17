PRAGMA foreign_keys = ON;

-- ============================================================
-- 1. ACCOUNTS, PARTNERS AND VOLUNTEERS
-- ============================================================
CREATE TABLE IF NOT EXISTS accounts (
    account_id INTEGER PRIMARY KEY AUTOINCREMENT,
     full_name TEXT NOT NULL,
     email TEXT NOT NULL COLLATE NOCASE UNIQUE,
     password TEXT NOT NULL,
     role TEXT NOT NULL CHECK (
     role IN ('COORDINATOR', 'DONOR', 'WAREHOUSE_STAFF', 'VOLUNTEER')
    ),
    phone TEXT,
    is_active INTEGER NOT NULL DEFAULT 1,
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
    );

CREATE TABLE IF NOT EXISTS partners (
    partner_id       INTEGER PRIMARY KEY AUTOINCREMENT,
    partner_name     TEXT NOT NULL,
    partner_type     TEXT NOT NULL DEFAULT 'OTHER',
    address          TEXT,
    contact_name     TEXT,
    contact_email    TEXT,
    contact_phone    TEXT,
    is_active        INTEGER NOT NULL DEFAULT 1
    CHECK (is_active IN (0, 1)),
    -- Eligibility data used by the verification chain (ColdStorageCheck,
    -- ShelterProgramCheck) when partner requests are reviewed.
    has_cold_storage        INTEGER NOT NULL DEFAULT 0
    CHECK (has_cold_storage IN (0, 1)),
    shelter_program_approved INTEGER NOT NULL DEFAULT 0
    CHECK (shelter_program_approved IN (0, 1)),
    created_at       TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
    );

CREATE TABLE IF NOT EXISTS volunteers (
      volunteer_id     INTEGER PRIMARY KEY AUTOINCREMENT,
      account_id       INTEGER NOT NULL UNIQUE,
       notes            TEXT,

  FOREIGN KEY (account_id) REFERENCES accounts(account_id)
    ON UPDATE CASCADE ON DELETE RESTRICT
    );

-- Fine-grained staff permissions: intake, review and dispatch.
-- Coordinators implicitly hold every permission.
CREATE TABLE IF NOT EXISTS account_permissions (
       account_id  INTEGER NOT NULL,
       permission  TEXT NOT NULL
    CHECK (permission IN ('INTAKE', 'REVIEW', 'DISPATCH')),
    PRIMARY KEY (account_id, permission),
    FOREIGN KEY (account_id) REFERENCES accounts(account_id)
    ON UPDATE CASCADE ON DELETE CASCADE
    );

CREATE TABLE IF NOT EXISTS availability_slots (
               availability_id  INTEGER PRIMARY KEY AUTOINCREMENT,
               volunteer_id     INTEGER NOT NULL,
               start_time       TEXT NOT NULL,
               end_time         TEXT NOT NULL,
               availability_status TEXT NOT NULL DEFAULT 'AVAILABLE'
               CHECK (availability_status IN ('AVAILABLE', 'UNAVAILABLE', 'BOOKED')),

    CHECK (end_time > start_time),
    FOREIGN KEY (volunteer_id) REFERENCES volunteers(volunteer_id)
    ON UPDATE CASCADE ON DELETE CASCADE
    );

-- Adapter Pattern: stores data imported from different partner feeds.
CREATE TABLE IF NOT EXISTS partner_imports (
    import_id        INTEGER PRIMARY KEY AUTOINCREMENT,
    source_name      TEXT NOT NULL
    CHECK (source_name IN ('FOOD_BANK', 'COMMUNITY_CENTER')),
    external_id      TEXT,
    raw_payload      TEXT NOT NULL,
    import_status    TEXT NOT NULL DEFAULT 'PENDING'
    CHECK (import_status IN ('PENDING', 'IMPORTED', 'REJECTED')),
    partner_id       INTEGER,
    imported_at      TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    error_message    TEXT,

    FOREIGN KEY (partner_id) REFERENCES partners(partner_id)
    ON UPDATE CASCADE ON DELETE SET NULL
    );

CREATE UNIQUE INDEX IF NOT EXISTS
    idx_partner_imports_source_external
    ON partner_imports(source_name, external_id);

-- Fictional sample records for the two partner feeds (loaded by seed.sql).
-- Each feed uses its own record layout; the adapters normalise them.
CREATE TABLE IF NOT EXISTS mock_partner_feeds (
     feed_id      INTEGER PRIMARY KEY AUTOINCREMENT,
     source_name  TEXT NOT NULL
    CHECK (source_name IN ('FOOD_BANK', 'COMMUNITY_CENTER')),
    label        TEXT NOT NULL,
    payload      TEXT NOT NULL,
    UNIQUE (source_name, label)
    );
-- ============================================================
-- 2. DONATIONS, INVENTORY AND AID KITS
-- ============================================================

CREATE TABLE IF NOT EXISTS donation_deliveries (
        donation_id      INTEGER PRIMARY KEY AUTOINCREMENT,
        donor_account_id INTEGER,
        partner_id       INTEGER,
        received_by      INTEGER,
        received_at      TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
        notes            TEXT,
        donation_status  TEXT NOT NULL DEFAULT 'RECEIVED'
        CHECK (donation_status IN ('EXPECTED', 'RECEIVED', 'CANCELLED')),

    CHECK ( donor_account_id IS NOT NULL OR partner_id IS NOT NULL ),

    FOREIGN KEY (donor_account_id) REFERENCES accounts(account_id)
    ON UPDATE CASCADE ON DELETE RESTRICT,

    FOREIGN KEY (partner_id) REFERENCES partners(partner_id)
    ON UPDATE CASCADE ON DELETE RESTRICT,

    FOREIGN KEY (received_by) REFERENCES accounts(account_id)
    ON UPDATE CASCADE ON DELETE SET NULL
    );

CREATE TABLE IF NOT EXISTS supply_items (
             item_id          INTEGER PRIMARY KEY AUTOINCREMENT,
             item_name        TEXT NOT NULL COLLATE NOCASE UNIQUE,
             category         TEXT NOT NULL,
             unit             TEXT NOT NULL DEFAULT 'UNIT',
             description      TEXT,
             is_active        INTEGER NOT NULL DEFAULT 1
             CHECK (is_active IN (0, 1)),
             requires_expiry  INTEGER NOT NULL DEFAULT 0
             CHECK (requires_expiry IN (0, 1))
    );

-- Each lot represents a separate batch of an item.
-- Different lots can have different expiry dates.
CREATE TABLE IF NOT EXISTS stock_lots (
     lot_id            INTEGER PRIMARY KEY AUTOINCREMENT,
     item_id           INTEGER NOT NULL,
     donation_id       INTEGER,
     quantity_received INTEGER NOT NULL CHECK (quantity_received >= 0),
    quantity_on_hand  INTEGER NOT NULL CHECK (quantity_on_hand >= 0),
    expiry_date       TEXT,
    received_at       TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    lot_status        TEXT NOT NULL DEFAULT 'AVAILABLE'
    CHECK (lot_status IN (
           'AVAILABLE', 'EXPIRED', 'DAMAGED', 'DEPLETED'
                         )),

    CHECK (quantity_on_hand <= quantity_received),

    FOREIGN KEY (item_id) REFERENCES supply_items(item_id)
    ON UPDATE CASCADE ON DELETE RESTRICT,

    FOREIGN KEY (donation_id) REFERENCES donation_deliveries(donation_id)
    ON UPDATE CASCADE ON DELETE SET NULL
    );

CREATE TABLE IF NOT EXISTS aid_kits (
             kit_id           INTEGER PRIMARY KEY AUTOINCREMENT,
             kit_name         TEXT NOT NULL COLLATE NOCASE UNIQUE,
             description      TEXT,
             is_active        INTEGER NOT NULL DEFAULT 1
             CHECK (is_active IN (0, 1)),
    created_at       TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
    );

-- Composite Pattern:
-- A kit component is either a supply item OR another kit.
CREATE TABLE IF NOT EXISTS kit_components (
                component_id     INTEGER PRIMARY KEY AUTOINCREMENT,
                parent_kit_id    INTEGER NOT NULL,
                item_id          INTEGER,
                sub_kit_id       INTEGER,
                quantity         INTEGER NOT NULL CHECK (quantity > 0),

    CHECK (
(item_id IS NOT NULL AND sub_kit_id IS NULL)
    OR
(item_id IS NULL AND sub_kit_id IS NOT NULL)
    ),

    CHECK (
              sub_kit_id IS NULL OR sub_kit_id <> parent_kit_id
          ),

    FOREIGN KEY (parent_kit_id) REFERENCES aid_kits(kit_id)
    ON UPDATE CASCADE ON DELETE CASCADE,

    FOREIGN KEY (item_id) REFERENCES supply_items(item_id)
    ON UPDATE CASCADE ON DELETE RESTRICT,

    FOREIGN KEY (sub_kit_id) REFERENCES aid_kits(kit_id)
    ON UPDATE CASCADE ON DELETE RESTRICT
    );

-- ============================================================
-- 3. ASSISTANCE REQUESTS AND VERIFICATION
-- ============================================================

CREATE TABLE IF NOT EXISTS assistance_requests (
                  request_id       INTEGER PRIMARY KEY AUTOINCREMENT,
                  requester_name   TEXT NOT NULL,
                  requester_phone  TEXT,
                  partner_id       INTEGER,

                  request_type     TEXT NOT NULL CHECK (request_type IN (
                  'FOOD',
                  'HYGIENE',
                  'INDIVIDUAL',
                  'FAMILY',
                  'SHELTER',
                  'COMMUNITY',
                  'OTHER'
)),

    urgency          INTEGER NOT NULL DEFAULT 3
    CHECK (urgency BETWEEN 1 AND 5),

    request_status   TEXT NOT NULL DEFAULT 'PENDING'
    CHECK (request_status IN (
           'PENDING',
           'UNDER_REVIEW',
           'APPROVED',
           'REJECTED',
           'PARTIALLY_FULFILLED',
           'FULFILLED',
           'CANCELLED'
                             )),

    address          TEXT,
    details          TEXT,
    requires_refrigeration INTEGER NOT NULL DEFAULT 0
    CHECK (requires_refrigeration IN (0, 1)),
    rejection_reason TEXT,
    created_at       TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_by      INTEGER,
    reviewed_at      TEXT,

    FOREIGN KEY (partner_id) REFERENCES partners(partner_id)
    ON UPDATE CASCADE ON DELETE SET NULL,

    FOREIGN KEY (reviewed_by) REFERENCES accounts(account_id)
    ON UPDATE CASCADE ON DELETE SET NULL
    );

CREATE TABLE IF NOT EXISTS request_items (
             request_item_id    INTEGER PRIMARY KEY AUTOINCREMENT,
             request_id         INTEGER NOT NULL,
             item_id            INTEGER NOT NULL,
             requested_quantity INTEGER NOT NULL
            CHECK (requested_quantity > 0),
    notes              TEXT,

    FOREIGN KEY (request_id) REFERENCES assistance_requests(request_id)
    ON UPDATE CASCADE ON DELETE CASCADE,

    FOREIGN KEY (item_id) REFERENCES supply_items(item_id)
    ON UPDATE CASCADE ON DELETE RESTRICT,

    UNIQUE (request_id, item_id)
    );

CREATE TABLE IF NOT EXISTS request_kits (
    request_kit_id  INTEGER PRIMARY KEY AUTOINCREMENT,
    request_id      INTEGER NOT NULL,
    kit_id          INTEGER NOT NULL,
    kit_quantity    INTEGER NOT NULL CHECK (kit_quantity > 0),
    created_at      TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (request_id) REFERENCES assistance_requests(request_id)
    ON UPDATE CASCADE ON DELETE CASCADE,

    FOREIGN KEY (kit_id) REFERENCES aid_kits(kit_id)
    ON UPDATE CASCADE ON DELETE RESTRICT,

    UNIQUE (request_id, kit_id)
    );

-- Chain of Responsibility:
-- Records the result of each verification handler.
CREATE TABLE IF NOT EXISTS request_verifications (
              verification_id INTEGER PRIMARY KEY AUTOINCREMENT,
              request_id      INTEGER NOT NULL,
              check_name      TEXT NOT NULL,
              result          TEXT NOT NULL
              CHECK (result IN ('PASSED', 'FAILED')),
    reason          TEXT,
    checked_by      INTEGER,
    checked_at      TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (request_id) REFERENCES assistance_requests(request_id)
    ON UPDATE CASCADE ON DELETE CASCADE,

    FOREIGN KEY (checked_by) REFERENCES accounts(account_id)
    ON UPDATE CASCADE ON DELETE SET NULL
    );

-- ============================================================
-- 4. ALLOCATION PLANS AND RESERVATIONS
-- ============================================================

-- Builder Pattern:
-- Stores the allocation plan created for a request.
CREATE TABLE IF NOT EXISTS allocation_plans (
            plan_id          INTEGER PRIMARY KEY AUTOINCREMENT,
            request_id       INTEGER NOT NULL,

            policy_name      TEXT NOT NULL CHECK (policy_name IN (
            'FIFO',
            'URGENCY_FIRST',
            'FAIR_SHARE'
)),

    plan_status      TEXT NOT NULL DEFAULT 'PREVIEW'
    CHECK (plan_status IN (
           'PREVIEW', 'APPLIED', 'REJECTED', 'CANCELLED'
                          )),

    created_by       INTEGER,
    created_at       TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    notes            TEXT,

    FOREIGN KEY (request_id) REFERENCES assistance_requests(request_id)
    ON UPDATE CASCADE ON DELETE RESTRICT,

    FOREIGN KEY (created_by) REFERENCES accounts(account_id)
    ON UPDATE CASCADE ON DELETE SET NULL
    );

CREATE TABLE IF NOT EXISTS allocation_plan_lines (
            plan_line_id       INTEGER PRIMARY KEY AUTOINCREMENT,
            plan_id            INTEGER NOT NULL,
            request_item_id    INTEGER NOT NULL,
            lot_id             INTEGER NOT NULL,
            allocated_quantity INTEGER NOT NULL
            CHECK (allocated_quantity > 0),

    FOREIGN KEY (plan_id) REFERENCES allocation_plans(plan_id)
    ON UPDATE CASCADE ON DELETE CASCADE,

    FOREIGN KEY (request_item_id) REFERENCES request_items(request_item_id)
    ON UPDATE CASCADE ON DELETE RESTRICT,

    FOREIGN KEY (lot_id) REFERENCES stock_lots(lot_id)
    ON UPDATE CASCADE ON DELETE RESTRICT
    );

-- Strategy Pattern:
-- Stores the selected allocation policy and its result.
CREATE TABLE IF NOT EXISTS allocations (
             allocation_id     INTEGER PRIMARY KEY AUTOINCREMENT,
             request_id        INTEGER NOT NULL,
             plan_id           INTEGER,

             policy_name       TEXT NOT NULL CHECK (policy_name IN (
             'FIFO',
             'URGENCY_FIRST',
             'FAIR_SHARE'
)),

    allocation_status TEXT NOT NULL DEFAULT 'RESERVED'
    CHECK (allocation_status IN (
           'RESERVED', 'RELEASED', 'COMPLETED', 'CANCELLED'
                                )),

    created_at        TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (request_id) REFERENCES assistance_requests(request_id)
    ON UPDATE CASCADE ON DELETE RESTRICT,

    FOREIGN KEY (plan_id) REFERENCES allocation_plans(plan_id)
    ON UPDATE CASCADE ON DELETE SET NULL
    );

CREATE TABLE IF NOT EXISTS stock_reservations (
          reservation_id     INTEGER PRIMARY KEY AUTOINCREMENT,
          allocation_id      INTEGER NOT NULL,
          lot_id             INTEGER NOT NULL,
          quantity           INTEGER NOT NULL CHECK (quantity > 0),

    reservation_status TEXT NOT NULL DEFAULT 'ACTIVE'
    CHECK (reservation_status IN (
           'ACTIVE', 'RELEASED', 'CONSUMED'
                                 )),

    reserved_at        TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    released_at        TEXT,

    FOREIGN KEY (allocation_id) REFERENCES allocations(allocation_id)
    ON UPDATE CASCADE ON DELETE RESTRICT,

    FOREIGN KEY (lot_id) REFERENCES stock_lots(lot_id)
    ON UPDATE CASCADE ON DELETE RESTRICT
    );

-- ============================================================
-- 5. DELIVERY, VOLUNTEER DISPATCH AND COMMAND HISTORY
-- ============================================================

-- State Pattern:
-- Tracks the current delivery state.
CREATE TABLE IF NOT EXISTS deliveries (
        delivery_id      INTEGER PRIMARY KEY AUTOINCREMENT,
        allocation_id    INTEGER NOT NULL UNIQUE,

        current_state    TEXT NOT NULL DEFAULT 'SCHEDULED'
        CHECK (current_state IN (
        'SCHEDULED',
        'PICKED_UP',
        'FAILED',
        'HANDED_OFF'
)),

    scheduled_at     TEXT,
    picked_up_at     TEXT,
    handed_off_at    TEXT,
    last_updated_at  TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    failure_reason   TEXT,

    FOREIGN KEY (allocation_id) REFERENCES allocations(allocation_id)
    ON UPDATE CASCADE ON DELETE RESTRICT
    );

CREATE TABLE IF NOT EXISTS volunteer_assignments (
           assignment_id     INTEGER PRIMARY KEY AUTOINCREMENT,
           delivery_id       INTEGER NOT NULL,
           volunteer_id      INTEGER NOT NULL,
           assigned_at       TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
            assignment_status TEXT NOT NULL DEFAULT 'ASSIGNED'
            CHECK (assignment_status IN (
            'ASSIGNED', 'COMPLETED', 'CANCELLED'
)),

    notes             TEXT,

    FOREIGN KEY (delivery_id) REFERENCES deliveries(delivery_id)
    ON UPDATE CASCADE ON DELETE RESTRICT,

    FOREIGN KEY (volunteer_id) REFERENCES volunteers(volunteer_id)
    ON UPDATE CASCADE ON DELETE RESTRICT
    );

-- Command Pattern:
-- Stores executed dispatch commands for auditing.
CREATE TABLE IF NOT EXISTS dispatch_history (
               dispatch_action_id INTEGER PRIMARY KEY AUTOINCREMENT,
                delivery_id       INTEGER NOT NULL,
               command_name      TEXT NOT NULL CHECK (command_name IN (
               'SCHEDULE_PICKUP',
               'CONFIRM_HANDOFF',
               'CANCEL_DISPATCH',
               'RETRY_DISPATCH'
)),

    executed_by       INTEGER,

    result           TEXT NOT NULL DEFAULT 'SUCCESS'
    CHECK (result IN ('SUCCESS', 'FAILED')),

    details           TEXT,
    executed_at       TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (delivery_id) REFERENCES deliveries(delivery_id)
    ON UPDATE CASCADE ON DELETE RESTRICT,

    FOREIGN KEY (executed_by) REFERENCES accounts(account_id)
    ON UPDATE CASCADE ON DELETE SET NULL
    );


-- ============================================================
-- 6. NOTIFICATIONS, EVENTS AND SHORTAGE ALERTS
-- ============================================================

CREATE TABLE IF NOT EXISTS notifications (
           notification_id     INTEGER PRIMARY KEY AUTOINCREMENT,
           recipient_account_id INTEGER,
           partner_id          INTEGER,

           notification_type   TEXT NOT NULL CHECK (notification_type IN ('REQUEST_UPDATE', 'HANDOFF_UPDATE','SHORTAGE_ALERT','DISPATCH_UPDATE','GENERAL')),

    message             TEXT NOT NULL,
    is_read             INTEGER NOT NULL DEFAULT 0
    CHECK (is_read IN (0, 1)),
    created_at          TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (recipient_account_id) REFERENCES accounts(account_id)
    ON UPDATE CASCADE ON DELETE CASCADE,

    FOREIGN KEY (partner_id) REFERENCES partners(partner_id)
    ON UPDATE CASCADE ON DELETE CASCADE,

    CHECK (recipient_account_id IS NOT NULL OR partner_id IS NOT NULL )
    );

-- Observer Pattern:
-- Stores domain events that can be published to application observers.
CREATE TABLE IF NOT EXISTS relief_events (
        event_id         INTEGER PRIMARY KEY AUTOINCREMENT,
        event_type       TEXT NOT NULL,
        aggregate_type   TEXT NOT NULL,
        aggregate_id     INTEGER NOT NULL,
        event_payload    TEXT,
        created_at       TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
        published_at     TEXT
);

-- Tracks shortages for assistance request items.
CREATE TABLE IF NOT EXISTS shortage_alerts (
              alert_id           INTEGER PRIMARY KEY AUTOINCREMENT,
               request_item_id    INTEGER NOT NULL,

                available_quantity INTEGER NOT NULL
                CHECK (available_quantity >= 0),

    requested_quantity INTEGER NOT NULL
    CHECK (requested_quantity > 0),

    shortage_quantity  INTEGER NOT NULL
    CHECK (
              shortage_quantity > 0
              AND shortage_quantity =
              requested_quantity - available_quantity
          ),

    alert_status       TEXT NOT NULL DEFAULT 'OPEN'
    CHECK (alert_status IN ('OPEN', 'RESOLVED', 'IGNORED')),

    notification_id    INTEGER,
    created_at         TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (request_item_id) REFERENCES request_items(request_item_id)
    ON UPDATE CASCADE ON DELETE CASCADE,

    FOREIGN KEY (notification_id) REFERENCES notifications(notification_id)
    ON UPDATE CASCADE ON DELETE SET NULL
    );

-- ============================================================
-- 7. INDEXES
-- ============================================================

CREATE INDEX IF NOT EXISTS idx_availability_volunteer
    ON availability_slots(volunteer_id, start_time, end_time);

CREATE INDEX IF NOT EXISTS idx_partner_imports_status
    ON partner_imports(import_status, source_name);

CREATE INDEX IF NOT EXISTS idx_stock_lots_item_expiry
    ON stock_lots(item_id, expiry_date);

CREATE INDEX IF NOT EXISTS idx_requests_status_urgency
    ON assistance_requests(request_status, urgency, created_at);

CREATE INDEX IF NOT EXISTS idx_request_items_request
    ON request_items(request_id);

CREATE INDEX IF NOT EXISTS idx_request_kits_request
    ON request_kits(request_id);

CREATE INDEX IF NOT EXISTS idx_verifications_request
    ON request_verifications(request_id, checked_at);

CREATE INDEX IF NOT EXISTS idx_plan_lines_plan
    ON allocation_plan_lines(plan_id);

CREATE INDEX IF NOT EXISTS idx_reservations_lot_status
    ON stock_reservations(lot_id, reservation_status);

CREATE INDEX IF NOT EXISTS idx_deliveries_state
    ON deliveries(current_state);

CREATE INDEX IF NOT EXISTS idx_assignments_volunteer_status
    ON volunteer_assignments(volunteer_id, assignment_status);

CREATE INDEX IF NOT EXISTS idx_notifications_recipient_read
    ON notifications(recipient_account_id, is_read, created_at);

CREATE INDEX IF NOT EXISTS idx_relief_events_unpublished
    ON relief_events(published_at, created_at);

CREATE INDEX IF NOT EXISTS idx_shortage_alerts_status
    ON shortage_alerts(alert_status, created_at);

