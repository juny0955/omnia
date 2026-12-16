#!/bin/sh
set -eu
script=$(cd "$(dirname "$0")/.." && pwd)/install.sh
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' 0
mkdir -p "$tmp/bin" "$tmp/release" "$tmp/package" "$tmp/install"
case "$(uname -s):$(uname -m)" in
  Darwin:arm64) asset=omnia-macos-aarch64.tar.gz ;;
  Linux:x86_64) asset=omnia-linux-x86_64.tar.gz ;;
  Linux:aarch64|Linux:arm64) asset=omnia-linux-aarch64.tar.gz ;;
  *) echo 'Unsupported test platform' >&2; exit 1 ;;
esac
cat > "$tmp/bin/curl" <<'MOCK'
#!/bin/sh
case "$2" in https://github.com/juny0955/omnia/releases/*) ;; *) exit 1;; esac
cp "$FAKE_RELEASE/${2##*/}" "$4"
MOCK
chmod +x "$tmp/bin/curl"
export FAKE_RELEASE="$tmp/release" OMNIA_INSTALL_DIR="$tmp/install" PATH="$tmp/bin:$PATH"
unset OMNIA_VERSION
make_release() {
  printf '%s\n' "$1" > "$tmp/package/omnia"
  tar -czf "$tmp/release/$asset" -C "$tmp/package" omnia
  (cd "$tmp/release" && if command -v sha256sum >/dev/null 2>&1; then sha256sum "$asset"; else shasum -a 256 "$asset"; fi) > "$tmp/release/SHA256SUMS"
}
make_release first
sh "$script"
[ "$(cat "$tmp/install/omnia")" = first ]
make_release second
sh "$script"
[ "$(cat "$tmp/install/omnia")" = second ]
printf '%064d  %s\n' 0 "$asset" > "$tmp/release/SHA256SUMS"
if sh "$script"; then echo 'Expected checksum failure' >&2; exit 1; fi
[ "$(cat "$tmp/install/omnia")" = second ]
printf 'missing\n' > "$tmp/release/SHA256SUMS"
if sh "$script"; then echo 'Expected missing checksum failure' >&2; exit 1; fi
[ "$(cat "$tmp/install/omnia")" = second ]
echo 'Unix installer tests passed'
