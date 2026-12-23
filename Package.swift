// swift-tools-version:5.9
import PackageDescription

let package = Package(
    name: "Vyu",
    platforms: [.macOS(.v14), .iOS(.v17)],
    products: [
        .library(name: "StreamProtocol", targets: ["StreamProtocol"]),
        // The CLI's product name: `swift run -c release VyuHost …`, .build/release/VyuHost.
        .executable(name: "VyuHost", targets: ["VyuHostCLI"]),
        // Vyu.app's executable. Scripts/make-app.sh wraps it into the bundle and signs it.
        .executable(name: "VyuMenuBar", targets: ["VyuMenuBar"]),
        // No product for VyuHostCore: the iOS project links this package and must never see it.
    ],
    targets: [
        .target(name: "StreamProtocol"),
        // The Mac host itself (capture, encode, network, input, virtual display), shared by the CLI
        // and the menu bar app; they reach it through `package` access. VirtualDisplayProbe
        // symlinks to ../VyuHost/VirtualDisplay.swift.
        .target(name: "VyuHostCore", dependencies: ["StreamProtocol"], path: "Sources/VyuHost"),
        // The command-line host: flags, the run loop, the Terminal permission hint.
        .executableTarget(name: "VyuHostCLI", dependencies: ["VyuHostCore", "StreamProtocol"]),
        // Vyu.app's client: view and control another Mac. Shared/ holds symlinks to the iOS app's session
        // code, compiled here as it is; Mac/ has the AppKit side. No product: the iOS project links this
        // package for StreamProtocol and must never see it.
        .target(name: "VyuClient", dependencies: ["StreamProtocol"], path: "Sources/VyuClient"),
        // The menu bar app: status item, Settings and Log windows (AppKit lifecycle, SwiftUI panes).
        .executableTarget(name: "VyuMenuBar", dependencies: ["VyuHostCore", "StreamProtocol", "VyuClient"]),
        // Milestone 3 spike: virtual display + window move + capture. Its VirtualDisplay.swift
        // is a symlink to the host's copy. Not shipped.
        .executableTarget(name: "CaptureProbe"),
        .executableTarget(name: "VirtualDisplayProbe"),
    ]
)
