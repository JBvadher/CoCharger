-- EVShare initial schema, part 10: reference data and default platform settings.
-- Only lookup values and decided defaults (docs/business-rules.md); no users,
-- chargers or other business data. Admins change settings through the application.

INSERT INTO roles (code, name, description) VALUES
    ('DRIVER', 'Driver', 'Searches and books chargers. Granted to every account (BR-ACC-04).'),
    ('HOST',   'Host',   'Lists chargers. Granted on completing host onboarding.'),
    ('ADMIN',  'Admin',  'Operates the platform. Never self-assigned.');

INSERT INTO connector_types (code, name, current_type, sort_order) VALUES
    ('TYPE_1',          'Type 1 (J1772)',            'AC',    10),
    ('TYPE_2',          'Type 2 (Mennekes)',         'AC',    20),
    ('CCS1',            'CCS Combo 1',               'DC',    30),
    ('CCS2',            'CCS Combo 2',               'DC',    40),
    ('CHADEMO',         'CHAdeMO',                   'DC',    50),
    ('GB_T',            'GB/T',                      'AC_DC', 60),
    ('NACS',            'NACS',                      'AC_DC', 70),
    ('DOMESTIC_SOCKET', 'Domestic socket (15 A)',    'AC',    80);

INSERT INTO amenities (code, name, sort_order) VALUES
    ('COVERED_PARKING',       'Covered parking',          10),
    ('WELL_LIT',              'Well lit at night',        20),
    ('CCTV',                  'CCTV / security camera',   30),
    ('SECURITY_GUARD',        'Security guard',           40),
    ('RESTROOM',              'Restroom access',          50),
    ('WIFI',                  'Wi-Fi',                    60),
    ('SEATING_AREA',          'Seating / waiting area',   70),
    ('DRINKING_WATER',        'Drinking water',           80),
    ('FOOD_NEARBY',           'Food or cafe nearby',      90),
    ('WHEELCHAIR_ACCESSIBLE', 'Wheelchair accessible',   100);

INSERT INTO commission_rules (scope, rate_percent, effective_from, reason) VALUES
    ('GLOBAL', 12.00, '2026-01-01 00:00:00.000000', 'Launch default: 12% deducted from the host share (BR-EARN-01)');

INSERT INTO system_settings (setting_key, setting_value, value_type, description) VALUES
    ('booking.hold_minutes',                   '10',    'INTEGER', 'Unpaid booking hold before expiry (BR-BOOK-06)'),
    ('booking.slot_minutes',                   '30',    'INTEGER', 'Time granularity of availability and bookings (BR-AVL-01)'),
    ('booking.min_duration_minutes',           '30',    'INTEGER', 'Shortest booking (BR-BOOK-02)'),
    ('booking.max_duration_minutes',           '720',   'INTEGER', 'Longest booking, 12 h (BR-BOOK-02)'),
    ('booking.min_lead_minutes',               '30',    'INTEGER', 'Earliest start relative to now (BR-AVL-03)'),
    ('booking.horizon_days',                   '30',    'INTEGER', 'Latest start relative to now (BR-AVL-03)'),
    ('booking.max_pending_per_driver',         '3',     'INTEGER', 'PENDING_PAYMENT bookings per driver (BR-BOOK-07)'),
    ('booking.max_overlapping_confirmed',      '2',     'INTEGER', 'Overlapping CONFIRMED bookings per driver (BR-BOOK-07)'),
    ('cancellation.full_refund_min_hours',     '24',    'INTEGER', 'Driver cancels at least this long before start: 100% refund (BR-CANC-01)'),
    ('cancellation.partial_refund_min_hours',  '2',     'INTEGER', 'Driver cancels at least this long before start: partial refund (BR-CANC-01)'),
    ('cancellation.partial_refund_percent',    '50.00', 'DECIMAL', 'Partial refund percentage (BR-CANC-01)'),
    ('session.checkin_open_minutes',           '15',    'INTEGER', 'Check-in opens this long before start (BR-SESS-01)'),
    ('session.auto_complete_minutes',          '60',    'INTEGER', 'IN_PROGRESS auto-completed this long after end (BR-SESS-02)'),
    ('earnings.hold_days',                     '7',     'INTEGER', 'Days after completion before earnings are AVAILABLE (BR-EARN-03)'),
    ('review.window_days',                     '14',    'INTEGER', 'Days after completion a review may be written (BR-REV-01)'),
    ('review.edit_hours',                      '48',    'INTEGER', 'Hours a review stays editable (BR-REV-03)'),
    ('host.max_chargers',                      '20',    'INTEGER', 'Chargers per host (BR-CHG-08)'),
    ('auth.max_failed_logins',                 '5',     'INTEGER', 'Failed logins before temporary lock (BR-ACC-06)'),
    ('auth.lockout_minutes',                   '15',    'INTEGER', 'Login lock duration (BR-ACC-06)'),
    ('search.default_radius_km',               '10',    'INTEGER', 'Default search radius (FR-SRCH-02)'),
    ('search.max_radius_km',                   '50',    'INTEGER', 'Largest search radius (FR-SRCH-02)');
