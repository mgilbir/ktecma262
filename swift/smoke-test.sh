#!/usr/bin/env bash
# Builds the release XCFramework and runs the Swift smoke test against it.
#
#   swift/smoke-test.sh
#
# CI and the release workflow both run this, so "the Swift gate" is one
# definition. It needs macOS with Xcode: the Apple targets cannot be compiled
# anywhere else, and neither can the Swift side.
#
# Three checks, in the order a consumer would trip over them:
#
#   1. The XCFramework holds every slice Package.swift promises. A framework
#      missing its macOS slice still builds; a consumer's `swift build` on a
#      Mac then fails with "no such module".
#   2. Package.swift parses. It is only ever resolved by consumers, so nothing
#      else here would notice it breaking.
#   3. The smoke test, compiled and run against the release XCFramework — the
#      binary that ships, not a debug build of it.
set -euo pipefail
cd "$(dirname "$0")/.."

if ! command -v swift >/dev/null 2>&1; then
  echo "swift not found: this needs Xcode, and only runs on macOS." >&2
  exit 1
fi
swift --version

./gradlew assembleKtEcma262ReleaseXCFramework

xcframework=build/XCFrameworks/release/KtEcma262.xcframework
test -d "$xcframework" || { echo "no XCFramework at $xcframework" >&2; exit 1; }

python3 - "$xcframework/Info.plist" <<'PY'
import plistlib, sys
libraries = plistlib.load(open(sys.argv[1], "rb"))["AvailableLibraries"]
have = {
    (lib["SupportedPlatform"], lib.get("SupportedPlatformVariant", "device"), tuple(lib["SupportedArchitectures"]))
    for lib in libraries
}
want = {("ios", "device", ("arm64",)), ("ios", "simulator", ("arm64",)), ("macos", "device", ("arm64",))}
print("slices:", sorted(have))
if have != want:
    raise SystemExit(f"XCFramework slices {sorted(have)} differ from {sorted(want)}, which Package.swift promises")
PY

swift package dump-package > /dev/null
echo "Package.swift parses."

cd swift/SmokeTest
# A fresh copy and a clean build every time. SwiftPM does not notice a binary
# target changing underneath it, so a stale build would test old headers and
# pass. The package is small enough that this costs seconds.
rm -rf Frameworks .build
mkdir Frameworks
cp -R "../../$xcframework" Frameworks/
swift test
