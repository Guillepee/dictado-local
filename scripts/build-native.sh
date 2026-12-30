#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p native-deps
if [[ ! -d native-deps/tinyasr/.git ]]; then
  git clone --filter=blob:none --no-checkout https://github.com/dkaraush/tinyasr.git native-deps/tinyasr
fi
cd native-deps/tinyasr
git checkout --detach c2e03f26442ab2e4b9e14c3919a85eede2f86d84
cargo ndk -t arm64-v8a -p 26 -- build --release --features c-api
