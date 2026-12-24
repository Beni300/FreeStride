// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "FreeStrideCore",
    // macOS only so that `swift test` runs without a simulator
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [
        .library(name: "FreeStrideCore", targets: ["FreeStrideCore"]),
    ],
    targets: [
        .target(name: "FreeStrideCore"),
        .testTarget(name: "FreeStrideCoreTests", dependencies: ["FreeStrideCore"]),
    ]
)
