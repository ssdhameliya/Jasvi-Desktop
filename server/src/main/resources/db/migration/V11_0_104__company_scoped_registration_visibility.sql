-- V11_0_104__company_scoped_registration_visibility.sql
-- Adds unique Company Code, company-scoped user registration routing, notified admin audit,
-- and central/local pending registration visibility on licensed_client_registry.

ALTER TABLE licensed_client_registry
    ADD COLUMN IF NOT EXISTS company_code VARCHAR(32),
    ADD COLUMN IF NOT EXISTS pending_registrations_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS pending_registrations_summary TEXT;

ALTER TABLE app_license
    ADD COLUMN IF NOT EXISTS company_code VARCHAR(32);

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS company_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS company_code VARCHAR(32);

ALTER TABLE registration_request
    ADD COLUMN IF NOT EXISTS company_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS company_code VARCHAR(32),
    ADD COLUMN IF NOT EXISTS machine_id VARCHAR(128),
    ADD COLUMN IF NOT EXISTS notified_admins TEXT;

UPDATE licensed_client_registry
SET company_code = LEFT(COALESCE(NULLIF(UPPER(REGEXP_REPLACE(COALESCE(company_name, ''), '[^A-Za-z0-9]', '', 'g')), ''), 'CMP'), 4)
    || '-' || LPAD(CAST(id AS TEXT), 3, '0')
WHERE company_code IS NULL OR TRIM(company_code) = '';

CREATE UNIQUE INDEX IF NOT EXISTS idx_lcr_company_code
    ON licensed_client_registry(UPPER(TRIM(company_code)))
    WHERE company_code IS NOT NULL AND TRIM(company_code) <> '';

UPDATE app_license a
SET company_code = (
    SELECT r.company_code FROM licensed_client_registry r
    WHERE UPPER(TRIM(COALESCE(r.company_name, ''))) = UPPER(TRIM(COALESCE(a.company_name, '')))
      AND r.company_code IS NOT NULL
    ORDER BY r.id DESC LIMIT 1
)
WHERE (a.company_code IS NULL OR TRIM(a.company_code) = '')
  AND a.company_name IS NOT NULL;

UPDATE users
SET company_name = (SELECT company_name FROM app_license WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1),
    company_code = (SELECT company_code FROM app_license WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1)
WHERE (company_name IS NULL OR TRIM(company_name) = '')
  AND UPPER(TRIM(COALESCE(role, ''))) <> 'SUPER_ADMIN'
  AND UPPER(TRIM(COALESCE(username, ''))) <> 'SUPERADMIN'
  AND EXISTS (SELECT 1 FROM app_license WHERE status = 'ACTIVE' AND company_name IS NOT NULL AND TRIM(company_name) <> '');

UPDATE registration_request
SET company_name = (SELECT company_name FROM app_license WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1),
    company_code = (SELECT company_code FROM app_license WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1)
WHERE (company_name IS NULL OR TRIM(company_name) = '')
  AND EXISTS (SELECT 1 FROM app_license WHERE status = 'ACTIVE' AND company_name IS NOT NULL AND TRIM(company_name) <> '');
