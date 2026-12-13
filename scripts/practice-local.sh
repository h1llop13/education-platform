#!/usr/bin/env bash
# Run from the repository root. No keys are written to disk.
set -euo pipefail
cd "$(dirname "$0")/.."
mode="${1:-check}"
if [[ "$mode" != check && "$mode" != start ]]; then
  echo 'Usage: bash scripts/practice-local.sh [check|start]' >&2
  exit 2
fi
docker info >/dev/null
for image in eclipse-temurin:21-jdk-jammy python:3.13-slim node:22-bookworm-slim; do
  if ! docker image inspect "$image" >/dev/null 2>&1; then
    docker pull "$image"
  fi
done
practice_secret="$(openssl rand -hex 32)"
PRACTICE_KEY="$practice_secret" python3 runner/server.py &
worker_pid=$!
check_db=""
cleanup() {
  kill "$worker_pid" 2>/dev/null || true
  wait "$worker_pid" 2>/dev/null || true
  if [[ -n "$check_db" ]]; then
    docker rm -f "$check_db" >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT
for attempt in {1..30}; do
  kill -0 "$worker_pid"
  if curl -fs -o /dev/null --max-time 1 http://127.0.0.1:8091/health; then break; fi
  sleep 0.2
done
curl -fsS -o /dev/null --max-time 1 http://127.0.0.1:8091/health
kill -0 "$worker_pid"
if [[ "$mode" == check ]]; then
  TEST_PRACTICE_DOCKER=1 python3 -m unittest discover -s runner -v
  # Use a new throwaway database on a random loopback port, never the developer's Compose volume.
  check_password="$(openssl rand -hex 24)"
  check_db="$(docker run --rm -d -e POSTGRES_PASSWORD="$check_password" -p 127.0.0.1::5432 postgres:16-alpine)"
  for attempt in {1..60}; do
    if docker exec "$check_db" pg_isready -h 127.0.0.1 -U postgres >/dev/null 2>&1; then break; fi
    sleep 0.5
  done
  docker exec "$check_db" pg_isready -h 127.0.0.1 -U postgres
  check_host="$(docker port "$check_db" 5432/tcp)"
  export DB_URL="jdbc:postgresql://$check_host/postgres"
  export DB_USERNAME=postgres DB_PASSWORD="$check_password"
  export SPRING_DATASOURCE_URL="$DB_URL" SPRING_DATASOURCE_USERNAME=postgres SPRING_DATASOURCE_PASSWORD="$check_password"
  export JWT_SECRET="$(openssl rand -hex 32)"
  PRACTICE_KEY="$practice_secret" TEST_PRACTICE_DOCKER=1 ./mvnw test
else
  docker compose up -d postgres
  export JWT_SECRET="${JWT_SECRET:-$(openssl rand -hex 32)}"
  PRACTICE_KEY="$practice_secret" ./mvnw spring-boot:run
fi
