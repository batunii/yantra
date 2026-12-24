// swift-tools-version: 5.9
import PackageDescription

// The portable core of Yantra: the file format, the ordering, the clock, the merge rules.
// No UIKit, no SwiftUI, no persistence — every extension (widgets, share, intents) links this,
// and every behaviour here is pinned by the golden files in ../../conformance, which the
// Android app writes and checks on its own CI.
var dependencies: [Package.Dependency] = []
var coreDependencies: [Target.Dependency] = []
var systemTargets: [Target] = []
// Linux has no CryptoKit and no zlib module. Apple hosts see none of this.
#if os(Linux)
dependencies.append(.package(url: "https://github.com/apple/swift-crypto.git", from: "3.0.0"))
coreDependencies += [.product(name: "Crypto", package: "swift-crypto"), "CZlib"]
systemTargets.append(.systemLibrary(name: "CZlib"))
#endif

let package = Package(
    name: "YantraCore",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [.library(name: "YantraCore", targets: ["YantraCore"])],
    dependencies: dependencies,
    targets: systemTargets + [
        .target(name: "YantraCore", dependencies: coreDependencies),
        .testTarget(name: "YantraCoreTests", dependencies: ["YantraCore"]),
    ]
)
