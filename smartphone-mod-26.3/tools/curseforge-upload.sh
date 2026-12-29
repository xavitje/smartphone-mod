#!/usr/bin/env bash
# Uploads the built jars to CurseForge. Needs CF_TOKEN; RELEASE_TYPE = release|beta|alpha; DRY_RUN=1 only prints.
set -euo pipefail
PROJECT=1757662
VERSION=$(grep '^version=' gradle.properties | cut -d= -f2)
MC=$(grep '^curseforge_versions=' gradle.properties | cut -d= -f2) # tested Minecraft versions, comma separated
CHANGELOG="changelogs/$VERSION.md"
CF_TOKEN=$(printf %s "${CF_TOKEN:-}" | tr -d '[:space:]"') # a pasted secret often carries a newline or quotes
echo "token: ${#CF_TOKEN} characters"
if [ "${CHECK_ONLY:-}" = true ]; then # token works and CurseForge knows every version name we send; uploads nothing
  # print only the error code: CurseForge echoes the token in its error text and these logs can be public
  versions=$(curl -sS -H "X-Api-Token: $CF_TOKEN" https://minecraft.curseforge.com/api/game/versions)
  echo "$versions" | jq -e 'type == "array"' >/dev/null || { echo "CurseForge error: $(echo "$versions" | jq -r '.errorCode? // "?"')"; exit 1; }
  for n in ${MC//,/ } Fabric NeoForge Client Server; do
    echo "$versions" | jq -e --arg n "$n" 'any(.[]; .name == $n)' >/dev/null && echo "ok: $n" || { echo "unknown version name: $n"; exit 1; }
  done
  exit 0
fi
[ -f "$CHANGELOG" ] || { echo "Missing $CHANGELOG"; exit 1; }

upload() { # jar, loader, relations-json
  local jar=$1 loader=$2 relations=$3
  [ -z "${ONLY:-}" ] || [ "$ONLY" = all ] || [ "$ONLY" = "$loader" ] || { echo "skipping $loader"; return; }
  [ -f "$jar" ] || { echo "Missing $jar"; exit 1; }
  local meta
  meta=$(jq -n --rawfile log "$CHANGELOG" --arg name "Smartphone Plus $VERSION ($loader)" --arg type "${RELEASE_TYPE:-release}" \
    --arg loader "$loader" --arg mc "$MC" --argjson rel "$relations" \
    '{changelog: $log, changelogType: "markdown", displayName: $name, releaseType: $type,
      gameVersionNames: (($mc | split(",")) + [$loader, "Client", "Server"])}
      + (if ($rel | length) > 0 then {relations: {projects: $rel}} else {} end)') # CurseForge refuses an empty list
  echo "$jar: $meta" | head -c 400; echo
  [ "${DRY_RUN:-}" = 1 ] && return
  local out
  out=$(curl -sS -H "X-Api-Token: $CF_TOKEN" --form-string "metadata=$meta" -F "file=@$jar" \
    "https://minecraft.curseforge.com/api/projects/$PROJECT/upload-file")
  echo "$out" | jq -e '.id' >/dev/null || { echo "Upload failed: $(echo "$out" | jq -r '"\(.errorCode?) \(.errorMessage? // "" | sub("Token provided: .*"; ""))"')"; exit 1; }
  echo "uploaded, file id $(echo "$out" | jq -r .id)"
}

upload "fabric/build/libs/smartphone-fabric-$VERSION.jar" Fabric '[{"slug": "fabric-api", "type": "requiredDependency"}]'
upload "neoforge/build/libs/smartphone-neoforge-$VERSION.jar" NeoForge '[]'
