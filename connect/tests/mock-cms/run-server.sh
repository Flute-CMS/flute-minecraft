#!/usr/bin/env bash
# Runs one headless server against the mock site and checks what the site saw.
# usage: run-server.sh <paper|folia|fabric|neoforge> <mc-version> <work-dir> <plugin-or-mod-jar> [--bot | --probe=<jar>]
# Needs java on PATH (21 for 1.21.x, 25+ for 26.x); --bot needs node with mineflayer resolvable.
# --probe adds the test-only mod that plays the bot's part inside the server (mods, versions mineflayer lacks).
# A work dir that already holds the server is reused as it is.
set -euo pipefail
PROJECT="$1"; VERSION="$2"; WORK="$3"; JAR="$4"; BOT="${5:-}"
HERE="$(cd "$(dirname "$0")" && pwd)"
# the jars may be named relative to the caller's directory, which is left below
abs() { echo "$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"; }
JAR="$(abs "$JAR")"
case "$BOT" in --probe=*) BOT="--probe=$(abs "${BOT#--probe=}")" ;; esac
MC_PORT="${MC_PORT:-25565}"; MOCK_PORT="${MOCK_PORT:-18931}"
MOCK="http://127.0.0.1:$MOCK_PORT"
FABRIC_LOADER="${FABRIC_LOADER:-0.20.1}"; FABRIC_INSTALLER="${FABRIC_INSTALLER:-1.1.2}"
FABRIC_API="${FABRIC_API:-0.166.2+26.3}"; NEOFORGE="${NEOFORGE:-26.3.0.109}"
UA="User-Agent: FluteMCLink-CI"

mkdir -p "$WORK"
cd "$WORK"
case "$PROJECT" in
  paper|folia)
    CONFIG_DIR=plugins/FluteMCLink; DROP=plugins
    if [ ! -f server.jar ]; then
      BUILD=$(curl -sf -H "$UA" "https://fill.papermc.io/v3/projects/$PROJECT/versions/$VERSION/builds/latest")
      URL=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["downloads"]["server:default"]["url"])' <<<"$BUILD")
      SHA=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["downloads"]["server:default"]["checksums"]["sha256"])' <<<"$BUILD")
      curl -sfL -H "$UA" -o server.jar "$URL"
      echo "$SHA  server.jar" | shasum -a 256 -c -
    fi
    START=(java -Xms512M -Xmx1536M -jar server.jar --nogui)
    ;;
  fabric)
    CONFIG_DIR=config/flutemclink; DROP=mods
    mkdir -p mods
    # the launcher fetches the vanilla server.jar itself unless one is already here (VANILLA_JAR)
    [ -n "${VANILLA_JAR:-}" ] && [ ! -f server.jar ] && cp "$VANILLA_JAR" server.jar
    [ -f fabric-launcher.jar ] || curl -sfL -H "$UA" -o fabric-launcher.jar \
      "https://meta.fabricmc.net/v2/versions/loader/$VERSION/$FABRIC_LOADER/$FABRIC_INSTALLER/server/jar"
    [ -f mods/fabric-api.jar ] || curl -sfL -H "$UA" -o mods/fabric-api.jar \
      "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/$FABRIC_API/fabric-api-$FABRIC_API.jar"
    START=(java -Xms512M -Xmx1536M -jar fabric-launcher.jar --nogui)
    ;;
  neoforge)
    CONFIG_DIR=config/flutemclink; DROP=mods
    mkdir -p mods
    if [ ! -f run.sh ]; then
      curl -sfL -H "$UA" -o installer.jar \
        "https://maven.neoforged.net/releases/net/neoforged/neoforge/$NEOFORGE/neoforge-$NEOFORGE-installer.jar"
      java -jar installer.jar --install-server . > install.log 2>&1 || { tail -40 install.log; exit 1; }
      rm -f installer.jar installer.jar.log
    fi
    echo "-Xms512M -Xmx1536M" > user_jvm_args.txt
    START=(bash run.sh --nogui)
    ;;
  *) echo "unknown project $PROJECT"; exit 2 ;;
esac

mkdir -p "$CONFIG_DIR"
# a reused work dir would remember the test commands as already run
rm -f "$CONFIG_DIR/queue.json"
echo "eula=true" > eula.txt
cat > server.properties <<EOF
online-mode=false
server-port=$MC_PORT
view-distance=3
simulation-distance=3
spawn-protection=0
max-players=4
level-type=minecraft\:flat
EOF
rm -f "$DROP"/FluteMCLink*.jar
cp "$JAR" "$DROP/"
case "$BOT" in --probe=*) cp "${BOT#--probe=}" "$DROP/" ;; esac
cat > "$CONFIG_DIR/config.yml" <<EOF
web-url: "$MOCK"
token: "flute_srv_0123456789abcdef0123456789abcdef0123456789abcdef"
allow-insecure-http: true
raw-commands:
  allowed: true
commands-per-tick: 10
persistent-queue: true
integrations:
  economy: false
  luckperms: false
  skinsrestorer: false
  litebans: false
  essentials: false
debug: true
EOF

python3 "$HERE/server.py" "$MOCK_PORT" > mock.log 2>&1 &
MOCK_PID=$!
"${START[@]}" > console.log 2>&1 < /dev/null &
MC_PID=$!
stop() {
  pkill -P "$MC_PID" 2>/dev/null || true
  kill "$MC_PID" 2>/dev/null && wait "$MC_PID" 2>/dev/null || true
  kill "$MOCK_PID" 2>/dev/null || true
}
trap stop EXIT

for _ in $(seq 1 200); do
  grep -q "Done (" console.log && break
  kill -0 "$MC_PID" 2>/dev/null || { tail -80 console.log; exit 1; }
  sleep 3
done
grep -q "Done (" console.log || { tail -80 console.log; exit 1; }
if grep -qE "Could not load plugin.*FluteMCLink|NoClassDefFoundError.*flutemc|UnsupportedOperationException|Mod resolution failed|flutemclink.*(failed|error)" console.log; then
  grep -nE "FluteMCLink|flutemc|UnsupportedOperation|resolution" console.log | head -40
  exit 1
fi

python3 "$HERE/verify.py" "$MOCK" 90
if [ "$BOT" = "--bot" ]; then
  node "$HERE/bot.js" 127.0.0.1 "$MC_PORT" "$MOCK" "$VERSION"
  python3 "$HERE/verify_player.py" "$MOCK" 60
elif [ "${BOT#--probe=}" != "$BOT" ]; then
  for _ in $(seq 1 60); do grep -qE "PROBE (PASS|FAIL)" console.log && break; sleep 2; done
  grep -E "PROBE" console.log
  grep -q "PROBE PASS" console.log || { grep -B2 -A20 "PROBE FAIL" console.log | head -60; exit 1; }
  python3 "$HERE/verify_player.py" "$MOCK" 60
fi
if grep -nE "Exception.*flutemc|at com\.flutemc" console.log; then
  echo "FAIL: plugin stack traces in the server log"
  exit 1
fi
echo "OK: $PROJECT $VERSION"
