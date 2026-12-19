PRAGMA foreign_keys = ON;

-- ============================================================
-- MINIMAL DEMO SEEDER
-- Contains ONLY:
--   - 1 Coordinator, 1 Volunteer (+ availability slot), 1 Donor
--   - 2 Supply Items with 5 units each
-- ============================================================

-- 1. ACCOUNTS (1 Coordinator, 1 Donor, 1 Volunteer)
INSERT OR IGNORE INTO accounts
(full_name, email, password, role, phone)
VALUES
('System Coordinator', 'coordinator@carelink.com', 'coord123', 'COORDINATOR', '01011111111'),
('Demo Donor', 'donor@carelink.com', 'donor123', 'DONOR', '01022222222'),
('Demo Volunteer', 'volunteer@carelink.com', 'volunteer123', 'VOLUNTEER', '01044444444');

-- 2. VOLUNTEER PROFILE + 1 AVAILABLE SLOT
INSERT INTO volunteers (account_id, notes)
SELECT account_id, 'Demo volunteer profile'
FROM accounts
WHERE email = 'volunteer@carelink.com'
  AND role = 'VOLUNTEER'
  AND NOT EXISTS (
      SELECT 1 FROM volunteers WHERE account_id = accounts.account_id
  );

INSERT INTO availability_slots (volunteer_id, start_time, end_time, availability_status)
SELECT
    v.volunteer_id,
    strftime('%Y-%m-%d %H:%M', 'now', '+1 day'),
    strftime('%Y-%m-%d %H:%M', 'now', '+1 day', '+4 hours'),
    'AVAILABLE'
FROM volunteers v
JOIN accounts a ON a.account_id = v.account_id
WHERE a.email = 'volunteer@carelink.com'
  AND NOT EXISTS (
      SELECT 1 FROM availability_slots s WHERE s.volunteer_id = v.volunteer_id
  );

-- 3. TWO SUPPLY ITEMS
INSERT OR IGNORE INTO supply_items (item_name, category, unit, description, requires_expiry) VALUES
('Rice', 'FOOD', 'KG', 'Dry white rice bags', 1),
('Blankets', 'SHELTER', 'PIECE', 'Warm thermal blankets', 0);

-- 4. ONE RECEIVED DONATION + TWO STOCK LOTS (5 UNITS EACH)
INSERT INTO donation_deliveries
(donor_account_id, partner_id, received_by, notes, donation_status)
SELECT
    (SELECT account_id FROM accounts WHERE email = 'donor@carelink.com'),
    NULL,
    (SELECT account_id FROM accounts WHERE email = 'coordinator@carelink.com'),
    'Initial minimal seed donation (5 Rice, 5 Blankets)',
    'RECEIVED'
WHERE EXISTS (SELECT 1 FROM accounts WHERE email = 'donor@carelink.com')
  AND NOT EXISTS (
      SELECT 1 FROM donation_deliveries
      WHERE notes = 'Initial minimal seed donation (5 Rice, 5 Blankets)'
  );

INSERT INTO stock_lots (item_id, donation_id, quantity_received, quantity_on_hand, expiry_date, lot_status)
SELECT i.item_id, d.donation_id, 5, 5, date('now', '+90 days'), 'AVAILABLE'
FROM supply_items i
JOIN donation_deliveries d ON d.notes = 'Initial minimal seed donation (5 Rice, 5 Blankets)'
WHERE i.item_name = 'Rice'
  AND NOT EXISTS (
      SELECT 1 FROM stock_lots l WHERE l.item_id = i.item_id AND l.donation_id = d.donation_id
  );

INSERT INTO stock_lots (item_id, donation_id, quantity_received, quantity_on_hand, expiry_date, lot_status)
SELECT i.item_id, d.donation_id, 5, 5, NULL, 'AVAILABLE'
FROM supply_items i
JOIN donation_deliveries d ON d.notes = 'Initial minimal seed donation (5 Rice, 5 Blankets)'
WHERE i.item_name = 'Blankets'
  AND NOT EXISTS (
      SELECT 1 FROM stock_lots l WHERE l.item_id = i.item_id AND l.donation_id = d.donation_id
  );
