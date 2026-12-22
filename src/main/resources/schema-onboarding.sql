-- Existing accounts are grandfathered only when the column is first added.
ALTER TABLE IF EXISTS users ADD COLUMN IF NOT EXISTS onboarding_completed boolean NOT NULL DEFAULT true;
ALTER TABLE IF EXISTS users ALTER COLUMN onboarding_completed SET DEFAULT false;
