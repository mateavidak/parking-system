#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if [ -f ../infra/.env ]; then set -a; . ../infra/.env; set +a; fi
./mvnw spring-boot:run
