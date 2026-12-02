#!/usr/bin/env bash
# Kreira zahtev za plaćanje karticom direktno u banci (kao PSP, po Z5) i ispisuje paymentUrl.
# Upotreba (iz foldera bank-backend): bash scripts/create-test-payment-request.sh [iznos=240.00] [valuta=RSD]
# Koristi dev bankMerchantId i dev HMAC ključ; samo za lokalni razvoj.
set -euo pipefail
cd "$(dirname "$0")/.."
if [ -f ../infra/.env ]; then set -a; . ../infra/.env; set +a; fi

AMOUNT="${1:-240.00}"
CURRENCY="${2:-RSD}"
BANK_URL="${BANK_BACKEND_URL:-https://localhost:8445}"
CA_CERT="${CERTS_DIR:-../infra/certs/out}/ca.crt"
BANK_MERCHANT_ID="${BANK_MERCHANT_ID:-BANK-MERCHANT-PARKING}"
BANK_HMAC_KEY="${BANK_HMAC_KEY:-dev-bank-hmac-key-parking-0123456789}"

STAN="$(printf '%06d' $(( (RANDOM * 32768 + RANDOM) % 1000000 )))"
PSP_TIMESTAMP="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
TIMESTAMP="$(date -u +%s)"
BODY="{\"bankMerchantId\":\"${BANK_MERCHANT_ID}\",\"type\":\"CARD\",\"amount\":${AMOUNT},\"currency\":\"${CURRENCY}\",\"stan\":\"${STAN}\",\"pspTimestamp\":\"${PSP_TIMESTAMP}\"}"
SIGNATURE="$(printf '%s' "${TIMESTAMP}.${BODY}" | openssl dgst -sha256 -hmac "${BANK_HMAC_KEY}" | sed 's/^.*= //')"

RESPONSE="$(curl -sS --ssl-no-revoke --cacert "${CA_CERT}" -X POST "${BANK_URL}/api/v1/payment-requests" \
  -H "Content-Type: application/json" \
  -H "X-Bank-Merchant-Id: ${BANK_MERCHANT_ID}" \
  -H "X-Timestamp: ${TIMESTAMP}" \
  -H "X-Signature: ${SIGNATURE}" \
  --data "${BODY}")"

echo "STAN:          ${STAN}"
echo "pspTimestamp:  ${PSP_TIMESTAMP}"
echo "Odgovor banke: ${RESPONSE}"
PAYMENT_URL="$(printf '%s' "${RESPONSE}" | sed -n 's/.*"paymentUrl":"\([^"]*\)".*/\1/p')"
if [ -n "${PAYMENT_URL}" ]; then
  echo "paymentUrl:    ${PAYMENT_URL}"
else
  echo "Zahtev nije uspeo." >&2
  exit 1
fi
