#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
if ! command -v java >/dev/null 2>&1; then echo "JDK 17+ requis. Configurez JAVA_HOME ou le SDK IntelliJ."; exit 1; fi
./mvnw -q -DskipTests package
exec java -Dfile.encoding=UTF-8 -jar target/goutte-enquete-1.0.0.jar "$@"
