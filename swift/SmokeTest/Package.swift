// swift-tools-version: 5.9
import PackageDescription

// The Swift smoke test: what a Swift caller of the XCFramework sees, through
// the same Obj-C bridge an app uses.
//
// It links a locally built XCFramework rather than the released one, because
// the point is to test a release *before* it exists. `swift/smoke-test.sh`
// builds the release XCFramework with Gradle and copies it to `Frameworks/`
// first; SwiftPM cannot build Kotlin, so running `swift test` here on its own
// fails with a missing binary target.
//
// Same shape as the root Package.swift — one binary target named `KtEcma262` —
// so `import KtEcma262` here means what it means to a consumer.
let package = Package(
  name: "KtEcma262SmokeTest",
  platforms: [.iOS(.v12), .macOS(.v11)],
  targets: [
    .binaryTarget(name: "KtEcma262", path: "Frameworks/KtEcma262.xcframework"),
    .testTarget(
      name: "KtEcma262SmokeTests",
      dependencies: ["KtEcma262"],
      // A `try` on a call that cannot throw is only a warning in Swift, and
      // that warning is exactly what a missing @Throws on the Kotlin side
      // looks like from here. As an error it fails the build instead of
      // passing quietly.
      swiftSettings: [.unsafeFlags(["-warnings-as-errors"])]
    ),
  ]
)
