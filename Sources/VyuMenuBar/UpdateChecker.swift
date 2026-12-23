import AppKit
import Foundation
import Observation
import StreamProtocol
@preconcurrency import UserNotifications

/// Vyu.app's update check: asks GitHub's releases feed whether a newer Vyu is out, keeps what it
/// learned in the app's defaults, and says so through `offer` (the status menu's item and the main
/// window's sidebar line), `pane` (Settings › General) and one macOS notification per new version.
/// UpdatePolicy decides what every answer means; this class does the asking, the timing and the
/// notification. Foundation, AppKit, Observation and UserNotifications (and StreamProtocol's
/// VyuVersion), so it compiles on its own against a local fake feed, with no host.
///
/// When: automatic checks (the `automatic` switch, on by default) run `launchDelay` after `start()`
/// when one is due, then a period plus a random jitter after each answer, or `retry` after a check
/// that got no answer at all; a wake re-arms the timer (a check that fell due during sleep runs
/// `launchDelay` after it). Check Now runs at once, whatever the switch and the period; during an
/// automatic check it joins it. At most one request is in flight, one an hour while network errors
/// last, one a period otherwise, and never a retry of a 404, 403, 429 or 5xx before the next period.
///
/// What goes out: GET the feed with `User-Agent: Vyu/‹version›`, GitHub's Accept and API version
/// headers, `Accept-Language: en`, and If-None-Match with a stored ETag and release (URLSession adds
/// Host, Accept-Encoding and Connection); an ephemeral session with no cookies, no cache and no
/// credentials; redirects only to https://api.github.com/. Never a token, an identifier or anything
/// about the Mac or its devices. Errors are one log line and the pane's line, never an alert
/// (AppDelegate's modal-loop rule).
///
/// The notification: when a check finds a release this Mac has not been told of, Vyu asks macOS for
/// permission to notify — then and never at launch — and posts one notification, whose click opens
/// that release's page. A refusal costs nothing: the menu, the main window and Settings say it
/// anyway. A release found by an earlier run is not announced at the next launch; the next check
/// announces it. Never in a test host (`notifications` is off for the bare binary, which has no
/// bundle for UNUserNotificationCenter to answer about).
///
/// Main actor; the timers are run-loop timers that hop here with a Task.
@MainActor @Observable
final class UpdateChecker {
    /// Where and when it checks: GitHub and the plan's schedule, or a test's (DebugHooks).
    struct Configuration {
        /// The releases feed.
        var feed = UpdatePolicy.feed
        /// A feed on this Mac (`-VyuUpdateFeed`): any http or https release page counts, and test
        /// pattern mode checks.
        var testFeed = false
        /// This Vyu's version as written (CFBundleShortVersionString, or `-VyuUpdateVersion`); a
        /// build whose version does not parse ("dev") never checks.
        var running: String?
        /// `--synthetic`: no check without a test feed.
        var testPattern = false
        /// `-VyuUpdateNow 1`: one check right after `start()`, as Check Now.
        var checkAtStart = false
        /// Vyu.app itself: a macOS notification for each new version. Off everywhere else — the
        /// bare VyuMenuBar binary has no bundle identifier, and UNUserNotificationCenter raises
        /// for a process without one.
        var notifications = false
        var period = UpdatePolicy.period
        var retry = UpdatePolicy.retry
        var launchDelay = UpdatePolicy.launchDelay
        var jitter = UpdatePolicy.jitter
        var timeout = UpdatePolicy.requestTimeout
    }

    enum Phase: Equatable { case idle, checking }

    private(set) var phase = Phase.idle
    /// What the defaults keep (UpdatePolicy.Stored).
    private(set) var stored: UpdatePolicy.Stored
    /// This run's last Check Now result, until an automatic check that GitHub answers replaces it
    /// with what is known then (Vyu.app runs from login for weeks: a release out since Check Now
    /// must show), and how many Check Now results there were (VoiceOver hears each).
    private(set) var result: UpdatePolicy.Outcome?
    private(set) var resultCount = 0
    /// Automatic checks: HostSettings' `updateCheck`, set through `setAutomatic`.
    private(set) var automatic: Bool

    @ObservationIgnored let configuration: Configuration
    @ObservationIgnored private let running: VyuVersion?
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private let session: URLSession
    @ObservationIgnored private let notifier: UpdateNotifier?
    @ObservationIgnored private var started = false
    @ObservationIgnored private var inFlight = false
    /// A Check Now waits on the check in flight (it joined an automatic one, or started it).
    @ObservationIgnored private var manualPending = false
    @ObservationIgnored private var timer: Timer?
    /// After a check with no answer: the next automatic one, in memory only.
    @ObservationIgnored private var retryAt: Date?
    /// This period's jitter, drawn once per answer so a wake does not move the check.
    @ObservationIgnored private var jitter: TimeInterval

