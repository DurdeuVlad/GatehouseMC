#!/usr/bin/env bash
# Starts a real server with the built jar and lets a player ask, get approved and join.
# Usage: start-server.sh JAR WORK_DIRECTORY true|false    (the last one switches Discord on, with a token that does not work)
# Runs on the Java in JAVA_HOME, which has to be the java_version of gradle.properties.
set -euo pipefail

jar="$1"
work="$2"
discord="$3"
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
java="$JAVA_HOME/bin/java"
property() { grep "^$1=" "$root/gradle.properties" | cut -d= -f2- | tr -d '\r'; }
version="$(property minecraft_version)"

"$java" -version 2>&1 | grep -q "version \"$(property java_version)\." || { echo "This is not Java $(property java_version)." >&2; exit 1; }
mkdir -p "$work/mods" "$work/config/gatehousemc"
# The copy of the Fabric API on Maven is empty for old versions, because its parts are separate files there.
curl -fsSL --retry 3 "$(property fabric_api_url)" -o "$work/mods/fabric-api.jar"
echo "$(property fabric_api_sha256)  $work/mods/fabric-api.jar" | sha256sum -c -
curl -fsSL --retry 3 https://maven.fabricmc.net/net/fabricmc/fabric-installer/1.1.2/fabric-installer-1.1.2.jar -o "$work/installer.jar"
cp "$jar" "$work/mods/"
cd "$work"
"$java" -jar installer.jar server -mcversion "$version" -loader "$(property loader_version)" -downloadMinecraft
echo 'eula=true' > eula.txt
printf '%s\n' online-mode=false white-list=true enforce-secure-profile=false server-port=25565 level-type=flat \
  generate-structures=false enable-rcon=true rcon.port=25575 rcon.password=test > server.properties
if [ "$discord" = true ]; then
  cat > config/gatehousemc/config.json <<'JSON'
{"routing": {"mode": "PRIMARY_FALLBACK", "providers": ["discord"]},
 "discord": {"enabled": true, "token": "MTAwMDAwMDAwMDAwMDAwMDAx.GfakeX.abcdefghijklmnopqrstuvwxyz0123456789AB",
  "guildId": "100000000000000001", "channelId": "100000000000000002", "allowedUserIds": ["100000000000000003"], "allowedRoleIds": []},
 "telegram": {"enabled": false}}
JSON
fi
# This test must not reach the real Discord.
printf '127.0.0.1 discord.com\n127.0.0.1 localhost\n127.0.0.1 %s\n' "$(hostname)" > hosts
"$java" -Xmx1500M "-Djdk.net.hosts.file=$PWD/hosts" -jar fabric-server-launch.jar nogui > server.log 2>&1 &
server=$!
trap 'kill "$server" 2>/dev/null || true; wait "$server" 2>/dev/null || true' EXIT
fail() { echo "FAILED: $1" >&2; tail -n 60 server.log >&2; exit 1; }
wait_for() { for _ in $(seq 180); do grep -q "$1" server.log && return; kill -0 "$server" 2>/dev/null || break; sleep 1; done; fail "no \"$1\" in the log"; }
player() { MC_VERSION="$version" MC_USERNAME=GateTester MC_EXPECTED_STATUS="$1" node "$here/src/smoke.mjs" || fail "the player was not $1"; }

wait_for 'Done ('
# On Minecraft 1.16.5 and older this also proves that the log lines of Gatehouse arrive at all.
wait_for 'GatehouseMC started'
grep -q 'NoClassDefFoundError\|ClassNotFoundException' server.log && fail 'a library is missing'
player rejected
sleep 2
RCON_HOST=127.0.0.1 RCON_PORT=25575 RCON_PASSWORD=test node "$here/src/rcon.mjs" 'gatehouse approve GateTester' || fail 'the command did not run'
sleep 2
player joined
grep -q 'NoClassDefFoundError\|ClassNotFoundException' server.log && fail 'a library is missing'
echo "Minecraft $version on Java $(property java_version), Discord switched on: $discord. All good."
