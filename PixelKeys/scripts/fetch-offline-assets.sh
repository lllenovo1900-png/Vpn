#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
assets=app/src/main/assets
mkdir -p "$assets/voice" "$assets/words" "$assets/licenses"
fetch() { curl --fail --location --retry 4 --connect-timeout 20 --max-time 240 "$1" -o "$2"; }
fetch https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip "$assets/voice/ru.zip"
fetch https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip "$assets/voice/en.zip"
unzip -tq "$assets/voice/ru.zip"
unzip -tq "$assets/voice/en.zip"
for lang in ru en; do
  fetch "https://raw.githubusercontent.com/hermitdave/FrequencyWords/525f9b560de45753a5ea01069454e72e9aa541c6/content/2018/$lang/${lang}_50k.txt" "$assets/words/$lang.txt"
  test "$(wc -l < "$assets/words/$lang.txt")" -ge 49000
done
fetch https://www.apache.org/licenses/LICENSE-2.0.txt "$assets/licenses/Apache-2.0.txt"
fetch https://creativecommons.org/licenses/by-sa/4.0/legalcode.txt "$assets/licenses/CC-BY-SA-4.0.txt"
cat > "$assets/licenses/ATTRIBUTION.txt" <<'TXT'
Vosk Android 0.3.75 and models vosk-model-small-ru-0.22 / vosk-model-small-en-us-0.15:
Alpha Cephei, https://alphacephei.com/vosk/models — Apache-2.0.
JNA 5.18.1 — Apache-2.0 or LGPL-2.1, https://github.com/java-native-access/jna
Word frequency data: FrequencyWords, Hermit Dave, derived from OpenSubtitles 2018,
https://github.com/hermitdave/FrequencyWords/tree/525f9b560de45753a5ea01069454e72e9aa541c6
CC BY-SA 4.0, original 50k lists included unmodified. https://creativecommons.org/licenses/by-sa/4.0/
TXT
sha256sum "$assets"/voice/*.zip "$assets"/words/*.txt

# CPU-optimized multilingual Whisper, bundled at build time.
fetch https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base-q5_1.bin "$assets/voice/whisper-base-q5_1.bin"
test "$(wc -c < "$assets/voice/whisper-base-q5_1.bin")" -gt 40000000
mkdir -p app/src/main/cpp/whisper
fetch https://github.com/ggml-org/whisper.cpp/archive/refs/tags/v1.7.6.tar.gz /tmp/pixel-whisper-src.tar.gz
tar -xzf /tmp/pixel-whisper-src.tar.gz --strip-components=1 -C app/src/main/cpp/whisper
cp app/src/main/cpp/whisper/LICENSE "$assets/licenses/whisper-MIT.txt"
printf '\nWhisper.cpp v1.7.6 / OpenAI Whisper base multilingual q5_1, MIT license.\nhttps://github.com/ggml-org/whisper.cpp\nhttps://huggingface.co/ggerganov/whisper.cpp\n' >> "$assets/licenses/ATTRIBUTION.txt"
sha256sum "$assets/voice/whisper-base-q5_1.bin"
