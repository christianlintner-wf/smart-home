// swift-tools-version:5.10
import PackageDescription

let package = Package(
    name: "SmartHomeKit",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [
        .library(name: "SmartHomeKit", targets: ["SmartHomeKit"]),
    ],
    targets: [
        .target(name: "SmartHomeKit"),
        .testTarget(name: "SmartHomeKitTests", dependencies: ["SmartHomeKit"]),
    ]
)
