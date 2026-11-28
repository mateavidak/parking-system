#!/usr/bin/env bash
# Generates a local root CA and server certificates for all system components.
#
# Usage (Git Bash, from anywhere):
#   bash infra/certs/generate-certs.sh           # reuse existing CA if present
#   bash infra/certs/generate-certs.sh --force   # create a new CA (all clients must trust it again)
#
# Extra SAN entries (e.g. IP addresses of both computers) are read from the
# EXTRA_SANS environment variable or, if not set, from infra/.env.
# Example: EXTRA_SANS="192.168.1.10,192.168.1.11,my-host"
set -euo pipefail
export MSYS_NO_PATHCONV=1

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
INFRA_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
OUT_DIR="$SCRIPT_DIR/out"

CA_DAYS=1095
CERT_DAYS=365
CA_SUBJECT="/CN=SEP Parking Local CA"
COMPONENTS=(
  parking-backend
  psp-backend
  bank-backend
  paypal-service
  crypto-service
  parking-frontend
  psp-frontend
)

FORCE=false
for arg in "$@"; do
  case "$arg" in
    --force) FORCE=true ;;
    -h|--help)
      sed -n '2,10p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
      exit 0
      ;;
    *)
      echo "Unknown argument: $arg" >&2
      exit 1
      ;;
  esac
done

command -v openssl >/dev/null 2>&1 || { echo "openssl not found in PATH" >&2; exit 1; }

# Some installers (e.g. PostgreSQL psqlODBC) set OPENSSL_CONF to a file that does not exist,
# which breaks "openssl req". Ignore such a value and use OpenSSL's default config.
if [ -n "${OPENSSL_CONF:-}" ] && [ ! -f "$OPENSSL_CONF" ]; then
  echo "Ignoring OPENSSL_CONF ($OPENSSL_CONF): file does not exist."
  unset OPENSSL_CONF
fi

# EXTRA_SANS: environment variable has priority over infra/.env
if [ -z "${EXTRA_SANS:-}" ] && [ -f "$INFRA_DIR/.env" ]; then
  EXTRA_SANS="$(grep -E '^[[:space:]]*EXTRA_SANS=' "$INFRA_DIR/.env" | tail -n 1 | cut -d= -f2- | tr -d '\r"' || true)"
fi
EXTRA_SANS="${EXTRA_SANS:-}"

mkdir -p "$OUT_DIR"
cd "$OUT_DIR"

# --- Root CA ---------------------------------------------------------------
if [ -f ca.crt ] && [ -f ca.key ] && [ "$FORCE" = false ]; then
  echo "Using existing CA (ca.crt, ca.key). Use --force to create a new one."
else
  echo "Creating root CA ($CA_SUBJECT)..."
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:4096 -out ca.key 2>/dev/null
  openssl req -x509 -new -key ca.key -sha256 -days "$CA_DAYS" \
    -subj "$CA_SUBJECT" \
    -addext "basicConstraints=critical,CA:TRUE" \
    -addext "keyUsage=critical,keyCertSign,cRLSign" \
    -addext "subjectKeyIdentifier=hash" \
    -out ca.crt
fi

# --- Extra SAN entries -----------------------------------------------------
extra_san_entries=""
if [ -n "$EXTRA_SANS" ]; then
  IFS=',' read -ra items <<< "$EXTRA_SANS"
  for item in "${items[@]}"; do
    item="$(echo "$item" | tr -d '[:space:]')"
    [ -z "$item" ] && continue
    if [[ "$item" =~ ^[0-9]{1,3}(\.[0-9]{1,3}){3}$ ]] || [[ "$item" == *:* ]]; then
      extra_san_entries+=",IP:$item"
    else
      extra_san_entries+=",DNS:$item"
    fi
  done
fi

# --- Server certificates ---------------------------------------------------
for name in "${COMPONENTS[@]}"; do
  echo "Creating certificate for $name..."
  san="DNS:localhost,IP:127.0.0.1,DNS:$name$extra_san_entries"

  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$name.key" 2>/dev/null
  openssl req -new -key "$name.key" -subj "/CN=$name" -out "$name.csr"

  cat > "$name.ext" <<EOF
basicConstraints=critical,CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=serverAuth
subjectAltName=$san
subjectKeyIdentifier=hash
authorityKeyIdentifier=keyid,issuer
EOF

  openssl x509 -req -in "$name.csr" -CA ca.crt -CAkey ca.key -CAcreateserial \
    -days "$CERT_DAYS" -sha256 -extfile "$name.ext" -out "$name.crt" 2>/dev/null
done

rm -f ./*.csr ./*.ext ./*.srl

echo
echo "Done. Files in $OUT_DIR:"
ls -1 "$OUT_DIR"
