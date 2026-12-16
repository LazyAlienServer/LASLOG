#!/usr/bin/env bash
# Publish only a same-run candidate from a trusted tag job. Never replace a release or asset.
set -euo pipefail
version=$1
channel=$2
cd "$3"
tag="v$version"
[[ "$GITHUB_EVENT_NAME" == push && "$GITHUB_REF" == "refs/tags/$tag" ]]
[[ "$version" =~ ^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-rc\.(0|[1-9][0-9]*))?$ ]]
repo="repos/$GITHUB_REPOSITORY"
if [[ "$channel" == rc ]]; then
  [[ "$version" == *-rc.* ]]
  prerelease=true
else
  [[ "$channel" == stable && "$version" != *-rc.* ]]
  prerelease=false
  if ! environment=$(gh api "$repo/environments/production-release" | jq -er '
    select(.name == "production-release" and any(.protection_rules[];
      .type == "required_reviewers" and any(.reviewers[];
        (.type == "User" or .type == "Team") and (.reviewer.id | type) == "number")))
    | .id | select(type == "number")
  '); then
    echo '::error::Configure required reviewers on the production-release environment.'
    exit 1
  fi
  if ! gh api "$repo/actions/runs/$GITHUB_RUN_ID/approvals" | jq -e \
    --arg actor "$GITHUB_ACTOR" --arg trigger "$GITHUB_TRIGGERING_ACTOR" --argjson environment "$environment" '
      any(.[]; .state == "approved" and .user.type == "User" and (.user.login | length) > 0
        and (.user.login | ascii_downcase) != ($actor | ascii_downcase)
        and (.user.login | ascii_downcase) != ($trigger | ascii_downcase)
        and any(.environments[]; .id == $environment and .name == "production-release"))' >/dev/null; then
    echo '::error::Stable release requires recorded independent production-release approval.'
    exit 1
  fi
fi

jq -e --arg version "$version" --arg commit "$GITHUB_SHA" --arg run "$GITHUB_RUN_ID" '
  type == "object" and .component == "LASLOG" and .version == $version and .commit == $commit and .runId == $run
' release.json >/dev/null
payload=("laslog-$version.zip" "laslog-web-$version.zip" "laslog-$version.tar.gz" "laslog-$version.image-id" release.json)
# Compare the exact raw checksum file, not a manifest that could select other paths.
sha256sum -- "${payload[@]}" | cmp - SHA256SUMS
for file in "${payload[@]}" SHA256SUMS; do
  [[ -f "$file" && ! -L "$file" ]]
done

check_tag() {
  local object kind sha
  object=$(gh api "$repo/git/ref/tags/$tag" --jq .object)
  kind=$(jq -er .type <<<"$object")
  sha=$(jq -er .sha <<<"$object")
  while [[ "$kind" == tag ]]; do
    object=$(gh api "$repo/git/tags/$sha" --jq .object)
    kind=$(jq -er .type <<<"$object")
    sha=$(jq -er .sha <<<"$object")
  done
  [[ "$kind" == commit && "$sha" == "$GITHUB_SHA" ]]
}
check_tag
if ! gh api "$repo/releases?per_page=100" --paginate | jq -es --arg tag "$tag" \
    'all(.[][]; .tag_name != $tag)' >/dev/null; then
  echo '::error::Release lookup failed or a draft/published release already exists; not modifying it.'
  exit 1
fi
id=$(gh api "$repo/releases" -f "tag_name=$tag" -f "target_commitish=$GITHUB_SHA" -f "name=LASLOG $version" \
  -F draft=true -F "prerelease=$prerelease" -f make_latest=false \
  --jq '.id | tostring')
[[ "$id" =~ ^[0-9]+$ ]]
trap 'status=$?; if (( status )); then echo "::error::Release staging failed for draft $id. Inspect it; do not rerun over it."; fi' EXIT

# Upload to this draft ID, not a tag lookup; never delete or use a clobber flag.
for file in "${payload[@]}" SHA256SUMS; do
  curl --disable --fail-with-body --silent --show-error --proto '=https' --connect-timeout 15 --max-time 240 \
    -H "Authorization: Bearer $GH_TOKEN" -H 'Content-Type: application/octet-stream' \
    --data-binary "@$file" "https://uploads.github.com/$repo/releases/$id/assets?name=$file" >/dev/null
done
expected=$(sha256sum -- "${payload[@]}" SHA256SUMS | jq -Rn '
  [inputs | capture("^(?<digest>[0-9a-f]{64})  (?<name>.+)$") | .digest |= "sha256:" + .] | sort_by(.name)
')
gh api "$repo/releases/$id" | jq -e --arg tag "$tag" --argjson pre "$prerelease" --argjson assets "$expected" '
  .draft == true and .tag_name == $tag and .prerelease == $pre
  and ([.assets[] | select(.state == "uploaded") | {name, digest}] | sort_by(.name)) == $assets
  and (.assets | length) == ($assets | length)
' >/dev/null
check_tag
latest=true
if [[ "$prerelease" == true ]]; then latest=false; fi
gh api --method PATCH "$repo/releases/$id" -F draft=false -f "make_latest=$latest" | jq -e \
  --arg tag "$tag" --argjson pre "$prerelease" '.draft == false and .tag_name == $tag and .prerelease == $pre'
