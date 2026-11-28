#!/usr/bin/env bash
# Provision & start WAHA (WhatsApp HTTP API) Docker container on Oracle UAT / PROD Linux hosts.
# Safe to run repeatedly; preserves paired WhatsApp sessions under /srv/waha/sessions.
set -euo pipefail

WAHA_PORT="${WAHA_PORT:-3000}"
WAHA_CONTAINER="${WAHA_CONTAINER:-waha}"
WAHA_SESSION_DIR="${WAHA_SESSION_DIR:-/srv/waha/sessions}"

echo "=== Jasvi ERP: WAHA WhatsApp Engine Setup (port ${WAHA_PORT}) ==="

if ! command -v docker >/dev/null 2>&1; then
  echo "Docker CLI not found. Installing docker..."
  if command -v dnf >/dev/null 2>&1; then
    sudo dnf install -y docker || sudo dnf install -y moby-engine
  elif command -v apt-get >/dev/null 2>&1; then
    sudo apt-get update -y && sudo apt-get install -y docker.io
  else
    echo "Unsupported package manager. Install Docker manually and re-run." >&2
    exit 1
  fi
fi

sudo systemctl enable --now docker

if ! getent group docker >/dev/null 2>&1; then
  sudo groupadd docker
fi
if id dseerp >/dev/null 2>&1; then
  sudo usermod -aG docker dseerp || true
fi

sudo mkdir -p "${WAHA_SESSION_DIR}"

ARCH="$(uname -m)"
if [[ "${ARCH}" == "aarch64" || "${ARCH}" == "arm64" ]]; then
  WAHA_IMAGE="devlikeapro/waha:arm"
else
  WAHA_IMAGE="devlikeapro/waha"
fi

if docker inspect "${WAHA_CONTAINER}" >/dev/null 2>&1; then
  echo "Starting existing container ${WAHA_CONTAINER}..."
  docker start "${WAHA_CONTAINER}"
else
  echo "Pulling ${WAHA_IMAGE} and creating container ${WAHA_CONTAINER}..."
  docker pull "${WAHA_IMAGE}"
  docker run -d \
    --name "${WAHA_CONTAINER}" \
    --restart always \
    -p "127.0.0.1:${WAHA_PORT}:3000" \
    -v "${WAHA_SESSION_DIR}:/app/.sessions" \
    -e WAHA_NO_API_KEY=true \
    -e WAHA_DASHBOARD_NO_PASSWORD=true \
    -e WHATSAPP_SWAGGER_NO_PASSWORD=true \
    "${WAHA_IMAGE}"
fi

echo "Waiting for WAHA health check on http://127.0.0.1:${WAHA_PORT}/api/version ..."
for i in $(seq 1 20); do
  if curl -fsS "http://127.0.0.1:${WAHA_PORT}/api/version" >/dev/null 2>&1; then
    echo "WAHA is UP and healthy!"
    exit 0
  fi
  sleep 1
done

echo "WAHA container started, check 'docker logs ${WAHA_CONTAINER}' if health check is still booting." >&2
exit 1
