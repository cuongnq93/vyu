import Foundation

/// Where Vyu sends people outside the app. Vyu has no website of its own: the repository is the
/// download, the help and the place to report a problem, so one address serves all three.
enum VyuLinks {
    /// The project. Its path is what the connect screen prints.
    static let site = URL(string: "https://github.com/cuongnq93/vyu")!
    /// Where the free Vyu for Mac is downloaded (the connect screen's footer).
    static let download = site.appending(path: "releases/latest")
    /// Help, and how to reach the developer, which guideline 1.5 wants inside the app as well as
    /// behind App Store Connect's Support URL (the connect screen's footer).
    static let support = site.appending(path: "issues")
    /// The site as a person types it, without the scheme.
    static let siteName = "github.com/cuongnq93/vyu"

    /// Vyu's App Store page, https://apps.apple.com/app/id‹Apple ID›: the link under a Mac's update
    /// notice (a goodbye "update"). Vyu has no App Store record yet, so the placeholder stays and no
    /// link shows (the update notice's own words say what to do). release-ios.sh only warns about it.
    static let appStoreText = "APP_STORE_URL_PLACEHOLDER"

    /// An https URL from `appStoreText`, else nil. DEBUG: `-VyuAppStoreURL <url>` replaces it.
    static var appStore: URL? {
        #if DEBUG
        if let override = UserDefaults.standard.string(forKey: "VyuAppStoreURL"), let url = https(override) { return url }
        #endif
        return https(appStoreText)
    }

    private static func https(_ text: String) -> URL? {
        guard let url = URL(string: text), url.scheme == "https", let host = url.host, !host.isEmpty else { return nil }
        return url
    }
}
