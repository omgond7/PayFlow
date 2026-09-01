#!/usr/bin/env bash
# ==============================================================================
# PayFlow - Standalone Database Test Data Seeder Script
# Seeds baseline accounts: System Reserve, Alice, and Bob
# Idempotent execution (ON CONFLICT DO NOTHING)
# ==============================================================================

set -euo pipefail

DB_HOST="${PAYFLOW_POSTGRES_HOST:-localhost}"
DB_PORT="${PAYFLOW_POSTGRES_PORT:-5432}"
DB_USER="${PAYFLOW_POSTGRES_USER:-payflow}"
DB_PASSWORD="${PAYFLOW_POSTGRES_PASSWORD:-payflow}"
DB_NAME="${PAYFLOW_POSTGRES_DB_NAME:-payflow_dev}"

echo "================================================================="
echo "PayFlow Account Data Seeder"
echo "Target Database: ${DB_HOST}:${DB_PORT}/${DB_NAME} (User: ${DB_USER})"
echo "================================================================="

# Deterministic UUIDs
SYSTEM_OWNER_ID="00000000-0000-0000-0000-000000000000"
ALICE_OWNER_ID="11111111-1111-1111-1111-111111111111"
BOB_OWNER_ID="22222222-2222-2222-2222-222222222222"

SQL_QUERY=$(cat <<EOF
-- Insert System Reserve Account (100,000,000.00 INR)
INSERT INTO accounts (id, owner_id, account_type, currency, balance, status, created_at, updated_at, version)
VALUES (
    gen_random_uuid(),
    '${SYSTEM_OWNER_ID}',
    'SYSTEM',
    'INR',
    10000000000,
    'ACTIVE',
    NOW(),
    NOW(),
    1
)
ON CONFLICT (owner_id, currency, account_type) DO UPDATE
SET updated_at = NOW();

-- Insert Alice User Account (10,000.00 INR)
INSERT INTO accounts (id, owner_id, account_type, currency, balance, status, created_at, updated_at, version)
VALUES (
    gen_random_uuid(),
    '${ALICE_OWNER_ID}',
    'USER',
    'INR',
    1000000,
    'ACTIVE',
    NOW(),
    NOW(),
    1
)
ON CONFLICT (owner_id, currency, account_type) DO UPDATE
SET updated_at = NOW();

-- Insert Bob User Account (5,000.00 INR)
INSERT INTO accounts (id, owner_id, account_type, currency, balance, status, created_at, updated_at, version)
VALUES (
    gen_random_uuid(),
    '${BOB_OWNER_ID}',
    'USER',
    'INR',
    500000,
    'ACTIVE',
    NOW(),
    NOW(),
    1
)
ON CONFLICT (owner_id, currency, account_type) DO UPDATE
SET updated_at = NOW();
EOF
)

# Execute via psql if installed locally, or fallback to docker container
if command -v psql >/dev/null 2>&1; then
    PGPASSWORD="${DB_PASSWORD}" psql -h "${DB_HOST}" -p "${DB_PORT}" -U "${DB_USER}" -d "${DB_NAME}" -c "${SQL_QUERY}"
elif docker ps --format '{{.Names}}' | grep -q "payflow-postgres"; then
    echo "psql not found locally, executing inside docker container payflow-postgres..."
    docker exec -i payflow-postgres psql -U "${DB_USER}" -d "${DB_NAME}" -c "${SQL_QUERY}"
else
    echo "Notice: Neither local psql nor running payflow-postgres container was found."
    echo "Spring Boot AccountDataSeeder CommandLineRunner will seed automatically upon application startup."
fi

echo "================================================================="
echo "Account seeding script completed."
echo "================================================================="
