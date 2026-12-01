#!/usr/bin/env bash
# Adds the local CA (infra/certs/out/ca.crt) to the Trusted Root store of the CURRENT Windows user,
# so Chrome and Edge trust the HTTPS certificates of all local services. No administrator rights
# are needed; Windows shows a confirmation dialog that has to be confirmed with "Yes".
#
# Usage (Git Bash, from anywhere):
#   bash infra/certs/trust-ca-windows.sh
# Run it again after every new CA (generate-certs.sh --force or a new computer).
set -euo pipefail
export MSYS_NO_PATHCONV=1

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CA_CRT="$SCRIPT_DIR/out/ca.crt"

if [ ! -f "$CA_CRT" ]; then
  echo "Prvo pokreni bash infra/certs/generate-certs.sh" >&2
  exit 1
fi

# certutil.exe lives in System32, which is not always on the Git Bash PATH.
if command -v certutil.exe >/dev/null 2>&1; then
  CERTUTIL="certutil.exe"
else
  CERTUTIL="$(cygpath "${SYSTEMROOT:-C:\\Windows}")/System32/certutil.exe"
fi
if [ ! -x "$CERTUTIL" ] && ! command -v "$CERTUTIL" >/dev/null 2>&1; then
  echo "certutil.exe nije pronađen (očekivan u %SystemRoot%\\System32)." >&2
  exit 1
fi

THUMBPRINT="$(openssl x509 -in "$(cygpath -m "$CA_CRT")" -noout -fingerprint -sha1 | cut -d= -f2 | tr -d ':\r')"

if "$CERTUTIL" -user -verifystore Root "$THUMBPRINT" >/dev/null 2>&1; then
  echo "CA je već dodat (SHA-1 thumbprint: $THUMBPRINT)."
  exit 0
fi

echo "Dodajem lokalni CA u Trusted Root store trenutnog korisnika."
echo "Windows će prikazati prozor za potvrdu – klikni Yes."
"$CERTUTIL" -user -addstore Root "$(cygpath -w "$CA_CRT")"

if ! "$CERTUTIL" -user -verifystore Root "$THUMBPRINT" >/dev/null 2>&1; then
  echo "CA nije dodat (potvrda je možda odbijena). Pokreni skriptu ponovo." >&2
  exit 1
fi

echo
echo "CA je dodat. SHA-1 thumbprint: $THUMBPRINT"
echo "Potpuno zatvori Chrome (sve prozore) i ponovo ga otvori."
