PRAGMA foreign_keys = ON;

-- ============================================================
-- 1. DEMO ACCOUNTS
-- Passwords are stored as plain text (see README for demo logins).
-- ============================================================

INSERT OR IGNORE INTO accounts
(full_name, email, password, role, phone)
VALUES
('System Coordinator', 'coordinator@carelink.com',
 'coord123', 'COORDINATOR', '01011111111'),

('Demo Donor', 'donor@carelink.com',
 'donor123', 'DONOR', '01022222222'),

('Warehouse Staff', 'warehouse@carelink.com',
 'warehouse123', 'WAREHOUSE_STAFF', '01033333333'),

('Demo Volunteer', 'volunteer@carelink.com',
 'volunteer123', 'VOLUNTEER', '01044444444'),

('System Coordinator', 'c',
    'c', 'COORDINATOR', '01011111112'),

('Demo Donor', 'd',
 'd', 'DONOR', '01022222223'),

('Warehouse Staff', 'w',
 'w', 'WAREHOUSE_STAFF', '01033333334'),

('Demo Volunteer', 'v',
 'v', 'VOLUNTEER', '01044444445');


-- ============================================================
-- 2. DEMO PARTNER ORGANIZATIONS
-- ============================================================

INSERT INTO partners
(partner_name, partner_type, address, contact_name,
 contact_email, contact_phone, has_cold_storage, shelter_program_approved)
SELECT
    'Demo Food Bank',
    'FOOD_BANK',
    'Nasr City, Cairo',
    'Ahmed Hassan',
    'foodbank@example.com',
    '01055555555',
    0,
    0
WHERE NOT EXISTS (
    SELECT 1 FROM partners
    WHERE partner_name = 'Demo Food Bank'
);

INSERT INTO partners
(partner_name, partner_type, address, contact_name,
 contact_email, contact_phone, has_cold_storage, shelter_program_approved)
SELECT
    'Demo Community Center',
    'COMMUNITY_CENTER',
    'Heliopolis, Cairo',
    'Mona Ali',
    'community@example.com',
    '01066666666',
    0,
    0
WHERE NOT EXISTS (
    SELECT 1 FROM partners
    WHERE partner_name = 'Demo Community Center'
);


-- ============================================================
-- 3. VOLUNTEER PROFILE
-- ============================================================

INSERT INTO volunteers (account_id, notes)
SELECT account_id, 'Demo volunteer profile'
FROM accounts
WHERE email = 'volunteer@carelink.com'
AND role = 'VOLUNTEER'
AND NOT EXISTS (
    SELECT 1
    FROM volunteers
    WHERE account_id = accounts.account_id
);


-- ============================================================
-- 4. VOLUNTEER AVAILABILITY
-- ============================================================

INSERT INTO availability_slots
(volunteer_id, start_time, end_time, availability_status)
SELECT
    v.volunteer_id,
    strftime('%Y-%m-%d %H:%M', 'now', '+1 day'),
    strftime('%Y-%m-%d %H:%M', 'now', '+1 day', '+4 hours'),
    'AVAILABLE'
FROM volunteers v
JOIN accounts a ON a.account_id = v.account_id
WHERE a.email = 'volunteer@carelink.com'
AND NOT EXISTS (
    SELECT 1
    FROM availability_slots s
    WHERE s.volunteer_id = v.volunteer_id
      AND s.start_time = strftime('%Y-%m-%d %H:%M', 'now', '+1 day')
);


INSERT INTO availability_slots
(volunteer_id, start_time, end_time, availability_status)
SELECT
    v.volunteer_id,
    strftime('%Y-%m-%d %H:%M', 'now', '+2 days'),
    strftime('%Y-%m-%d %H:%M', 'now', '+2 days', '+3 hours'),
    'AVAILABLE'
FROM volunteers v
JOIN accounts a ON a.account_id = v.account_id
WHERE a.email = 'volunteer@carelink.com'
AND NOT EXISTS (
    SELECT 1
    FROM availability_slots s
    WHERE s.volunteer_id = v.volunteer_id
      AND s.start_time = strftime('%Y-%m-%d %H:%M', 'now', '+2 days')
);


-- ============================================================
-- 5. MOCK PARTNER FEEDS (two incompatible record layouts)
--    Food Bank: key=value blocks.  Community Center: pipe-separated,
--    12 fields: caseId | partnerName | partnerType | recipient | phone |
--    caseCategory | priorityLevel | location | requestedItem |
--    requestedAmount | measure | details   (priority 1 = most urgent)
-- ============================================================

