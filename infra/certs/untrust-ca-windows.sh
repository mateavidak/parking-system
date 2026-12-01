#!/usr/bin/env bash
# Removes the local CA (infra/certs/out/ca.crt) from the Trusted Root store of the current Windows
# user, by its SHA-1 thumbprint.
#
# Usage (Git Bash, from anywhere):
#   bash infra/certs/untrust-ca-windows.sh
set -euo pipefail
export MSYS_NO_PATHCONV=1

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CA_CRT="$SCRIPT_DIR/out/ca.crt"

if [ ! -f "$CA_CRT" ]; then
  echo "Nema infra/certs/out/ca.crt, pa nije poznat thumbprint CA koji treba ukloniti." >&2
  exit 1
fi

if command -v certutil.exe >/dev/null 2>&1; then
  CERTUTIL="certutil.exe"
else
  CERTUTIL="$(cygpath "${SYSTEMROOT:-C:\\Windows}")/System32/certutil.exe"
fi

THUMBPRINT="$(openssl x509 -in "$(cygpath -m "$CA_CRT")" -noout -fingerprint -sha1 | cut -d= -f2 | tr -d ':\r')"

if ! "$CERTUTIL" -user -verifystore Root "$THUMBPRINT" >/dev/null 2>&1; then
  echo "CA nije u Trusted Root store-u trenutnog korisnika (SHA-1 thumbprint: $THUMBPRINT)."
  exit 0
fi

echo "Uklanjam lokalni CA (SHA-1 thumbprint: $THUMBPRINT)."
"$CERTUTIL" -user -delstore Root "$THUMBPRINT"
echo "CA je uklonjen. Potpuno zatvori Chrome (sve prozore) i ponovo ga otvori."
