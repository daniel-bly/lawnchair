#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
javac -d "$scratch" \
  lawnchair/src/app/lawnchair/allapps/suggestions/RecentAppRanking.java \
  tests/local/RecentAppRankingTest.java
java -cp "$scratch" app.lawnchair.allapps.suggestions.RecentAppRankingTest
