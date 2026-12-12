#!/usr/bin/env bash
set -euo pipefail

: "${NAHHASIO_NATIVE_ROOT:?Select the native dependency installation directory}"
source_url=https://github.com/arvidn/libtorrent/releases/download/v2.0.12/libtorrent-rasterbar-2.0.12.tar.gz
source_sha=25b898d02e02e43ee9a8ea5480c20007f129091b5754d0283f94e4d51d11a19e

task_source=$(mktemp -d)
trap 'rm -rf "$task_source"' EXIT
curl --fail --location --retry 3 --proto '=https' --proto-redir '=https' \
  "$source_url" --output "$task_source/libtorrent.tar.gz"
printf '%s  %s\n' "$source_sha" "$task_source/libtorrent.tar.gz" | sha256sum --check --status
tar -xzf "$task_source/libtorrent.tar.gz" -C "$task_source" --strip-components=1
cmake -S "$task_source" -B "$task_source/build" -G Ninja \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_INSTALL_PREFIX="$NAHHASIO_NATIVE_ROOT" \
  -DCMAKE_INSTALL_LIBDIR=lib \
  -DBUILD_SHARED_LIBS=ON \
  -DCMAKE_CXX_STANDARD=17 \
  -DBoost_NO_BOOST_CMAKE=ON \
  -Dbuild_tests=OFF -Dbuild_examples=OFF -Dpython-bindings=OFF
cmake --build "$task_source/build" --parallel 2
cmake --install "$task_source/build"
