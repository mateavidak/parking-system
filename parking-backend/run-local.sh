#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if [ -f ../infra/.env ]; then set -a; . ../infra/.env; set +a; fi
export SPRING_PROFILES_ACTIVE="${SPRING_PROFILES_ACTIVE:-parking-local}"
./mvnw spring-boot:run
