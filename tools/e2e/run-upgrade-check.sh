#!/usr/bin/env bash
# Files a request with an older release, swaps in the new jar, and checks that the
# new version continues the same request instead of starting an empty database.
set -Eeuo pipefail

if [[ $# -ne 6 ]]; then
  echo "usage: $0 <fabric|forge|neoforge> <server-dir> <port> <old-artifact> <new-artifact> <minecraft-version>" >&2
  exit 2
fi

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
loader="$1" server_dir="$2" port="$3" old="$4" new="$5" minecraft="$6"

bash "$here/run-clean-server-smoke.sh" "$loader" "$server_dir" "$port" "$old" "$minecraft"
node "$here/src/check-request.mjs" "$server_dir" "E2E_${loader}" 1
rm "$server_dir/mods/$(basename "$old")"
bash "$here/run-clean-server-smoke.sh" "$loader" "$server_dir" "$port" "$new" "$minecraft"
node "$here/src/check-request.mjs" "$server_dir" "E2E_${loader}" 2
echo "upgrade kept the request"
