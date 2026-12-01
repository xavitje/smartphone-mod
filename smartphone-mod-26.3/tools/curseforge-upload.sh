#!/usr/bin/env bash
# Uploads the built jars to CurseForge. Needs CF_TOKEN; RELEASE_TYPE = release|beta|alpha; DRY_RUN=1 only prints.
set -euo pipefail
PROJECT=1757662
VERSION=$(grep '^version=' gradle.properties | cut -d= -f2)
CHANGELOG="changelogs/$VERSION.md"
if [ "${CHECK_ONLY:-}" = true ]; then # token works and CurseForge knows every version name we send; uploads nothing
  versions=$(curl -sS --fail-with-body -H "X-Api-Token: $CF_TOKEN" https://minecraft.curseforge.com/api/game/versions)
  for n in 26.3 Fabric NeoForge Client Server; do
    echo "$versions" | jq -e --arg n "$n" 'any(.[]; .name == $n)' >/dev/null && echo "ok: $n" || { echo "unknown version name: $n"; exit 1; }
  done
  exit 0
fi
[ -f "$CHANGELOG" ] || { echo "Missing $CHANGELOG"; exit 1; }

upload() { # jar, loader, relations-json
  local jar=$1 loader=$2 relations=$3
  [ -f "$jar" ] || { echo "Missing $jar"; exit 1; }
  local meta
  meta=$(jq -n --rawfile log "$CHANGELOG" --arg name "Smartphone Plus $VERSION" --arg type "${RELEASE_TYPE:-release}" \
    --arg loader "$loader" --argjson rel "$relations" \
    '{changelog: $log, changelogType: "markdown", displayName: $name, releaseType: $type,
      gameVersionNames: ["26.3", $loader, "Client", "Server"], relations: {projects: $rel}}')
  echo "$jar: $meta" | head -c 400; echo
  [ "${DRY_RUN:-}" = 1 ] && return
  curl -sS --fail-with-body -H "X-Api-Token: $CF_TOKEN" --form-string "metadata=$meta" -F "file=@$jar" \
    "https://minecraft.curseforge.com/api/projects/$PROJECT/upload-file"
  echo
}

upload "build/libs/smartphone-$VERSION.jar" Fabric '[{"slug": "fabric-api", "type": "requiredDependency"}]'
