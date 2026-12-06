#!/usr/bin/env bash
# Proverava status plaćanja kao klijent PSP-a (GET /api/v1/payments/{merchantOrderId}/status, potpis po Z3).
# Upotreba (iz foldera psp-backend): bash scripts/get-payment-status.sh <merchantOrderId>
#                                  bash scripts/get-payment-status.sh --gtid <globalTransactionId>
#   --gtid: GET /api/v1/payments/by-global-transaction/{globalTransactionId}/status (isti odgovor)
set -euo pipefail
cd "$(dirname "$0")/.."
if [ -f ../infra/.env ]; then set -a; . ../infra/.env; set +a; fi

USAGE="Upotreba: bash scripts/get-payment-status.sh <merchantOrderId> | --gtid <globalTransactionId>"
if [ $# -lt 1 ]; then
  echo "${USAGE}" >&2
  exit 2
fi
if [ "$1" = "--gtid" ]; then
  if [ $# -lt 2 ] || [ -z "$2" ]; then
    echo "${USAGE}" >&2
    exit 2
  fi
  STATUS_PATH="/api/v1/payments/by-global-transaction/$2/status"
else
  STATUS_PATH="/api/v1/payments/$1/status"
fi
PSP_URL="${PSP_BACKEND_URL:-https://localhost:8444}"
CA_CERT="${CERTS_DIR:-../infra/certs/out}/ca.crt"
MERCHANT_ID="${MERCHANT_ID:-PARKING}"
API_KEY="${MERCHANT_API_KEY:-dev-parking-api-key-0123456789abcdef}"
SHARED_SECRET="${MERCHANT_SHARED_SECRET:-dev-parking-shared-secret-0123456789}"

if command -v uuidgen >/dev/null 2>&1; then NONCE="$(uuidgen | tr 'A-Z' 'a-z')"
elif [ -r /proc/sys/kernel/random/uuid ]; then NONCE="$(cat /proc/sys/kernel/random/uuid)"
else NONCE="$(python -c 'import uuid; print(uuid.uuid4())' 2>/dev/null || python3 -c 'import uuid; print(uuid.uuid4())')"
fi
TIMESTAMP="$(date -u +%s)"
# Za GET je rawBody prazan: potpis = HMAC(sharedSecret, timestamp + "." + nonce + ".")
SIGNATURE="$(printf '%s' "${TIMESTAMP}.${NONCE}." | openssl dgst -sha256 -hmac "${SHARED_SECRET}" | sed 's/^.*= //')"

curl -sS --ssl-no-revoke --cacert "${CA_CERT}" "${PSP_URL}${STATUS_PATH}" \
  -H "X-Merchant-Id: ${MERCHANT_ID}" \
  -H "X-Api-Key: ${API_KEY}" \
  -H "X-Timestamp: ${TIMESTAMP}" \
  -H "X-Nonce: ${NONCE}" \
  -H "X-Signature: ${SIGNATURE}"
echo
