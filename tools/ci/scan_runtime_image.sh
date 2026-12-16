#!/usr/bin/env bash
# Update the version and Linux amd64 checksum together from the official Trivy release.
set -euo pipefail
image_id=$(<"$1")
report=$2
exec 3>&1 > "$report/scanner.log" 2>&1
trap 'status=$?; printf "exit=%s\n" "$status" > "$report/status.txt"; cat "$report/scanner.log" >&3' EXIT
version=0.69.3
expected=1816b632dfe529869c740c0913e36bd1629cb7688bd5634f4a858c1d57c88b75
asset="trivy_${version}_Linux-64bit.tar.gz"
scanner=$(mktemp -d)
curl --disable --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
  --connect-timeout 15 --max-time 180 --output "$scanner/$asset" \
  "https://github.com/aquasecurity/trivy/releases/download/v$version/$asset"
printf '%s  %s\n' "$expected" "$scanner/$asset" | sha256sum --strict --check -
tar -xzf "$scanner/$asset" -C "$scanner" trivy
printf 'Trivy v%s: scanning %s\n' "$version" "$image_id"
# Do not fall back to a registry or scan a repository checkout. Ignore no findings.
"$scanner/trivy" image --image-src docker --scanners vuln --severity HIGH,CRITICAL \
  --ignorefile /dev/null --timeout 12m --format json --output "$report/trivy.json" --exit-code 10 "$image_id"
