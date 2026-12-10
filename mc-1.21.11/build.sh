#!/bin/sh
cd "$(dirname "$0")" && ./gradlew build && mkdir -p output && cp build/libs/*[!s].jar output/ 2>/dev/null; ls output