INSERT OR IGNORE INTO mock_partner_feeds (source_name, label, payload) VALUES
('FOOD_BANK', 'Sample 1 - refrigerated food',
'id=FB-1001
partnerName=Demo Food Bank
partnerType=FOOD_BANK
requesterName=Salma Ibrahim
phone=0100 555 0101
requestType=FOOD
storage=COLD
urgency=4
address=Nasr City, Cairo
details=Family of five needs chilled chicken this week
itemName=Chilled Chicken
quantity=12
unit=kg'),
('FOOD_BANK', 'Sample 2 - hygiene kits',
'id=FB-1002
partnerName=Demo Food Bank
partnerType=FOOD_BANK
requesterName=Youssef Adel
phone=0100 555 0102
requestType=HYGIENE
storage=AMBIENT
urgency=2
address=Nasr City, Cairo
details=Hygiene kits for a local school drive
itemName=Hygiene Kit
quantity=8
unit=kit'),
('COMMUNITY_CENTER', 'Sample 1 - shelter blankets',
'CC-2001 | Demo Community Center | COMMUNITY_CENTER | Omar Nabil | 01015550202 | Shelter | 2 | Heliopolis, Cairo | Blankets | 20 | pieces | Overnight shelter needs warm blankets'),
('COMMUNITY_CENTER', 'Sample 2 - chilled food',
'CC-2002 | Demo Community Center | COMMUNITY_CENTER | Mona Ali | 01015550203 | Chilled Food | 1 | Heliopolis, Cairo | Milk | 30 | liter | Urgent milk for a children''s ward');


-- ============================================================
-- 6. SUPPLY ITEMS CATALOG
-- ============================================================

INSERT OR IGNORE INTO supply_items (item_name, category, unit, description, requires_expiry) VALUES
('Chilled Chicken', 'FOOD', 'KG', 'Fresh chilled poultry requiring cold storage', 1),
('Milk', 'FOOD', 'LITER', 'Pasteurized milk cartons', 1),
('Rice', 'FOOD', 'KG', 'Dry white rice bags', 1),
('Blankets', 'SHELTER', 'PIECE', 'Heavy thermal blankets for overnight shelter', 0),
('Soap', 'HYGIENE', 'BAR', 'Antibacterial soap bars', 0),
('Toothpaste', 'HYGIENE', 'TUBE', 'Fluoride toothpaste tubes', 1),
('Hand Sanitizer', 'HYGIENE', 'BOTTLE', 'Alcohol-based hand sanitizer bottles', 1);


-- ============================================================
-- 7. DEMO DONATION DELIVERIES
-- ============================================================

INSERT INTO donation_deliveries
(donor_account_id, partner_id, received_by, notes, donation_status)
SELECT
    (SELECT account_id FROM accounts WHERE email = 'donor@carelink.com'),
    NULL,
    (SELECT account_id FROM accounts WHERE email = 'warehouse@carelink.com'),
    'Seeded pantry & hygiene donation',
    'RECEIVED'
WHERE EXISTS (SELECT 1 FROM accounts WHERE email = 'donor@carelink.com')
  AND NOT EXISTS (
      SELECT 1 FROM donation_deliveries
      WHERE notes = 'Seeded pantry & hygiene donation'
  );

INSERT INTO donation_deliveries
(donor_account_id, partner_id, received_by, notes, donation_status)
SELECT
    NULL,
    (SELECT partner_id FROM partners WHERE partner_name = 'Demo Food Bank'),
    (SELECT account_id FROM accounts WHERE email = 'warehouse@carelink.com'),
    'Seeded partner food & shelter delivery',
    'RECEIVED'
WHERE EXISTS (SELECT 1 FROM partners WHERE partner_name = 'Demo Food Bank')
  AND NOT EXISTS (
      SELECT 1 FROM donation_deliveries
      WHERE notes = 'Seeded partner food & shelter delivery'
  );

INSERT INTO donation_deliveries
(donor_account_id, partner_id, received_by, notes, donation_status)
SELECT
    (SELECT account_id FROM accounts WHERE email = 'donor@carelink.com'),
    NULL,
    NULL,
    'Pledge: 15 LITER of Milk (exp 2027-06-01) - Community milk drive',
    'EXPECTED'
WHERE EXISTS (SELECT 1 FROM accounts WHERE email = 'donor@carelink.com')
  AND NOT EXISTS (
      SELECT 1 FROM donation_deliveries
      WHERE notes = 'Pledge: 15 LITER of Milk (exp 2027-06-01) - Community milk drive'
  );


-- ============================================================
-- 8. DEMO STOCK LOTS (MULTIPLE BATCHES & EXPIRY DATES)
-- ============================================================

INSERT INTO stock_lots (item_id, donation_id, quantity_received, quantity_on_hand, expiry_date, lot_status)
SELECT i.item_id, d.donation_id, 30, 30, date('now', '+45 days'), 'AVAILABLE'
FROM supply_items i
JOIN donation_deliveries d ON d.notes = 'Seeded pantry & hygiene donation'
WHERE i.item_name = 'Rice'
  AND NOT EXISTS (
      SELECT 1 FROM stock_lots l WHERE l.item_id = i.item_id AND l.donation_id = d.donation_id AND l.quantity_received = 30
  );

INSERT INTO stock_lots (item_id, donation_id, quantity_received, quantity_on_hand, expiry_date, lot_status)
SELECT i.item_id, d.donation_id, 40, 40, date('now', '+180 days'), 'AVAILABLE'
FROM supply_items i
JOIN donation_deliveries d ON d.notes = 'Seeded partner food & shelter delivery'
WHERE i.item_name = 'Rice'
  AND NOT EXISTS (
      SELECT 1 FROM stock_lots l WHERE l.item_id = i.item_id AND l.donation_id = d.donation_id AND l.quantity_received = 40
  );

INSERT INTO stock_lots (item_id, donation_id, quantity_received, quantity_on_hand, expiry_date, lot_status)
SELECT i.item_id, d.donation_id, 10, 10, date('now', '+7 days'), 'AVAILABLE'
FROM supply_items i
JOIN donation_deliveries d ON d.notes = 'Seeded pantry & hygiene donation'
WHERE i.item_name = 'Milk'
  AND NOT EXISTS (
      SELECT 1 FROM stock_lots l WHERE l.item_id = i.item_id AND l.donation_id = d.donation_id AND l.quantity_received = 10
  );

INSERT INTO stock_lots (item_id, donation_id, quantity_received, quantity_on_hand, expiry_date, lot_status)
SELECT i.item_id, d.donation_id, 25, 25, date('now', '+30 days'), 'AVAILABLE'
FROM supply_items i
JOIN donation_deliveries d ON d.notes = 'Seeded partner food & shelter delivery'
WHERE i.item_name = 'Milk'
  AND NOT EXISTS (
      SELECT 1 FROM stock_lots l WHERE l.item_id = i.item_id AND l.donation_id = d.donation_id AND l.quantity_received = 25
  );

INSERT INTO stock_lots (item_id, donation_id, quantity_received, quantity_on_hand, expiry_date, lot_status)
SELECT i.item_id, d.donation_id, 20, 20, date('now', '+5 days'), 'AVAILABLE'
FROM supply_items i
JOIN donation_deliveries d ON d.notes = 'Seeded partner food & shelter delivery'
WHERE i.item_name = 'Chilled Chicken'
  AND NOT EXISTS (
      SELECT 1 FROM stock_lots l WHERE l.item_id = i.item_id AND l.donation_id = d.donation_id AND l.quantity_received = 20
  );

INSERT INTO stock_lots (item_id, donation_id, quantity_received, quantity_on_hand, expiry_date, lot_status)
SELECT i.item_id, d.donation_id, 30, 30, NULL, 'AVAILABLE'
FROM supply_items i
JOIN donation_deliveries d ON d.notes = 'Seeded partner food & shelter delivery'
WHERE i.item_name = 'Blankets'
  AND NOT EXISTS (
      SELECT 1 FROM stock_lots l WHERE l.item_id = i.item_id AND l.donation_id = d.donation_id AND l.quantity_received = 30
  );

INSERT INTO stock_lots (item_id, donation_id, quantity_received, quantity_on_hand, expiry_date, lot_status)
SELECT i.item_id, d.donation_id, 40, 40, NULL, 'AVAILABLE'
FROM supply_items i
JOIN donation_deliveries d ON d.notes = 'Seeded pantry & hygiene donation'
WHERE i.item_name = 'Soap'
  AND NOT EXISTS (
      SELECT 1 FROM stock_lots l WHERE l.item_id = i.item_id AND l.donation_id = d.donation_id AND l.quantity_received = 40
  );

INSERT INTO stock_lots (item_id, donation_id, quantity_received, quantity_on_hand, expiry_date, lot_status)
SELECT i.item_id, d.donation_id, 25, 25, date('now', '+365 days'), 'AVAILABLE'
FROM supply_items i
JOIN donation_deliveries d ON d.notes = 'Seeded pantry & hygiene donation'
WHERE i.item_name = 'Toothpaste'
  AND NOT EXISTS (
      SELECT 1 FROM stock_lots l WHERE l.item_id = i.item_id AND l.donation_id = d.donation_id AND l.quantity_received = 25
  );

INSERT INTO stock_lots (item_id, donation_id, quantity_received, quantity_on_hand, expiry_date, lot_status)
SELECT i.item_id, d.donation_id, 25, 25, date('now', '+300 days'), 'AVAILABLE'
FROM supply_items i
JOIN donation_deliveries d ON d.notes = 'Seeded pantry & hygiene donation'
WHERE i.item_name = 'Hand Sanitizer'
  AND NOT EXISTS (
      SELECT 1 FROM stock_lots l WHERE l.item_id = i.item_id AND l.donation_id = d.donation_id AND l.quantity_received = 25
  );


-- ============================================================
-- 9. DEMO AID KITS (COMPOSITE PATTERN: NESTED SUB-KITS)
-- ============================================================

INSERT OR IGNORE INTO aid_kits (kit_name, description) VALUES
('Hygiene Sub-Kit', 'Reusable personal hygiene bundle'),
('Family Relief Kit', 'Weekly household essentials with hygiene sub-kit'),
('Shelter Kit', 'Overnight shelter kit with hygiene sub-kit');

-- Hygiene Sub-Kit = 2 Soap + 1 Toothpaste + 1 Hand Sanitizer
INSERT INTO kit_components (parent_kit_id, item_id, sub_kit_id, quantity)
SELECT k.kit_id, i.item_id, NULL, 2
FROM aid_kits k, supply_items i
WHERE k.kit_name = 'Hygiene Sub-Kit' AND i.item_name = 'Soap'
  AND NOT EXISTS (SELECT 1 FROM kit_components c WHERE c.parent_kit_id = k.kit_id AND c.item_id = i.item_id);

INSERT INTO kit_components (parent_kit_id, item_id, sub_kit_id, quantity)
SELECT k.kit_id, i.item_id, NULL, 1
FROM aid_kits k, supply_items i
WHERE k.kit_name = 'Hygiene Sub-Kit' AND i.item_name = 'Toothpaste'
  AND NOT EXISTS (SELECT 1 FROM kit_components c WHERE c.parent_kit_id = k.kit_id AND c.item_id = i.item_id);

INSERT INTO kit_components (parent_kit_id, item_id, sub_kit_id, quantity)
SELECT k.kit_id, i.item_id, NULL, 1
FROM aid_kits k, supply_items i
WHERE k.kit_name = 'Hygiene Sub-Kit' AND i.item_name = 'Hand Sanitizer'
  AND NOT EXISTS (SELECT 1 FROM kit_components c WHERE c.parent_kit_id = k.kit_id AND c.item_id = i.item_id);

-- Family Relief Kit = 1 Hygiene Sub-Kit + 5 Rice + 2 Milk
INSERT INTO kit_components (parent_kit_id, item_id, sub_kit_id, quantity)
SELECT p.kit_id, NULL, sub.kit_id, 1
FROM aid_kits p, aid_kits sub
WHERE p.kit_name = 'Family Relief Kit' AND sub.kit_name = 'Hygiene Sub-Kit'
  AND NOT EXISTS (SELECT 1 FROM kit_components c WHERE c.parent_kit_id = p.kit_id AND c.sub_kit_id = sub.kit_id);

INSERT INTO kit_components (parent_kit_id, item_id, sub_kit_id, quantity)
SELECT k.kit_id, i.item_id, NULL, 5
FROM aid_kits k, supply_items i
WHERE k.kit_name = 'Family Relief Kit' AND i.item_name = 'Rice'
  AND NOT EXISTS (SELECT 1 FROM kit_components c WHERE c.parent_kit_id = k.kit_id AND c.item_id = i.item_id);

INSERT INTO kit_components (parent_kit_id, item_id, sub_kit_id, quantity)
SELECT k.kit_id, i.item_id, NULL, 2
FROM aid_kits k, supply_items i
WHERE k.kit_name = 'Family Relief Kit' AND i.item_name = 'Milk'
  AND NOT EXISTS (SELECT 1 FROM kit_components c WHERE c.parent_kit_id = k.kit_id AND c.item_id = i.item_id);

-- Shelter Kit = 1 Hygiene Sub-Kit + 2 Blankets
INSERT INTO kit_components (parent_kit_id, item_id, sub_kit_id, quantity)
SELECT p.kit_id, NULL, sub.kit_id, 1
FROM aid_kits p, aid_kits sub
WHERE p.kit_name = 'Shelter Kit' AND sub.kit_name = 'Hygiene Sub-Kit'
  AND NOT EXISTS (SELECT 1 FROM kit_components c WHERE c.parent_kit_id = p.kit_id AND c.sub_kit_id = sub.kit_id);

INSERT INTO kit_components (parent_kit_id, item_id, sub_kit_id, quantity)
SELECT k.kit_id, i.item_id, NULL, 2
FROM aid_kits k, supply_items i
WHERE k.kit_name = 'Shelter Kit' AND i.item_name = 'Blankets'
  AND NOT EXISTS (SELECT 1 FROM kit_components c WHERE c.parent_kit_id = k.kit_id AND c.item_id = i.item_id);
