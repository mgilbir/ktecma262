// swift-tools-version: 5.9
import PackageDescription

// ktecma262 for Swift Package Manager.
//
//   .package(url: "https://github.com/mgilbir/ktecma262", from: "<version>")
//
// The library is Kotlin/Native compiled to an XCFramework, so it arrives as a
// binary: SwiftPM cannot build Kotlin. `import KtEcma262` gives the same API as
// the Kotlin one, through the Obj-C bridge; README.md#swift covers what that
// looks like from Swift.
//
// The version and checksum below are written by .github/workflows/release.yml
// *before* it tags, so this manifest at tag vX.Y.Z names the binary of that same
// release. That ordering is why the workflow creates the tag rather than being
// triggered by one: a checksum cannot be known until the artifact exists, and a
// consumer should pin one tag for Gradle and the same tag for Swift.
//
// Until the first release that carries an XCFramework, these are placeholders
// and the package does not resolve.
//
// swift/SmokeTest/Package.swift is the other half: the same binary target, built
// locally, which is what CI tests before a release exists.
let version = "0.0.0"
let checksum = "0000000000000000000000000000000000000000000000000000000000000000"

let package = Package(
  name: "KtEcma262",
  platforms: [.iOS(.v12), .macOS(.v11)],
  products: [
    .library(name: "KtEcma262", targets: ["KtEcma262"])
  ],
  targets: [
    .binaryTarget(
      name: "KtEcma262",
      url:
        "https://github.com/mgilbir/ktecma262/releases/download/v\(version)/KtEcma262-\(version).xcframework.zip",
      checksum: checksum
    )
  ]
)
