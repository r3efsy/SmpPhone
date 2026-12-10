#!/bin/sh
cd "$(dirname "$0")" && mkdir -p output
for v in 26.2 26.3; do ./gradlew clean build -Pmc=$v || exit 1; cp build/libs/SmpPhone-*+$v.jar output/; done
ls output
