import Foundation
import Network
import Security
import StreamProtocol

/// The impure half of the Discovered tab's second source: it runs Tailscale's own CLI, read-only, and asks
/// each Mac it names whether it runs Sill. Every rule it follows is TailnetDiscovery's, which is pure and
/// checked on its own (Tests/checks/tailnet-discovery); what is here is the process, the probe and the
/// clock. Main thread.
///
/// What it never does: it never runs `tailscale up`, `down`, `set`, `login` or `logout`, only
/// `status --json`, in a process with a scrubbed environment and a bound of its own; and a probe never
/// pairs, never sends a Sill message and never sends a certificate of this Mac's, because its TLS verify
/// block reads the application protocol the Mac answered with and then refuses the handshake
/// (measured on a loopback Sill door, 2026-12-22: the block sees `sill/1` with the Mac's 312-byte leaf
/// certificate 13 ms in, and the connection ends at `.waiting(-9808)` with nothing written).
///
/// It is quiet in every test path (`allowed`): a run with no pane of Macs, a test run whose windows stay
/// off every display, the bare binary told not to browse, and the previews.
@MainActor
package final class TailnetScan: ObservableObject {
    @Published package private(set) var state = TailnetDiscovery.State.off
    /// The peers that answered Sill's door at the last scan. The cards are made from these and the rows
    /// the pane draws now (TailnetDiscovery.cards), so a card goes as soon as Bonjour lists its Mac.
    @Published package private(set) var answered: [TailnetDiscovery.Peer] = []

    /// A test run (MacViewer.quiet): nothing is run and nothing is probed.
    package var quiet: @MainActor () -> Bool = { false }

    /// The switch's value (DiscoverySources.tailnetKey), as the view last set it.
    private var on = true
    private var scanning = false
    private var lastScan: Date?

    package init() {}

    /// The switch, at the pane's first draw and at each change. On: a scan now. Off: nothing is run, and
    /// whatever the last scan found goes.
    package func set(on: Bool) {
        guard on != self.on else { return }
        self.on = on
        if on {
            scan(force: true)
        } else {
            state = .off
            answered = []
            ClientHost.log("Tailnet: looking on the Tailscale network is off.")
        }
    }

    /// The Discovered tab appeared: a scan when the last one is older than `rescanAfter`, never on a timer.
    package func look() { scan(force: false) }

    /// Refresh, in the Discovered tab: a scan now.
    package func refresh() { scan(force: true) }

    private func scan(force: Bool) {
        guard on else { state = .off; answered = []; return }
        guard allowed, !scanning else { return }
        if !force, let last = lastScan, Date().timeIntervalSince(last) < TailnetDiscovery.rescanAfter { return }
        scanning = true
        state = .looking
        Task { await run() }
    }

    private func run() async {
        defer { scanning = false; lastScan = Date() }
        let read = await Self.readStatus()
        // The switch can go off at any await here, and `set(on:)` has said so: nothing it left behind is
        // taken back.
        guard on else { return }
        switch read {
        case .failure(let why):
            unready(why)
        case .success(let status):
            if let why = TailnetDiscovery.unready(status) { unready(why); return }
            let peers = TailnetDiscovery.toProbe(status)
            let found = peers.isEmpty ? [] : await Self.probe(peers)
            guard on else { return }
            answered = found
            state = .listed(macs: found.count, of: peers.count)
            ClientHost.log("Tailnet: \(TailnetDiscovery.line(state))")
        }
    }

    private func unready(_ why: TailnetDiscovery.Unready) {
        state = .unready(why)
        answered = []
        ClientHost.log("Tailnet: \(TailnetDiscovery.line(.unready(why)))")
    }

    /// Whether this run may run the CLI and probe at all. Nothing of either happens in Sill.app run with
    /// `--synthetic` (no pane of Macs), in a test run (MacViewer.quiet: its windows stay off every
    /// display), in the bare binary told not to browse, or while the previews render, which exit before a
    /// window is ever drawn but are named here so the rule is in one place.
    private var allowed: Bool {
        guard ClientHost.facts.viewerOffered, !quiet() else { return false }
        if UserDefaults.standard.string(forKey: "SillRenderPreviews").map({ !$0.isEmpty }) == true { return false }
        #if DEBUG
        // -SillViewerNoBrowse keeps a test run off the network; -SillTailnetStatus is the one way back in,
        // and then the CLI is never run either (its canned answer stands in for it).
        if ClientHost.facts.testHooks && UserDefaults.standard.bool(forKey: "SillViewerNoBrowse")
            && !Self.cannedStatus { return false }
        #endif
        return true
    }

    #if DEBUG
    /// TEST ONLY: `-SillTailnetStatus <path>` is set in a run that takes test hooks.
    static var cannedStatus: Bool {
        ClientHost.facts.testHooks && UserDefaults.standard.string(forKey: "SillTailnetStatus")?.isEmpty == false
    }
    #endif

    // MARK: Tailscale's own status

    /// `tailscale status --json` from the first of `cliPaths` that is there, read-only, in a process with
    /// a scrubbed environment, 4 s, then SIGTERM and SIGKILL a second later.
    private nonisolated static func readStatus() async -> Result<TailnetDiscovery.Status, TailnetDiscovery.Unready> {
        #if DEBUG
        // TEST ONLY (-SillTailnetStatus <path>, the bare binary): canned JSON in place of the CLI, so a
        // loopback run covers the live path on a Mac with no tailnet. Sill.app itself ignores it.
        if await MainActor.run(body: { cannedStatus }),
           let path = UserDefaults.standard.string(forKey: "SillTailnetStatus") {
            guard let data = FileManager.default.contents(atPath: (path as NSString).expandingTildeInPath) else {
                return .failure(.unreadable("-SillTailnetStatus names no file this build can read"))
            }
            return TailnetDiscovery.status(json: data)
        }
        #endif
        guard let cli = TailnetDiscovery.cliPaths.first(where: { FileManager.default.isExecutableFile(atPath: $0) }) else {
            return .failure(.noTailscale)
        }
        switch await runTool(cli, ["status", "--json"], timeout: 4) {
        case .failure(let why): return .failure(why)
        case .success(let data): return TailnetDiscovery.status(json: data)
        }
    }

    /// One read-only run of `path`, its whole stdout. On its own queue, so no thread of the pool waits on
    /// a process; an answer that never comes is ended.
    private nonisolated static func runTool(_ path: String, _ args: [String],
                                            timeout: TimeInterval) async -> Result<Data, TailnetDiscovery.Unready> {
        await withCheckedContinuation { cont in
            let queue = DispatchQueue(label: "sill.tailnet.cli")
            queue.async {
                let p = Process()
                p.executableURL = URL(fileURLWithPath: path)
                p.arguments = args
                // Nothing of the person's environment: this run reads a status and nothing else. TERM is
                // how the app in /Applications tells a run from a terminal from a launch by the Finder:
                // without it, it ignores the subcommand and answers "The Tailscale GUI failed to start:
                // Cannot run Tailscale GUI. Another instance is already running." (measured, 2026-12-22,
                // Tailscale 1.106.4). The CLI in /usr/local/bin takes it either way.
                p.environment = ["PATH": "/usr/bin:/bin:/usr/sbin:/sbin", "TERM": "dumb"]
                let out = Pipe()
                p.standardOutput = out
                p.standardError = FileHandle.nullDevice
                p.standardInput = FileHandle.nullDevice
                do {
                    try p.run()
                } catch {
                    cont.resume(returning: .failure(.unreadable("Tailscale’s own tool would not run")))
                    return
                }
                let killer = DispatchQueue(label: "sill.tailnet.cli.bound")
                killer.asyncAfter(deadline: .now() + timeout) {
                    guard p.isRunning else { return }
                    p.terminate()
                    killer.asyncAfter(deadline: .now() + 1) { if p.isRunning { kill(p.processIdentifier, SIGKILL) } }
                }
                // To the end first, then the exit: a read after `waitUntilExit` would deadlock on an
                // answer bigger than the pipe's buffer, and this one ends when the process does.
                let data = out.fileHandleForReading.readDataToEndOfFile()
                p.waitUntilExit()
                guard p.terminationStatus == 0 else {
                    cont.resume(returning: .failure(.unreadable("Tailscale’s own tool answered nothing (status \(p.terminationStatus))")))
                    return
                }
                cont.resume(returning: .success(data))
            }
        }
    }

    // MARK: Who runs Sill

    /// Asks each peer whether it runs Sill, `probesAtOnce` at a time, and gives up on the ones it has not
    /// reached by `scanTimeout`. In the peers' own order.
    private nonisolated static func probe(_ peers: [TailnetDiscovery.Peer]) async -> [TailnetDiscovery.Peer] {
        let deadline = Date().addingTimeInterval(TailnetDiscovery.scanTimeout)
        var found: [Int] = []
        await withTaskGroup(of: (Int, Bool).self) { group in
            var next = 0
            func ask(_ i: Int) {
                let peer = peers[i]
                group.addTask {
                    guard let address = TailnetDiscovery.address(peer) else { return (i, false) }
                    let left = deadline.timeIntervalSinceNow
                    let wait = min(TailnetDiscovery.probeTimeout, left)
                    guard wait > 0 else { return (i, false) }
                    return (i, await answersAsSill(address: address, port: TailnetDiscovery.doorPort, timeout: wait))
                }
            }
            while next < peers.count && next < TailnetDiscovery.probesAtOnce { ask(next); next += 1 }
            while let (i, ok) = await group.next() {
                if ok { found.append(i) }
                if next < peers.count {
                    // Past the scan's own bound: the rest are not asked at all.
                    if Date() < deadline { ask(next) }
                    next += 1
                }
            }
        }
        return found.sorted().map { peers[$0] }
    }

    /// Whether `address` answers Sill's remote door: a TLS 1.3 handshake that offers Sill's own two
    /// application protocols (RemoteTLS.serverALPNs) and no identity, whose verify block reads the one the
    /// Mac chose and then refuses, so the handshake never completes. A Mac running Sill answers `sill/1`;
    /// a TLS server that is not Sill's answers none, and a port with nothing or no TLS behind it never
    /// reaches the block at all.
    private nonisolated static func answersAsSill(address: String, port: UInt16, timeout: TimeInterval) async -> Bool {
        await withCheckedContinuation { cont in
            let queue = DispatchQueue(label: "sill.tailnet.probe")
            let seen = ALPNSeen()
            let tls = NWProtocolTLS.Options()
            let sp = tls.securityProtocolOptions
            sec_protocol_options_set_min_tls_protocol_version(sp, .TLSv13)
            sec_protocol_options_set_max_tls_protocol_version(sp, .TLSv13)
            sec_protocol_options_set_tls_tickets_enabled(sp, false)
            sec_protocol_options_set_tls_resumption_enabled(sp, false)
            for alpn in RemoteTLS.serverALPNs { sec_protocol_options_add_tls_application_protocol(sp, alpn) }
            sec_protocol_options_set_tls_server_name(sp, RemoteTLS.serverName)
            sec_protocol_options_set_verify_block(sp, { metadata, _, complete in
                seen.alpn = RemoteTLS.negotiatedALPN(metadata)
                // Never true: this is a question, not a session. Nothing of this Mac's is sent.
                complete(false)
            }, queue)
            let tcp = NWProtocolTCP.Options()
            tcp.noDelay = true
            tcp.connectionTimeout = max(1, Int(timeout.rounded(.up)))
            let connection = NWConnection(host: NWEndpoint.Host(address),
                                          port: NWEndpoint.Port(rawValue: port) ?? 7455,
                                          using: NWParameters(tls: tls, tcp: tcp))
            let finish: @Sendable () -> Void = {
                guard seen.take() else { return }
                connection.cancel()
                cont.resume(returning: RemoteTLS.serverALPNs.contains(seen.alpn ?? ""))
            }
            connection.stateUpdateHandler = { state in
                switch state {
                case .waiting, .failed, .cancelled, .ready: queue.async(execute: finish)
                case .setup, .preparing: break
                @unknown default: queue.async(execute: finish)
                }
            }
            connection.start(queue: queue)
            queue.asyncAfter(deadline: .now() + timeout, execute: finish)
        }
    }

    /// What one probe's verify block saw, and whether its answer has been given: every path to the answer
    /// runs on the probe's own queue, so one `final class` is all the holding it needs.
    private final class ALPNSeen: @unchecked Sendable {
        var alpn: String?
        private var answered = false
        /// True exactly once.
        func take() -> Bool {
            if answered { return false }
            answered = true
            return true
        }
    }
}
