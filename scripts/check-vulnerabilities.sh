#!/bin/sh
# Asks osv.dev about the exact version of every dependency, including indirect ones.
# Needs curl and jq. Exits with 1 if any version has a known vulnerability.
set -eu
cd "$(dirname "$0")/.."

./mvnw -q -B dependency:list -DincludeScope=runtime -DoutputFile=target/dependencies.txt

# Lines look like: "   group:artifact:jar:version:scope -- module name"
sed -nE 's/^ +([^: ]+):([^: ]+):jar:(.*:)?([^: ]+):(compile|runtime).*/\1:\2 \4/p' target/dependencies.txt |
  jq -nR '{queries: [inputs | split(" ") | {package: {ecosystem: "Maven", name: .[0]}, version: .[1]}]}' \
    > target/osv-query.json

total=$(jq '.queries | length' target/osv-query.json)
if [ "$total" -eq 0 ]; then
  echo "No dependencies found, so nothing was checked." >&2
  exit 1
fi

curl -fsS --retry 3 --data @target/osv-query.json https://api.osv.dev/v1/querybatch > target/osv-answer.json

found=$(jq -r --slurpfile query target/osv-query.json '
  .results | to_entries[] | select(.value.vulns) |
  ($query[0].queries[.key] | "\(.package.name) \(.version)") + ": " + ([.value.vulns[].id] | join(", "))
' target/osv-answer.json)

if [ -n "$found" ]; then
  printf 'Known vulnerabilities:\n%s\n' "$found"
  exit 1
fi
echo "No known vulnerabilities in $total dependencies."
