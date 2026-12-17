#!/bin/sh
set -eu
case "$(uname -s):$(uname -m)" in
  Darwin:arm64) asset=omnia-macos-aarch64.tar.gz ;;
  Linux:x86_64) asset=omnia-linux-x86_64.tar.gz ;;
  Linux:aarch64|Linux:arm64) asset=omnia-linux-aarch64.tar.gz ;;
  *) echo 'Unsupported operating system or architecture' >&2; exit 1 ;;
esac
base=https://github.com/juny0955/omnia/releases
if [ -n "${OMNIA_VERSION:-}" ]; then
  case "$OMNIA_VERSION" in *[!A-Za-z0-9._-]*|'') echo 'Invalid tag' >&2; exit 1;; esac
  base="$base/download/$OMNIA_VERSION"
else
  base="$base/latest/download"
fi
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' 0
curl -fsSL "$base/$asset" -o "$tmp/$asset"
curl -fsSL "$base/SHA256SUMS" -o "$tmp/SHA256SUMS"
expected=$(awk -v name="$asset" '$2 == name {print $1}' "$tmp/SHA256SUMS")
case "$expected" in *[!0-9a-fA-F]*|'') echo 'Missing or invalid checksum' >&2; exit 1;; esac
[ "${#expected}" -eq 64 ] || { echo 'Invalid checksum' >&2; exit 1; }
if command -v sha256sum >/dev/null 2>&1; then actual=$(sha256sum "$tmp/$asset"); else actual=$(shasum -a 256 "$tmp/$asset"); fi
actual=${actual%% *}
[ "$actual" = "$expected" ] || { echo 'Checksum mismatch' >&2; exit 1; }
tar -xzf "$tmp/$asset" -C "$tmp" omnia
install_dir=${OMNIA_INSTALL_DIR:-"$HOME/.local/bin"}
mkdir -p "$install_dir"
staged=$(mktemp "$install_dir/.omnia.XXXXXXXX")
trap 'rm -rf "$tmp"; rm -f "$staged"' 0
install -m 755 "$tmp/omnia" "$staged"
mv -f "$staged" "$install_dir/omnia"
printf 'Installed %s/omnia\n' "$install_dir"
case ":$PATH:" in *":$install_dir:"*) ;; *) printf 'Add %s to your PATH.\n' "$install_dir";; esac
printf 'Run omnia login <server-url> to log in and sync.\n'
