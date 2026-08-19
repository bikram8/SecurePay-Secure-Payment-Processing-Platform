-- Baseline detection policy. Weights are tunable at runtime via the rules API.

INSERT INTO fraud_rules (id, code, description, rule_type, threshold, secondary_threshold, weight, active, updated_at) VALUES
('11111111-0000-0000-0000-000000000001', 'HIGH_VALUE_TRANSFER',      'Transfer amount exceeds 100,000',                    'AMOUNT_THRESHOLD',           100000, NULL,   12.0, TRUE, CURRENT_TIMESTAMP),
('11111111-0000-0000-0000-000000000002', 'NEW_ACCOUNT_HIGH_VALUE',   'Account under 30 days moving over 50,000',           'NEW_ACCOUNT_HIGH_VALUE',         30, 50000, 20.0, TRUE, CURRENT_TIMESTAMP),
('11111111-0000-0000-0000-000000000003', 'VELOCITY_SPIKE',           'More than 15 transactions in 24 hours',              'VELOCITY_COUNT',                 15, NULL,   14.0, TRUE, CURRENT_TIMESTAMP),
('11111111-0000-0000-0000-000000000004', 'UNTRUSTED_DEVICE',         'Device trust score below 25',                        'DEVICE_TRUST',                   25, NULL,   15.0, TRUE, CURRENT_TIMESTAMP),
('11111111-0000-0000-0000-000000000005', 'GEO_VELOCITY_ANOMALY',     'Transaction over 500km from the usual location',     'GEO_DISTANCE',                  500, NULL,   11.0, TRUE, CURRENT_TIMESTAMP),
('11111111-0000-0000-0000-000000000006', 'NIGHT_HIGH_VALUE',         'Large transfer between midnight and 5am',            'NIGHT_HIGH_VALUE',            20000, NULL,   10.0, TRUE, CURRENT_TIMESTAMP),
('11111111-0000-0000-0000-000000000007', 'BENEFICIARY_FANOUT',       'More than 10 distinct beneficiaries in 7 days',      'BENEFICIARY_FANOUT',             10, NULL,   16.0, TRUE, CURRENT_TIMESTAMP),
('11111111-0000-0000-0000-000000000008', 'LOW_KYC_HIGH_VALUE',       'KYC level 1 account moving over 40,000',             'LOW_KYC_HIGH_VALUE',              1, 40000, 15.0, TRUE, CURRENT_TIMESTAMP),
('11111111-0000-0000-0000-000000000009', 'AMOUNT_DEVIATION',         'Amount over 8x the account average',                 'AMOUNT_DEVIATION',                8, NULL,   13.0, TRUE, CURRENT_TIMESTAMP),
('11111111-0000-0000-0000-00000000000a', 'NEW_BENEFICIARY_HIGH_VAL', 'First transfer to this beneficiary exceeds 25,000',  'NEW_BENEFICIARY_HIGH_VALUE',  25000, NULL,   12.0, TRUE, CURRENT_TIMESTAMP),
('11111111-0000-0000-0000-00000000000b', 'MULE_DESTINATION',         'Destination under 60 days receiving over 30,000',    'DEST_ACCOUNT_AGE',               60, 30000, 18.0, TRUE, CURRENT_TIMESTAMP),
('11111111-0000-0000-0000-00000000000c', 'DAILY_LIMIT_APPROACH',     'Transfer pushes daily usage above 80% of the limit', 'DAILY_LIMIT_APPROACH',          0.8, NULL,    9.0, TRUE, CURRENT_TIMESTAMP);
