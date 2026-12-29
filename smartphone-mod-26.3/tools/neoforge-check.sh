#!/usr/bin/env bash
# neoforge-check.sh <NeoForge version> <mod jar>...: does everything the mod uses still exist in that NeoForge version?
# Works for any mod. NeoForge betas rename things, and then a jar that is already on CurseForge crashes. Needs Java 25.
set -euo pipefail
V=$1; shift; T=${TMPDIR:-/tmp}/neoforge-$V; mkdir -p "$T"; HERE=$(cd "$(dirname "$0")" && pwd)
[ -f "$T/run.sh" ] || { curl -sSfLo "$T/installer.jar" "https://maven.neoforged.net/releases/net/neoforged/neoforge/$V/neoforge-$V-installer.jar"; (cd "$T" && java -jar installer.jar --installServer >installer.txt); }
ASM=$(find "$T/libraries" -name 'asm-9*.jar' | head -1)
javac -cp "$ASM" -d "$T/check" "$HERE/RefCheck.java"
for jar in "$@"; do java -cp "$ASM:$T/check" RefCheck "$jar" -- $(find "$T/libraries/net/neoforged" "$T/libraries/net/minecraft" -name '*.jar'); done
