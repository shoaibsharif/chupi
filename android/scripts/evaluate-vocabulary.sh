#!/usr/bin/env bash
set -euo pipefail
unset CHUPI_EVAL_FILE CHUPI_EVAL_LUNA_LIMIT
report=vocabulary
if [[ "${1:-}" == "--luna" ]]; then
    if [[ $# != 3 || ! "$2" =~ ^([1-9]|[1-4][0-9]|50)$ ]]; then
        echo "Usage: $0 --luna ROW_LIMIT replay.json (1 to 50 rows)" >&2
        exit 2
    fi
    : "${OPENAI_API_KEY:?Live cleanup needs an OpenAI API key}"
    export CHUPI_EVAL_LUNA_LIMIT="$2"
    shift 2
    report=vocabulary-luna
elif (( $# > 1 )); then
    echo "Usage: $0 [replay.json]" >&2
    exit 2
elif (( $# )); then
    report=vocabulary-replay
fi
if (( $# )); then
    [[ -f "$1" ]] || { echo "Replay file not found" >&2; exit 2; }
    export CHUPI_EVAL_FILE="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
fi
cd "$(dirname "$0")/.."
./gradlew :app:testDebugUnitTest --tests '*VocabularyEvaluationTest' --rerun
cat "app/build/reports/$report.json"
