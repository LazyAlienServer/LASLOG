#!/usr/bin/env bash
# Pin the scanner and check GitHub's SHA-256 for its exact official release asset.
set -euo pipefail
image_id=$(<"$1")
report=$2
exec 3>&1 > "$report/scanner.log" 2>&1
trap 'status=$?; printf "exit=%s\n" "$status" > "$report/status.txt"; cat "$report/scanner.log" >&3' EXIT
version=0.69.3
asset="trivy_${version}_Linux-64bit.tar.gz"
release="https://api.github.com/repos/aquasecurity/trivy/releases/tags/v$version"
scanner=$(mktemp -d)
fetch() {
  curl --disable --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
    --connect-timeout 15 --max-time 180 "$@"
}
expected=$(gh api "$release" | jq -er --arg asset "$asset" --arg version "v$version" '
  select(.tag_name == $version) | [.assets[] | select(.name == $asset)] | select(length == 1)
  | .[0].digest | select(type == "string" and test("^sha256:[0-9a-f]{64}$")) | ltrimstr("sha256:")')
fetch --output "$scanner/$asset" "https://github.com/aquasecurity/trivy/releases/download/v$version/$asset"
printf '%s  %s\n' "$expected" "$scanner/$asset" | sha256sum --strict --check -
tar -xzf "$scanner/$asset" -C "$scanner" trivy
printf 'Trivy v%s: scanning %s\n' "$version" "$image_id"
# Do not fall back to a registry or scan a repository checkout. Ignore no findings.
"$scanner/trivy" image --image-src docker --scanners vuln --severity HIGH,CRITICAL \
  --ignorefile /dev/null --timeout 12m --format json --output "$report/trivy.json" --exit-code 10 "$image_id"