    init(configuration: Configuration, automatic: Bool, defaults: UserDefaults = .standard) {
        self.configuration = configuration
        self.automatic = automatic
        self.defaults = defaults
        running = configuration.running.flatMap { VyuVersion($0) }
        jitter = configuration.jitter > 0 ? .random(in: 0...configuration.jitter) : 0
        notifier = configuration.notifications ? UpdateNotifier(anyReleaseURL: configuration.testFeed) : nil
        let d = defaults
        stored = UpdatePolicy.Stored(
            lastCheck: d.object(forKey: UpdatePolicy.Stored.lastCheckKey) == nil ? nil
                : Date(timeIntervalSince1970: d.double(forKey: UpdatePolicy.Stored.lastCheckKey)),
            etag: d.string(forKey: UpdatePolicy.Stored.etagKey),
            latestTag: d.string(forKey: UpdatePolicy.Stored.tagKey),
            latestURL: d.string(forKey: UpdatePolicy.Stored.urlKey),
            notifiedTag: d.string(forKey: UpdatePolicy.Stored.notifiedKey))
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = configuration.timeout
        c.timeoutIntervalForResource = configuration.timeout
        c.httpCookieAcceptPolicy = .never
        c.httpShouldSetCookies = false
        c.httpCookieStorage = nil
        c.urlCache = nil
        c.urlCredentialStorage = nil
        c.requestCachePolicy = .reloadIgnoringLocalCacheData
        c.waitsForConnectivity = false
        // Accept-Language fixed: URLSession would otherwise send this Mac's preferred languages.
        // What else it adds (Host, Accept-Encoding, Connection) says nothing about the Mac.
        c.httpAdditionalHeaders = ["User-Agent": "Vyu/\(configuration.running ?? "unknown")",
                                   "Accept": "application/vnd.github+json",
                                   "X-GitHub-Api-Version": "2022-11-28",
                                   "Accept-Language": "en"]
        session = URLSession(configuration: c)
    }

    /// Whether this build can check at all: it has a version, and it is not in test pattern mode
    /// without a test feed.
    var canCheck: Bool { running != nil && !testPatternOnly }
    private var testPatternOnly: Bool { configuration.testPattern && !configuration.testFeed }

    /// The stored release, when it is newer than what runs.
    var offer: UpdatePolicy.Offer? {
        UpdatePolicy.offer(stored: stored, running: running, anyReleaseURL: configuration.testFeed)
    }

    /// Settings › General's line and buttons.
    var pane: UpdatePolicy.Pane {
        UpdatePolicy.pane(checking: phase == .checking, result: result, resultID: resultCount, offer: offer,
                          lastCheck: stored.lastCheck, hasVersion: running != nil, testPatternOnly: testPatternOnly,
                          time: Self.time, date: Self.date)
    }

    /// The running version as VyuVersion shows it ("0.7.1"), for the menu's subtitle.
    var runningVersion: VyuVersion? { running }

    static func time(_ d: Date) -> String { d.formatted(date: .omitted, time: .shortened) }
    static func date(_ d: Date) -> String { d.formatted(date: .abbreviated, time: .shortened) }

    // MARK: Starting and scheduling

    /// Once the host has started, or could not (a newer Vyu may be the fix): says what an earlier
    /// check found, runs `-VyuUpdateNow`'s check, and schedules the automatic ones.
    func start() {
        guard !started else { return }
        started = true
        if let offer { print("Update: Vyu \(offer.shown) is available (found by an earlier check).") }
        if configuration.checkAtStart {
            if testPatternOnly {
                print("VyuUpdateNow ignored: test pattern mode checks only a test feed (-VyuUpdateFeed).")
            } else if running == nil {
                print("VyuUpdateNow ignored: this build has no version number (-VyuUpdateVersion gives it one).")
            } else {
                checkNow()
            }
        }
        schedule()
    }

    /// The Automatic switch. On: scheduled by the rule (if due, `launchDelay` later). Off: nothing
    /// more is scheduled; a check in flight finishes, and what was found stays offered.
    func setAutomatic(_ on: Bool) {
        guard on != automatic else { return }
        automatic = on
        schedule()
    }

    /// The Mac woke: timers did not run while it slept, so the next check is worked out again.
    func systemDidWake() {
        schedule()
    }

    /// Arms the one timer for the next automatic check, or none.
    private func schedule() {
        timer?.invalidate()
        timer = nil
        guard started, automatic, canCheck, !inFlight else { return }
        let now = Date()
        let at = UpdatePolicy.nextCheck(lastCheck: stored.lastCheck, retryAt: retryAt, now: now, period: configuration.period,
                                        jitter: jitter, delay: configuration.launchDelay)
        let t = Timer(fire: at, interval: 0, repeats: false) { [weak self] _ in
            Task { @MainActor in self?.timerFired() }
        }
        t.tolerance = min(60, max(0.1, configuration.period / 1440))
        RunLoop.main.add(t, forMode: .common)
        timer = t
    }

