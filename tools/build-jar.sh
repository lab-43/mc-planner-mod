#!/usr/bin/env bash
# Builds the mod jar for one Minecraft 26.x version WITHOUT Gradle: javac against the jars of a Minecraft install, then zip.
# Minecraft 26.x is not obfuscated and the mod uses no mixins, so this jar is the same as Loom's output.
# (The normal build is Gradle — `./gradlew build` — this script is for machines without access to Fabric's maven.)
#
#   MC_CP=<classpath: client jar + libraries + Fabric API module jars + Mod Menu>  tools/build-jar.sh [version]
#   or MC_CP_FILE=<file with that classpath>; MC_VERSION=26.2 (default) picks versions/<minecraft>.
#   Not for 1.21.11 and older: those need Loom's remapping.
set -euo pipefail
MOD="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-25-openjdk-amd64}"
VERSION="${1:-$(grep '^mod_version=' "$MOD/gradle.properties" | cut -d= -f2)}"
MC="${MC_VERSION:-26.2}"
case "$MC" in 26.*) ;; *) echo "Minecraft $MC needs Gradle: ./gradlew :$MC:build" >&2; exit 1 ;; esac
PROPS="$MOD/versions/$MC/gradle.properties"
prop() { grep "^$1=" "$PROPS" | cut -d= -f2; }
SOURCES=("$MOD/src/main/java")
for c in $(prop compat | tr ',' ' '); do SOURCES+=("$MOD/src/compat/$c/java"); done
CP="${MC_CP:-$(cat "${MC_CP_FILE:-/home/claude/mc/cp.txt}")}"

OUT="$MOD/build/local"
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$MOD/build/libs"

echo "javac --release 25 (Minecraft $MC)"
"$JAVA_HOME/bin/javac" --release 25 -encoding UTF-8 -Xlint:all,-classfile,-processing,-serial -proc:none \
  -cp "$CP" -d "$OUT/classes" $(find "${SOURCES[@]}" -name '*.java')

cp -r "$MOD/src/main/resources/." "$OUT/classes/"
sed -i -e "s/\${version}/$VERSION/g" -e "s/\${minecraft}/$(prop minecraft_range)/g" -e "s/\${java}/$(prop java_version)/g" \
  -e "s/\${fabric_api}/$(prop fabric_api_min)/g" -e "s/\${loader}/$(prop loader_min)/g" "$OUT/classes/fabric.mod.json"
[ -f "$MOD/LICENSE" ] && cp "$MOD/LICENSE" "$OUT/classes/LICENSE_mcplanner" || true

JAR="$MOD/build/libs/mcplanner-$VERSION+mc$MC.jar"
rm -f "$JAR"
( cd "$OUT/classes" && "$JAVA_HOME/bin/jar" --create --file "$JAR" --manifest=<(printf 'Fabric-Mapping-Namespace: official\nFabric-Minecraft-Version: %s\nImplementation-Version: %s\n' "$MC" "$VERSION") . )
echo "built $JAR ($(du -h "$JAR" | cut -f1))"
