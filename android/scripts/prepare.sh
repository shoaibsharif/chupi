#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export PATH="$HOME/.cargo/bin:$PATH"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
ndk="$ANDROID_HOME/ndk/27.1.12297006"
target=aarch64-linux-android
repo=.work/tinyasr
rev=c2e03f26442ab2e4b9e14c3919a85eede2f86d84
out=app/src/main/jniLibs/arm64-v8a
assets=app/src/main/assets/models
mkdir -p "$out" .work
if [[ ! -d "$repo/.git" ]]; then
    git clone -q --filter=blob:none --no-checkout --depth=1 https://github.com/dkaraush/tinyasr.git "$repo"
fi
(
    cd "$repo"
    git sparse-checkout set src include
    git cat-file -e "$rev^{commit}" 2>/dev/null || git fetch --filter=blob:none --depth=1 origin "$rev"
    git checkout --quiet --detach "$rev"
    rustup target add "$target"
    # This pinned, dependency-free crate does not ship a lockfile.
    if [[ ! -f Cargo.lock ]]; then
        cargo generate-lockfile --offline
    fi
    cargo build --locked --release --target "$target" --features c-api
)
compiler=("$ndk"/toolchains/llvm/prebuilt/*/bin/aarch64-linux-android33-clang++)
"${compiler[0]}" -shared -fPIC -O3 -std=c++17 -I"$repo/include" app/src/main/cpp/native.cpp \
    "$repo/target/$target/release/libtinyasr.a" -o "$out/libchupi.so" \
    -static-libstdc++ -ldl -lm -llog -landroid -Wl,-z,max-page-size=16384 \
    -Wl,--strip-all -Wl,--no-undefined -Wl,--exclude-libs,ALL
../shared/models/fetch.sh "$assets"