    private func timerFired() {
        timer = nil
        guard started, automatic, canCheck, !inFlight else { return }
        run()
    }

    // MARK: Checking

    /// Check Now (and `-VyuUpdateNow`): at once, whatever the switch and the period; during a
    /// check it joins it, and that check's result is Check Now's.
    func checkNow() {
        guard canCheck else { return }
        manualPending = true
        if !inFlight { run() }
    }

    private func run() {
        inFlight = true
        phase = .checking
        timer?.invalidate()
        timer = nil
        var request = URLRequest(url: configuration.feed)
        if let etag = stored.etag, stored.latestTag != nil, stored.latestURL != nil {
            request.setValue(etag, forHTTPHeaderField: "If-None-Match")
        }
        Task { @MainActor [session] in
            let answer = await Self.fetch(request, session: session)
            self.finish(answer)
        }
    }

    private func finish(_ answer: UpdatePolicy.Answer) {
        let manual = manualPending
        manualPending = false
        inFlight = false
        phase = .idle
        guard let running else { return }
        let now = Date()
        let (outcome, next) = UpdatePolicy.interpret(answer, stored: stored, running: running, now: now,
                                                      anyReleaseURL: configuration.testFeed)
        if next != stored {
            stored = next
            save(next)
        }
        if let line = UpdatePolicy.logLine(outcome, manual: manual, running: configuration.running ?? "\(running)",
                                           retryIn: configuration.retry, time: Self.time) {
            print(line)
        }
        if manual {
            result = outcome
            resultCount += 1
        } else if outcome.answered {
            // GitHub answered an automatic check since Check Now: the pane goes back to what is
            // known now (the offer, or when it last checked) instead of an older result. A check
            // with no answer leaves it: nothing it learned is newer. VoiceOver hears Check Now's
            // results only (`resultCount`).
            result = nil
        }
        if outcome.answered {
            retryAt = nil
            jitter = configuration.jitter > 0 ? .random(in: 0...configuration.jitter) : 0
        } else {
            retryAt = now.addingTimeInterval(configuration.retry)
        }
        announceIfNeeded(running: running)
        schedule()
    }

    /// One macOS notification per new version (UpdatePolicy.toAnnounce): asked for as late as this,
    /// never at launch. The release counts as announced once macOS has taken the notification, so a
    /// person who allows notifications later is still told of a release found while they were off.
    private func announceIfNeeded(running: VyuVersion) {
        guard let notifier, let offer = UpdatePolicy.toAnnounce(stored: stored, offer: offer) else { return }
        notifier.announce(offer, running: running) { [weak self] shown in
            guard shown, let self, self.stored.notifiedTag != offer.tag else { return }
            self.stored.notifiedTag = offer.tag
            self.save(self.stored)
        }
    }

    private func save(_ s: UpdatePolicy.Stored) {
        func set(_ value: Any?, _ key: String) {
            if let value { defaults.set(value, forKey: key) } else { defaults.removeObject(forKey: key) }
        }
        set(s.lastCheck?.timeIntervalSince1970, UpdatePolicy.Stored.lastCheckKey)
        set(s.etag, UpdatePolicy.Stored.etagKey)
        set(s.latestTag, UpdatePolicy.Stored.tagKey)
        set(s.latestURL, UpdatePolicy.Stored.urlKey)
        set(s.notifiedTag, UpdatePolicy.Stored.notifiedKey)
    }

    /// One GET, as UpdatePolicy reads it: the status, at most `maxBody` of the body, the ETag and
    /// the rate limit's reset; a redirect other than to api.github.com refused; a URLError's code.
    /// Off the main actor: the body is read a byte at a time.
    nonisolated private static func fetch(_ request: URLRequest, session: URLSession) async -> UpdatePolicy.Answer {
        let guardian = RedirectGuard()
        do {
            let (bytes, response) = try await session.bytes(for: request, delegate: guardian)
            if let host = guardian.refusedHost { return .redirected(host: host) }
            guard let http = response as? HTTPURLResponse else { return .failed(code: 0, description: "not an HTTP answer") }
            if http.expectedContentLength > Int64(UpdatePolicy.maxBody) { return .tooLarge }
            var body = Data()
            for try await byte in bytes {
                body.append(byte)
                if body.count > UpdatePolicy.maxBody { return .tooLarge }
            }
            let reset = http.value(forHTTPHeaderField: "X-RateLimit-Reset").flatMap(Double.init).map { Date(timeIntervalSince1970: $0) }
            return .http(status: http.statusCode, body: body, etag: http.value(forHTTPHeaderField: "ETag"), rateLimitReset: reset)
        } catch let e as URLError {
            if let host = guardian.refusedHost { return .redirected(host: host) }
            return .failed(code: e.code.rawValue, description: e.localizedDescription)
        } catch {
            return .failed(code: 0, description: error.localizedDescription)
        }
    }
}

