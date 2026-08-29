#!/usr/bin/env bash
# Demo script: hammers /api/check for each configured client fast enough to
# trip its rate limit, and prints a summary of allowed vs rejected counts.
# Usage: ./demo.sh [host:port]
set -euo pipefail

BASE_URL="http://${1:-localhost:8080}"

check_client() {
    local client_id="$1"
    local requests="$2"

    echo "== ${client_id}: firing ${requests} requests as fast as possible =="

    local allowed=0
    local rejected=0
    local codes=()

    for ((i = 1; i <= requests; i++)); do
        code=$(curl -s -o /dev/null -w "%{http_code}" "${BASE_URL}/api/check?clientId=${client_id}")
        codes+=("$code")
        if [[ "$code" == "200" ]]; then
            allowed=$((allowed + 1))
        else
            rejected=$((rejected + 1))
        fi
    done

    echo "  codes: ${codes[*]}"
    echo "  allowed=${allowed} rejected=${rejected}"
    echo
}

echo "Target: ${BASE_URL}"
echo

# customerC: 10 requests/second — bursting 20 in a tight loop should reject roughly half.
check_client "customerC" 20

# customerA: 100 requests/minute — bursting 120 should reject the last ~20.
check_client "customerA" 120

# customerB: 1000 requests/minute — bursting 50 should all be allowed (demonstrates a higher limit).
check_client "customerB" 50

echo "Done. Compare against ratelimiter.clients in application.yml:"
echo "  customerA -> 100 req/min, customerB -> 1000 req/min, customerC -> 10 req/sec"
echo
echo "Check metrics with:"
echo "  curl -s ${BASE_URL}/actuator/prometheus | grep ratelimiter_requests"
