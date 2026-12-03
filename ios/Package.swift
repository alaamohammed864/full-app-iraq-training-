// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "IraqiEducationiOS",
    platforms: [
        .iOS(.v16),
        .macOS(.v13)
    ],
    products: [
        .library(
            name: "IraqiEduSharedClient",
            targets: ["IraqiEduSharedClient"]
        ),
        .library(
            name: "IraqiEduApp",
            targets: ["IraqiEduApp"]
        )
    ],
    targets: [
        .target(
            name: "IraqiEduSharedClient",
            path: "Sources/IraqiEduSharedClient"
        ),
        .target(
            name: "IraqiEduApp",
            dependencies: ["IraqiEduSharedClient"],
            path: "Sources/IraqiEduApp"
        )
    ]
)
