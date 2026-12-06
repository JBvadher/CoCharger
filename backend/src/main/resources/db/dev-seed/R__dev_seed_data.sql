-- EVShare DEVELOPMENT seed data. NEVER used in production.
--
-- Loaded only by the `dev` Spring profile (application-dev.yml adds
-- classpath:db/dev-seed to spring.flyway.locations). The prod profile pins the
-- locations to classpath:db/migration, and the test profile does not load it.
--
-- Flyway repeatable migration: it runs after the versioned migrations and runs
-- again whenever this file changes. Every statement inserts only what is missing
-- (looked up by natural keys), so re-running never duplicates or overwrites data
-- that developers changed through the application.
--
-- Temporary development passwords (BCrypt cost 10), documented in
-- docs/database-design.md §13 and database/README.md:
--   admin@evshare.test                      EvShareDev-Admin-2026!
--   driver1@evshare.test, driver2@...       EvShareDev-Driver-2026!
--   host1@evshare.test,   host2@...         EvShareDev-Host-2026!
-- The .test domain is reserved (RFC 2606), so these addresses can never receive mail.

-- ---------------------------------------------------------------- users
INSERT INTO users (email, password_hash, status, email_verified_at)
SELECT s.email, s.hash, 'ACTIVE', '2026-01-01 00:00:00.000000'
  FROM (SELECT 'admin@evshare.test' AS email, '$2a$10$tOGRjlH24os2F9ldWmd9cOJRzG8l8IgmJsDE6DxdGTFCjZljdVgEm' AS hash
        UNION ALL SELECT 'driver1@evshare.test', '$2a$10$CNPdRRmsML.OMjNG59vF.OY.XjuwRpgEMoroNMZ5cWZMhYYiOyJ7K'
        UNION ALL SELECT 'driver2@evshare.test', '$2a$10$CNPdRRmsML.OMjNG59vF.OY.XjuwRpgEMoroNMZ5cWZMhYYiOyJ7K'
        UNION ALL SELECT 'host1@evshare.test',   '$2a$10$hcEk405vS5fRhyCS32x3r.EcukEGdpQ.WOJxHo.NpQGFtmLNWze/e'
        UNION ALL SELECT 'host2@evshare.test',   '$2a$10$hcEk405vS5fRhyCS32x3r.EcukEGdpQ.WOJxHo.NpQGFtmLNWze/e') s
 WHERE NOT EXISTS (SELECT 1 FROM users u WHERE u.email = s.email);

SET @admin   = (SELECT id FROM users WHERE email = 'admin@evshare.test');
SET @driver1 = (SELECT id FROM users WHERE email = 'driver1@evshare.test');
SET @driver2 = (SELECT id FROM users WHERE email = 'driver2@evshare.test');
SET @host1   = (SELECT id FROM users WHERE email = 'host1@evshare.test');
SET @host2   = (SELECT id FROM users WHERE email = 'host2@evshare.test');

INSERT INTO user_profiles (user_id, full_name, phone_e164, phone_verified_at)
SELECT s.user_id, s.full_name, s.phone, '2026-01-01 00:00:00.000000'
  FROM (SELECT @admin AS user_id, 'Dev Admin' AS full_name, '+919000000001' AS phone
        UNION ALL SELECT @driver1, 'Asha Driver',  '+919000000011'
        UNION ALL SELECT @driver2, 'Rohan Driver', '+919000000012'
        UNION ALL SELECT @host1,   'Priya Host',   '+919000000021'
        UNION ALL SELECT @host2,   'Vikram Host',  '+919000000022') s
 WHERE NOT EXISTS (SELECT 1 FROM user_profiles p WHERE p.user_id = s.user_id);

-- Every account is a driver (BR-ACC-04), hosts also HOST, the administrator also ADMIN.
INSERT INTO user_roles (user_id, role_id)
SELECT s.user_id, r.id
  FROM (SELECT @admin AS user_id, 'DRIVER' AS code
        UNION ALL SELECT @admin,   'ADMIN'
        UNION ALL SELECT @driver1, 'DRIVER'
        UNION ALL SELECT @driver2, 'DRIVER'
        UNION ALL SELECT @host1,   'DRIVER'
        UNION ALL SELECT @host1,   'HOST'
        UNION ALL SELECT @host2,   'DRIVER'
        UNION ALL SELECT @host2,   'HOST') s
  JOIN roles r ON r.code = s.code
 WHERE NOT EXISTS (SELECT 1 FROM user_roles ur WHERE ur.user_id = s.user_id AND ur.role_id = r.id);

