-- Add provisional enquiry flag to party_master so auto-created UserView enquiry accounts
-- remain distinguishable and block quotation creation until full GSTIN onboarding is completed.
ALTER TABLE party_master ADD COLUMN IF NOT EXISTS enquiry_only BOOLEAN NOT NULL DEFAULT FALSE;
