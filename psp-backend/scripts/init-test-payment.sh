#!/usr/bin/env bash
# Simulira parking-backend (klijenta PSP-a): inicijalizuje plaćanje po Z3 i ispisuje merchantOrderId i paymentUrl.
# Upotreba (iz foldera psp-backend): bash scripts/init-test-payment.sh [iznos=240.00] [valuta=RSD]
# Koristi dev klijenta PARKING (Z6); samo za lokalni razvoj.
set -euo pipefail
cd "$(dirname "$0")/.."
if [ -f ../infra/.env ]; then set -a; . ../infra/.env; set +a; fi

AMOUNT="${1:-240.00}"
CURRENCY="${2:-RSD}"
PSP_URL="${PSP_BACKEND_URL:-https://localhost:8444}"
CA_CERT="${CERTS_DIR:-../infra/certs/out}/ca.crt"
MERCHANT_ID="${MERCHANT_ID:-PARKING}"
API_KEY="${MERCHANT_API_KEY:-dev-parking-api-key-0123456789abcdef}"
SHARED_SECRET="${MERCHANT_SHARED_SECRET:-dev-parking-shared-secret-0123456789}"

new_uuid() {
  if command -v uuidgen >/dev/null 2>&1; then uuidgen | tr 'A-Z' 'a-z'
  elif [ -r /proc/sys/kernel/random/uuid ]; then cat /proc/sys/kernel/random/uuid
  else python -c 'import uuid; print(uuid.uuid4())' 2>/dev/null || python3 -c 'import uuid; print(uuid.uuid4())'
  fi
}

ORDER_ID="$(new_uuid)"
NONCE="$(new_uuid)"
TIMESTAMP="$(date -u +%s)"
MERCHANT_TIMESTAMP="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
BODY="{\"amount\":${AMOUNT},\"currency\":\"${CURRENCY}\",\"merchantOrderId\":\"${ORDER_ID}\",\"merchantTimestamp\":\"${MERCHANT_TIMESTAMP}\"}"
SIGNATURE="$(printf '%s' "${TIMESTAMP}.${NONCE}.${BODY}" | openssl dgst -sha256 -hmac "${SHARED_SECRET}" | sed 's/^.*= //')"

RESPONSE="$(curl -sS --ssl-no-revoke --cacert "${CA_CERT}" -X POST "${PSP_URL}/api/v1/payments" \
  -H "Content-Type: application/json" \
  -H "X-Merchant-Id: ${MERCHANT_ID}" \
  -H "X-Api-Key: ${API_KEY}" \
  -H "X-Timestamp: ${TIMESTAMP}" \
  -H "X-Nonce: ${NONCE}" \
  -H "X-Signature: ${SIGNATURE}" \
  --data "${BODY}")"

echo "Odgovor PSP-a:    ${RESPONSE}"
echo "merchantOrderId:  ${ORDER_ID}"
PAYMENT_URL="$(printf '%s' "${RESPONSE}" | sed -n 's/.*"paymentUrl":"\([^"]*\)".*/\1/p')"
if [ -n "${PAYMENT_URL}" ]; then
  echo "paymentUrl:       ${PAYMENT_URL}"
else
  echo "Inicijalizacija nije uspela." >&2
  exit 1
fi