-- ---------------------------------------------------------------- hosts
-- Payout account numbers are not seeded (they need the encryption key), only holder, bank and last 4 digits.
INSERT INTO host_profiles (user_id, display_name, bio, status, payout_account_holder, payout_bank_name,
                           payout_account_last4, payout_bank_routing_code, terms_accepted_at, agreement_version,
                           activated_at)
SELECT s.user_id, s.display_name, s.bio, 'VERIFIED', s.holder, 'Dev Test Bank', s.last4, 'DEVB0000001',
       '2026-01-01 00:00:00.000000', '2026-12-01', '2026-01-01 00:00:00.000000'
  FROM (SELECT @host1 AS user_id, 'Priya' AS display_name, 'Home charger in a quiet lane.' AS bio,
               'Priya Host' AS holder, '1111' AS last4
        UNION ALL SELECT @host2, 'Vikram', 'Fast charging near the city centre.', 'Vikram Host', '2222') s
 WHERE NOT EXISTS (SELECT 1 FROM host_profiles h WHERE h.user_id = s.user_id);

SET @hp1 = (SELECT id FROM host_profiles WHERE user_id = @host1);
SET @hp2 = (SELECT id FROM host_profiles WHERE user_id = @host2);

INSERT INTO host_verifications (host_profile_id, verification_type, status, submitted_at, reviewed_by_user_id, reviewed_at)
SELECT h.id, 'PHONE', 'APPROVED', '2026-01-01 00:00:00.000000', @admin, '2026-01-01 00:00:00.000000'
  FROM host_profiles h
 WHERE h.id IN (@hp1, @hp2)
   AND NOT EXISTS (SELECT 1 FROM host_verifications v WHERE v.host_profile_id = h.id AND v.verification_type = 'PHONE');

-- ---------------------------------------------------------------- addresses (fictional)
INSERT INTO addresses (user_id, address_type, label, line1, locality, city, state_region, postal_code, latitude, longitude)
SELECT s.user_id, 'CHARGER_SITE', s.label, s.line1, s.locality, s.city, s.state_region, s.postal_code, s.lat, s.lng
  FROM (SELECT @host1 AS user_id, 'DEV-SITE-1' AS label, '1 Test Lane, 12th Main' AS line1, 'Indiranagar' AS locality,
               'Bengaluru' AS city, 'Karnataka' AS state_region, '560038' AS postal_code, 12.971900 AS lat, 77.641200 AS lng
        UNION ALL SELECT @host2, 'DEV-SITE-2', '2 Sample Road, Lane 5', 'Koregaon Park', 'Pune', 'Maharashtra', '411001',
               18.536200, 73.893900
        UNION ALL SELECT @host2, 'DEV-SITE-3', '3 Demo Avenue', 'Whitefield', 'Bengaluru', 'Karnataka', '560066',
               12.969800, 77.750000) s
 WHERE NOT EXISTS (SELECT 1 FROM addresses a WHERE a.user_id = s.user_id AND a.label = s.label);

SET @site1 = (SELECT id FROM addresses WHERE user_id = @host1 AND label = 'DEV-SITE-1');
SET @site2 = (SELECT id FROM addresses WHERE user_id = @host2 AND label = 'DEV-SITE-2');
SET @site3 = (SELECT id FROM addresses WHERE user_id = @host2 AND label = 'DEV-SITE-3');

-- ---------------------------------------------------------------- chargers
-- Covers each workflow state used in development: PUBLISHED (discoverable),
-- SUBMITTED (admin queue) and DRAFT. Two chargers share host 1's address (BR-CHG-09).
-- Public coordinates are fixed offsets of ~300 m from the exact site (BR-PRIV-02).
INSERT INTO chargers (host_profile_id, address_id, title, description, property_type, charger_type, power_kw,
                      connector_count, tethered_cable, parking_type, access_instructions, house_rules, public_latitude, public_longitude,
                      status, published, submitted_at, reviewed_by_user_id, reviewed_at)
