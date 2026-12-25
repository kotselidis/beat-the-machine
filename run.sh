#!/usr/bin/env bash
# Builds and starts the demo. PORT=9000 ./run.sh takes another port.
#   ./run.sh             for this computer only
#   ./run.sh --audience  phones on the same network can join the room (ADDRESS=192.168.1.5 if it shows the wrong one)
set -euo pipefail
cd "$(dirname "$0")"
unset TORNADOVM_HOME # TornadoVM comes from Maven Central
export PORT="${PORT:-8110}"
app=target/quarkus-app/quarkus-run.jar
scripts/install-jitcast.sh
if [ ! -f $app ] || [ -n "$(find src pom.xml -newer $app)" ]; then
    ./mvnw -q -B package
fi
exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" --enable-native-access=ALL-UNNAMED -XX:MaxDirectMemorySize=16g ${JAVA_OPTS:-} -jar $app "$@"
