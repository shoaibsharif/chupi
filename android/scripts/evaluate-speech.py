#!/usr/bin/env python3
"""Generate synthetic audio on macOS and replay TinyASR outputs through the JVM harness."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile

root = Path(__file__).resolve().parents[1]
assets = root / "app/src/androidTest/assets"
cases = json.loads((assets / "vocabulary-speech.json").read_text())
generated = []
try:
    with tempfile.TemporaryDirectory() as directory:
        audio = Path(directory) / "sample.aiff"
        for index, row in enumerate(cases):
            output = assets / f"vocab-{index}.raw"
            if output.exists():
                raise FileExistsError(output)
            subprocess.run(["say", "-v", row["voice"], "-r", str(row["rate"]), "-o", audio,
                            row.get("spoken", row["expected"])], check=True)
            generated.append(output)
            subprocess.run(["ffmpeg", "-nostdin", "-loglevel", "error", "-i", audio,
                            "-ar", "16000", "-ac", "1", "-f", "s16le", output], check=True)
    subprocess.run(["./gradlew", ":app:connectedDebugAndroidTest",
                    "-Pandroid.testInstrumentationRunnerArguments.class=sh.shoaib.chupi.DictionarySpeechTest#vocabularyReplay",
                    *sys.argv[1:]], cwd=root, check=True)
finally:
    for file in generated:
        file.unlink(missing_ok=True)

logs = root / "app/build/outputs/androidTest-results/connected/debug"
files = list(logs.glob("*/logcat-*.DictionarySpeechTest-vocabularyReplay.txt"))
if len(files) != 1:
    sys.exit("Expected one device log. Select a single emulator with ANDROID_SERIAL.")
results = []
for line in files[0].read_text().splitlines():
    if "ChupiVocabulary" in line and "{" in line:
        results.append(json.loads(line[line.index("{"):]))
if [r["index"] for r in results] != list(range(len(cases))):
    sys.exit("Missing or duplicate speech results in the Gradle test log.")
report = root / "app/build/reports/synthetic-speech.json"
report.parent.mkdir(parents=True, exist_ok=True)
report.write_text(json.dumps({"examples": results}, ensure_ascii=False, indent=2))
subprocess.run([root / "scripts/evaluate-vocabulary.sh", report], check=True)