/// Follows a redirect only to https://api.github.com/ and remembers where any other one led.
private final class RedirectGuard: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    private let lock = NSLock()
    private var refused: String?

    var refusedHost: String? {
        lock.lock(); defer { lock.unlock() }
        return refused
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        if let url = request.url, UpdatePolicy.redirectAllowed(url) {
            completionHandler(request)
            return
        }
        lock.lock()
        refused = request.url?.host ?? "an address without a host"
        lock.unlock()
        completionHandler(nil)
    }
}

/// The macOS notification for a new version: one per release, asked for only when there is one to
/// announce, and a click opens its page on GitHub. Vyu.app only (UNUserNotificationCenter wants a
/// bundle). What the person allowed is macOS's to remember; Vyu keeps nothing but the tag it has
/// announced. A notification carries the release's URL, which is read through
/// `UpdatePolicy.releasePage` again when it is clicked, so nothing but a release page is ever
/// opened from one.
@MainActor
final class UpdateNotifier: NSObject, UNUserNotificationCenterDelegate {
    /// Where the release's URL rides in the notification, read again through UpdatePolicy at the click.
    nonisolated private static let urlKey = "releaseURL"

    private let anyReleaseURL: Bool
    /// Asked for at the first release to announce, never at launch; kept so later releases cost no
    /// second request.
    private var allowed: Bool?
    /// The release being announced now: macOS answers the permission request on its own time, and
    /// a second check meanwhile must not post the same notification twice.
    private var announcing: String?

    init(anyReleaseURL: Bool) {
        self.anyReleaseURL = anyReleaseURL
        super.init()
        UNUserNotificationCenter.current().delegate = self
    }

    /// Asks macOS to show one notification for `offer`, then calls `done(true)` once it has taken
    /// it. A refusal, or an error, is one log line and `done(false)`: the menu, the main window and
    /// Settings tell of the release anyway.
    func announce(_ offer: UpdatePolicy.Offer, running: VyuVersion, done: @escaping @MainActor (Bool) -> Void) {
        if allowed == false || announcing == offer.tag { done(false); return }
        announcing = offer.tag
        let center = UNUserNotificationCenter.current()
        center.requestAuthorization(options: [.alert]) { [weak self] granted, error in
            Task { @MainActor in
                guard let self else { return }
                self.allowed = granted
                guard granted else {
                    self.announcing = nil
                    print("Update: macOS didn’t allow Vyu to show a notification"
                          + (error.map { " (\(withoutFullStop($0.localizedDescription)))" } ?? "")
                          + "; Vyu \(offer.shown) shows in the menu and in Settings.")
                    done(false)
                    return
                }
                self.post(offer, running: running, center: center, done: done)
            }
        }
    }

    private func post(_ offer: UpdatePolicy.Offer, running: VyuVersion, center: UNUserNotificationCenter,
                      done: @escaping @MainActor (Bool) -> Void) {
        let words = UpdatePolicy.notification(offer, running: running)
        let content = UNMutableNotificationContent()
        content.title = words.title
        content.body = words.body
        content.userInfo = [Self.urlKey: offer.url.absoluteString]
        // No trigger: shown as soon as macOS takes it. The identifier is the release's, so a second
        // notification for one version would replace the first rather than pile up.
        let request = UNNotificationRequest(identifier: "update-\(offer.tag)", content: content, trigger: nil)
        center.add(request) { [weak self] error in
            Task { @MainActor in
                self?.announcing = nil
                if let error {
                    print("Update: the notification for Vyu \(offer.shown) couldn’t be shown (\(withoutFullStop(error.localizedDescription))).")
                    done(false)
                } else {
                    print("Update: a notification says Vyu \(offer.shown) is available.")
                    done(true)
                }
            }
        }
    }

    // MARK: UNUserNotificationCenterDelegate

    /// Shown even while Vyu is the active app (it has no window of its own to say it in).
    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                            withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([.banner, .list])
    }

    /// A click opens the release's page in the browser. The URL is read again through the same rule
    /// that let it be stored, so a notification cannot send anyone elsewhere.
    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                            withCompletionHandler completionHandler: @escaping () -> Void) {
        let text = response.notification.request.content.userInfo[Self.urlKey] as? String
        let any = anyReleaseURL
        Task { @MainActor in
            if let text, let url = UpdatePolicy.releasePage(text, anyReleaseURL: any) {
                NSWorkspace.shared.open(url)      // the browser; no modal loop
            }
            completionHandler()
        }
    }
}
