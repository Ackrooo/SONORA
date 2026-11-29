#!/bin/sh
# Runs both self-tests with a plain JDK (no Gradle, no Minecraft needed).
#  1) CoreSelfTest: config, LRC parsing, sync clock, PKCE, token encryption, lyric cache, and a full auth/poll/lyrics/sync
#     run against LOCAL FAKE Spotify + LRCLIB servers.
#  2) RenderSmokeTest: drives the renderer and control panel through hand-written Minecraft API stubs.
set -e
cd "$(dirname "$0")/.."
OUT=$(mktemp -d)
find src/main/java dev-tests -name '*.java' > "$OUT/files.txt"
javac -d "$OUT" @"$OUT/files.txt"
java -cp "$OUT" dev.sonora.spotify.CoreSelfTest
java -cp "$OUT" dev.sonora.RenderSmokeTest