SELECT s.hp, s.site, s.title, s.description, IF(s.parking = 'CAR_PARK', 'PARKING_FACILITY', 'HOUSE'),
       s.charger_type, s.power_kw, IF(s.charger_type = 'DC', 2, 1), s.tethered, s.parking, s.access, s.rules,
       s.plat, s.plng, s.status, s.published, s.submitted_at,
       IF(s.status = 'PUBLISHED', @admin, NULL), IF(s.status = 'PUBLISHED', '2026-01-02 00:00:00.000000', NULL)
  FROM (SELECT @hp1 AS hp, @site1 AS site, 'DEV Indiranagar driveway Type 2 (7.4 kW)' AS title,
               'Wall box on a private driveway. Tethered Type 2 cable.' AS description, 'AC' AS charger_type,
               7.4 AS power_kw, TRUE AS tethered, 'DRIVEWAY' AS parking,
               'Gate code is shared after booking (dev sample).' AS access, 'Please do not block the gate.' AS rules,
               12.974300 AS plat, 77.639600 AS plng, 'PUBLISHED' AS status, TRUE AS published,
               '2026-01-01 12:00:00.000000' AS submitted_at
        UNION ALL SELECT @hp1, @site1, 'DEV Indiranagar 3.3 kW socket',
               'Domestic 15 A socket for portable chargers.', 'AC', 3.3, FALSE, 'DRIVEWAY',
               'Socket next to the gate (dev sample).', NULL, 12.973900, 77.643700, 'SUBMITTED', FALSE,
               '2026-01-03 12:00:00.000000'
        UNION ALL SELECT @hp2, @site2, 'DEV Koregaon Park DC fast charger (30 kW)',
               'DC fast charger in a covered car park.', 'DC', 30.0, TRUE, 'CAR_PARK',
               'Bay 4, level -1 (dev sample).', 'Move the car when charging ends.', 18.538400, 73.891500, 'PUBLISHED',
               TRUE, '2026-01-01 12:00:00.000000'
        UNION ALL SELECT @hp2, @site3, 'DEV Whitefield garage Type 2 (11 kW)',
               'Garage charger, still being set up.', 'AC', 11.0, FALSE, 'GARAGE', NULL, NULL,
               12.967500, 77.752600, 'DRAFT', FALSE, NULL) s
 WHERE NOT EXISTS (SELECT 1 FROM chargers c WHERE c.host_profile_id = s.hp AND c.title = s.title);

SET @c1 = (SELECT id FROM chargers WHERE host_profile_id = @hp1 AND title = 'DEV Indiranagar driveway Type 2 (7.4 kW)');
SET @c2 = (SELECT id FROM chargers WHERE host_profile_id = @hp1 AND title = 'DEV Indiranagar 3.3 kW socket');
SET @c3 = (SELECT id FROM chargers WHERE host_profile_id = @hp2 AND title = 'DEV Koregaon Park DC fast charger (30 kW)');
SET @c4 = (SELECT id FROM chargers WHERE host_profile_id = @hp2 AND title = 'DEV Whitefield garage Type 2 (11 kW)');

INSERT INTO charger_connectors (charger_id, connector_type, max_power_kw)
SELECT s.charger_id, s.connector_type, s.kw
  FROM (SELECT @c1 AS charger_id, 'TYPE_2' AS connector_type, 7.4 AS kw
        UNION ALL SELECT @c2, 'DOMESTIC_SOCKET', 3.3
        UNION ALL SELECT @c3, 'CCS2', 30.0
        UNION ALL SELECT @c3, 'CHADEMO', 25.0
        UNION ALL SELECT @c4, 'TYPE_2', 11.0) s
 WHERE NOT EXISTS (SELECT 1 FROM charger_connectors x
                    WHERE x.charger_id = s.charger_id AND x.connector_type = s.connector_type);

INSERT INTO charger_amenities (charger_id, amenity_id)
SELECT s.charger_id, a.id
  FROM (SELECT @c1 AS charger_id, 'WELL_LIT' AS code
        UNION ALL SELECT @c1, 'CCTV'
        UNION ALL SELECT @c2, 'WELL_LIT'
        UNION ALL SELECT @c3, 'COVERED_PARKING'
        UNION ALL SELECT @c3, 'SECURITY_GUARD'
        UNION ALL SELECT @c3, 'RESTROOM'
        UNION ALL SELECT @c3, 'FOOD_NEARBY'
        UNION ALL SELECT @c4, 'COVERED_PARKING') s
  JOIN amenities a ON a.code = s.code
 WHERE NOT EXISTS (SELECT 1 FROM charger_amenities x WHERE x.charger_id = s.charger_id AND x.amenity_id = a.id);

