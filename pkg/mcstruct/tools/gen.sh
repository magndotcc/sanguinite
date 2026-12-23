#!/bin/sh
# Writes structures.dat from vanilla's server classes: gen.sh OUT
set -eu
. "$(dirname "$0")/java-env.sh"
case $1 in /*) out=$1 ;; *) out=$PWD/$1 ;; esac
mkdir -p "$(dirname "$out")"
compile GenStruct
cd "$work"
exec "$java" -Xmx1g -cp "$work:$cp" GenStruct "$out"
