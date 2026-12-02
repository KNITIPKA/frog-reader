#!/bin/sh
# Invoked by Gradle from rust/ so .cargo/config.toml is applied.
set -eu

cargo_command=$1
output_directory=$2
target_directory=$3
abi_list=${4:-arm64-v8a,armeabi-v7a,x86,x86_64}
case "$cargo_command" in
    */*) PATH="$(dirname "$cargo_command"):$PATH"; export PATH ;;
esac
expected_version='cargo-ndk 4.1.2'
actual_version=$("$cargo_command" ndk --version)
if [ "$actual_version" != "$expected_version" ]; then
    printf 'Expected %s, got %s. Install: cargo install cargo-ndk --version 4.1.2 --locked\n' \
        "$expected_version" "$actual_version" >&2
    exit 1
fi

# Clear stale ABI subdirectories when switching -PabiFilter between builds.
rm -rf "$output_directory"
mkdir -p "$output_directory"

set --
old_ifs=$IFS
IFS=,
for abi in $abi_list; do
    case "$abi" in
        arm64-v8a|armeabi-v7a|x86|x86_64)
            set -- "$@" --target "$abi"
            ;;
        *)
            printf 'Unsupported Android ABI target: %s\n' "$abi" >&2
            exit 1
            ;;
    esac
done
IFS=$old_ifs
if [ "$#" -eq 0 ]; then
    printf 'No Android ABI targets specified\n' >&2
    exit 1
fi

exec "$cargo_command" ndk --platform 28 \
    "$@" \
    --output-dir "$output_directory" \
    build --release --locked --workspace --target-dir "$target_directory"