-- Current price per charger (INR). Only inserted when the charger has no price yet.
INSERT INTO charger_pricing (charger_id, currency, hourly_rate, minimum_price, effective_from, created_by_user_id)
SELECT s.charger_id, 'INR', s.rate, s.minimum, '2026-01-01 00:00:00.000000', s.created_by
  FROM (SELECT @c1 AS charger_id, 80.00 AS rate, NULL AS minimum, @host1 AS created_by
        UNION ALL SELECT @c2, 50.00, NULL, @host1
        UNION ALL SELECT @c3, 350.00, 200.00, @host2
        UNION ALL SELECT @c4, 100.00, NULL, @host2) s
 WHERE NOT EXISTS (SELECT 1 FROM charger_pricing p WHERE p.charger_id = s.charger_id);

-- Weekly availability in each charger's local time (Asia/Kolkata), minutes from midnight.
INSERT INTO availability_rules (charger_id, day_of_week, start_minute, end_minute)
SELECT s.charger_id, d.day_of_week, s.start_minute, s.end_minute
  FROM (SELECT 1 AS day_of_week UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
        UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7) d
  JOIN (SELECT @c1 AS charger_id, 1 AS first_day, 5 AS last_day, 1080 AS start_minute, 1440 AS end_minute -- Mon-Fri 18:00-24:00
        UNION ALL SELECT @c1, 6, 7,  480, 1320                                                             -- Sat-Sun 08:00-22:00
        UNION ALL SELECT @c2, 1, 7,  540, 1080                                                             -- daily 09:00-18:00
        UNION ALL SELECT @c3, 1, 7,  360, 1380                                                             -- daily 06:00-23:00
        UNION ALL SELECT @c4, 1, 5,  480, 1200) s                                                          -- Mon-Fri 08:00-20:00
    ON d.day_of_week BETWEEN s.first_day AND s.last_day
 WHERE NOT EXISTS (SELECT 1 FROM availability_rules r
                    WHERE r.charger_id = s.charger_id AND r.day_of_week = d.day_of_week
                      AND r.start_minute = s.start_minute);

-- ---------------------------------------------------------------- vehicles
INSERT INTO vehicles (user_id, nickname, make, model, model_year, battery_kwh, registration_number, is_default)
SELECT s.user_id, s.nickname, s.make, s.model, s.model_year, s.battery, s.reg, s.is_default
  FROM (SELECT @driver1 AS user_id, 'Daily car' AS nickname, 'Tata' AS make, 'Nexon EV' AS model,
               2024 AS model_year, 40.50 AS battery, 'DEV-KA01-0001' AS reg, TRUE AS is_default
        UNION ALL SELECT @driver2, 'City car', 'Tata', 'Tiago EV', 2023, 24.00, 'DEV-MH12-0002', TRUE
        UNION ALL SELECT @driver2, 'Weekend car', 'Hyundai', 'Kona Electric', 2022, 39.20, 'DEV-MH12-0003', FALSE
        UNION ALL SELECT @host1, NULL, 'MG', 'Comet EV', 2024, 17.30, 'DEV-KA03-0004', TRUE) s
 WHERE NOT EXISTS (SELECT 1 FROM vehicles v WHERE v.user_id = s.user_id AND v.registration_number = s.reg);

INSERT INTO vehicle_connectors (vehicle_id, connector_type)
SELECT v.id, s.connector_type
  FROM (SELECT 'DEV-KA01-0001' AS reg, 'CCS2' AS connector_type
        UNION ALL SELECT 'DEV-KA01-0001', 'TYPE_2'
        UNION ALL SELECT 'DEV-MH12-0002', 'CCS2'
        UNION ALL SELECT 'DEV-MH12-0002', 'TYPE_2'
        UNION ALL SELECT 'DEV-MH12-0002', 'DOMESTIC_SOCKET'
        UNION ALL SELECT 'DEV-MH12-0003', 'CCS2'
        UNION ALL SELECT 'DEV-MH12-0003', 'TYPE_2'
        UNION ALL SELECT 'DEV-KA03-0004', 'TYPE_2') s
  JOIN vehicles v ON v.registration_number = s.reg
 WHERE NOT EXISTS (SELECT 1 FROM vehicle_connectors x WHERE x.vehicle_id = v.id AND x.connector_type = s.connector_type);
