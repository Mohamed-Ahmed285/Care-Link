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
 'volunteer123', 'VOLUNTEER', '01044444444');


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
