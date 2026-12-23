// tailnet-discovery: the Discovered tab's second source, the Macs on this Mac's own Tailscale network.
// What `tailscale status --json` says as this build reads it, which peers are worth probing, where each is
// dialled, which of the ones that answered belong on the tab beside the Bonjour rows, and the tab's one
// line. Compiled with TailnetDiscovery, ConnectRows and PasswordCopy as one module (../module.py).
import Foundation
var fails = 0, passes = 0
func check(_ name: String, _ ok: Bool) { if ok { passes += 1; print("ok   \(name)") } else { fails += 1; print("FAIL \(name)") }; fflush(stdout) }
typealias T = TailnetDiscovery

// MARK: Reading the CLI

let real = """
{
  "Version": "1.80.0",
  "BackendState": "Running",
  "Self": {"ID": "nSelf", "HostName": "this-mac", "DNSName": "this-mac.tail1234.ts.net.", "OS": "macOS",
           "Online": true, "TailscaleIPs": ["100.64.0.1", "fd7a:115c:a1e0::1"]},
  "Peer": {
    "nodekey:bbb": {"ID": "nB", "HostName": "mac-mini", "DNSName": "mac-mini.tail1234.ts.net.", "OS": "macOS",
                    "Online": true, "TailscaleIPs": ["100.64.0.3", "fd7a:115c:a1e0::3"]},
    "nodekey:aaa": {"ID": "nA", "HostName": "alexs-macbook-pro", "DNSName": "alexs-macbook-pro.tail1234.ts.net.",
                    "OS": "macOS", "Online": true, "TailscaleIPs": ["100.64.0.2"]},
    "nodekey:ccc": {"ID": "nC", "HostName": "phone", "DNSName": "phone.tail1234.ts.net.", "OS": "iOS",
                    "Online": true, "TailscaleIPs": ["100.64.0.4"]},
    "nodekey:ddd": {"ID": "nD", "HostName": "studio", "DNSName": "studio.tail1234.ts.net.", "OS": "macOS",
                    "Online": false, "TailscaleIPs": ["100.64.0.5"]},
    "nodekey:eee": {"ID": "nE", "HostName": "nowhere", "DNSName": "", "OS": "macOS", "Online": true,
                    "TailscaleIPs": []},
    "nodekey:fff": {"ID": "nF", "HostName": "v6only", "DNSName": "v6only.tail1234.ts.net.", "OS": "macOS",
                    "Online": true, "TailscaleIPs": ["fd7a:115c:a1e0::6"]},
    "nodekey:ggg": {"ID": "nG", "HostName": "byname", "DNSName": "byname.tail1234.ts.net.", "OS": "macOS",
                    "Online": true, "TailscaleIPs": []},
    "nodekey:hhh": {"ID": "nQuiet", "HostName": "quiet", "DNSName": "quiet.tail1234.ts.net.", "OS": "macOS",
                    "TailscaleIPs": ["100.64.0.11"]},
    "nodekey:iii": {"ID": "nSelf", "HostName": "this-mac", "DNSName": "this-mac.tail1234.ts.net.", "OS": "macOS",
                    "Online": true, "TailscaleIPs": ["100.64.0.1"]},
    "nodekey:jjj": {"ID": "nTieB", "HostName": "twins", "DNSName": "twins.tail1234.ts.net.", "OS": "macOS",
                    "Online": true, "TailscaleIPs": ["100.64.0.13"]},
    "nodekey:kkk": {"ID": "nTieA", "HostName": "twins", "DNSName": "twins.tail1234.ts.net.", "OS": "macOS",
                    "Online": true, "TailscaleIPs": ["100.64.0.12"]}
  }
}
"""
guard case .success(let status) = T.status(json: Data(real.utf8)) else {
    print("FAIL the real shape reads"); exit(1)
}
check("the backend and this Mac's own ID", status.backend == "Running" && status.selfID == "nSelf")
check("every peer the CLI listed", status.peers.count == 11)
check("a peer with no Online field is not online", status.peers.first { $0.id == "nQuiet" }?.online == false)
let mini = status.peers.first { $0.id == "nB" }!
check("a peer's fields", mini.name == "mac-mini" && mini.os == "macOS" && mini.online
      && mini.addresses == ["100.64.0.3", "fd7a:115c:a1e0::3"])
check("the DNS name's trailing dot is dropped", mini.dnsName == "mac-mini.tail1234.ts.net")
check("Running is ready", T.unready(status) == nil)

func unready(_ json: String) -> T.Unready? {
    if case .failure(let u) = T.status(json: Data(json.utf8)) { return u }
    if case .success(let s) = T.status(json: Data(json.utf8)) { return T.unready(s) }
    return nil
}
check("stopped", unready(#"{"BackendState": "Stopped"}"#) == .stopped)
check("needs login", unready(#"{"BackendState": "NeedsLogin"}"#) == .needsLogin)
check("no state asks for a sign-in", unready(#"{"BackendState": "NoState"}"#) == .needsLogin)
check("a backend this build does not know", unready(#"{"BackendState": "Zork"}"#) == .unreadable("Tailscale says Zork"))
check("not JSON", unready("not json at all") == .unreadable("it is not JSON this build can read"))
check("JSON that is not an object", unready("[1, 2, 3]") == .unreadable("it is not JSON this build can read"))
check("no BackendState", unready(#"{"Version": "1.80.0"}"#) == .unreadable("it has no BackendState"))
check("nothing at all", unready("") == .unreadable("it is not JSON this build can read"))
if case .success(let s) = T.status(json: Data(#"{"BackendState": "Running"}"#.utf8)) {
    check("Running with no Self and no Peer", s.peers.isEmpty && s.selfID == nil)
} else { check("Running with no Self and no Peer", false) }
if case .success(let s) = T.status(json: Data(#"{"BackendState": "Running", "Peer": {"k": {"HostName": "x"}}}"#.utf8)) {
    check("a peer with no ID is left out", s.peers.isEmpty)
} else { check("a peer with no ID is left out", false) }

// MARK: Who to ask, and where

let probe = T.toProbe(status)
check("only online Macs with an address, by name",
      probe.map(\.name) == ["alexs-macbook-pro", "byname", "mac-mini", "twins", "twins", "v6only"])
check("this Mac itself is never probed, listed among the peers or not", !probe.contains { $0.id == "nSelf" })
check("two peers of one name go by their ids", probe.filter { $0.name == "twins" }.map(\.id) == ["nTieA", "nTieB"])
check("the limit holds", T.toProbe(status, limit: 2).map(\.name) == ["alexs-macbook-pro", "byname"])
check("a limit of 0 asks nobody", T.toProbe(status, limit: 0).isEmpty)
check("a limit below 0 asks nobody", T.toProbe(status, limit: -3).isEmpty)
check("IPv4 first", T.address(mini) == "100.64.0.3")
check("IPv6 when there is no IPv4", T.address(status.peers.first { $0.id == "nF" }!) == "fd7a:115c:a1e0::6")
check("the DNS name when there is no address", T.address(status.peers.first { $0.id == "nG" }!) == "byname.tail1234.ts.net")
check("no address at all", T.address(status.peers.first { $0.id == "nE" }!) == nil)
check("a Linux box is never probed", T.toProbe(T.Status(backend: "Running", peers: [
    T.Peer(id: "n1", name: "server", os: "linux", addresses: ["100.64.0.9"])])).isEmpty)
check("the OS is read whatever its case", T.toProbe(T.Status(backend: "Running", peers: [
    T.Peer(id: "n1", name: "m", os: "MacOS", addresses: ["100.64.0.9"])])).count == 1)
check("the door is 7455", T.doorPort == 7455)
check("the CLI is looked for in the app first", T.cliPaths.first == "/Applications/Tailscale.app/Contents/MacOS/Tailscale"
      && T.cliPaths.count == 3 && T.cliPaths.contains("/usr/local/bin/tailscale") && T.cliPaths.contains("/opt/homebrew/bin/tailscale"))

// MARK: The cards

let now = Date(timeIntervalSince1970: 1_800_000_000)
let saved = [
    ConnectRows.Saved(macID: "M1", name: "Mac Mini", form: "mini", lastConnected: now.addingTimeInterval(-7200)),
    ConnectRows.Saved(macID: "M2", name: "Alex’s MacBook Pro", form: "laptop", lastConnected: nil),
]
let groups = ConnectRows.rows(found: [
    ConnectRows.Found(id: "network:mini", name: "Mac Mini", remote: false, macID: "M1", savedByName: nil,
                      word: .method, route: "Wi\u{2011}Fi", takesPassword: true),
], saved: saved, own: nil, now: now)
let rows = groups.mine + groups.network
check("the rows are the listed Mac and the absent one", rows.count == 2
      && rows.contains { $0.name == "Alex’s MacBook Pro" && $0.kind == .absent })

// Answered in an order that is neither by name nor by id, so the cards' own order is the rule's.
let answered = [
    T.Peer(id: "nH", name: "Studio-M2", dnsName: "studio-m2.tail1234.ts.net", addresses: ["100.64.0.7"]),
    status.peers.first { $0.id == "nTieB" }!,   // twins, the later id
    status.peers.first { $0.id == "nB" }!,      // mac-mini: listed on Bonjour as "Mac Mini"
    status.peers.first { $0.id == "nTieA" }!,   // twins, the earlier id
    status.peers.first { $0.id == "nA" }!,      // alexs-macbook-pro: saved, listed nowhere
]
let cards = T.cards(answered: answered, rows: rows)
check("a Mac listed nowhere keeps its tailnet card", cards.contains { $0.name == "alexs-macbook-pro" })
check("a Mac the pane already shows has no second card", !cards.contains { $0.name == "mac-mini" })
check("a Mac on neither list gets a card", cards.contains { $0.name == "Studio-M2" })
check("by name", cards.map(\.name) == ["alexs-macbook-pro", "Studio-M2", "twins", "twins"])
check("ties by id", cards.filter { $0.name == "twins" }.map(\.id) == ["tailnet:nTieA", "tailnet:nTieB"])
// Known: two names that differ in more than punctuation are two Macs here, so a Mac called "Mac mini
// (Office)" on Bonjour and "mac-mini" on the tailnet shows twice. Nothing in either name says otherwise.
let differently = ConnectRows.rows(found: [
    ConnectRows.Found(id: "network:office", name: "Mac mini (Office)", remote: false, macID: nil, savedByName: nil,
                      word: .notPaired, route: "Wi\u{2011}Fi", takesPassword: true),
], saved: [], own: nil, now: now)
check("names that differ in more than punctuation are two Macs",
      T.cards(answered: [mini], rows: differently.mine + differently.network).map(\.name) == ["mac-mini"])
let studio = cards.first { $0.name == "Studio-M2" }!
check("a card's id, address and line", studio.id == "tailnet:nH" && studio.address == "100.64.0.7"
      && studio.subtitle == "Tailscale · 100.64.0.7")
check("a peer with no address gets no card",
      T.cards(answered: [status.peers.first { $0.id == "nE" }!], rows: []).isEmpty)
check("a nameless peer is named by its MagicDNS label",
      T.cards(answered: [T.Peer(id: "nI", name: "", dnsName: "ghost.tail1234.ts.net", addresses: ["100.64.0.8"])],
              rows: []).first?.name == "ghost")
check("a nameless peer with no MagicDNS name is named by its address",
      T.cards(answered: [T.Peer(id: "nJ", name: "", dnsName: "", addresses: ["100.64.0.9"])],
              rows: []).first?.name == "100.64.0.9")
// A Mac whose Bonjour name and Tailscale HostName differ only in punctuation and case is one Mac.
let bonjour = ConnectRows.rows(found: [
    ConnectRows.Found(id: "network:mbp", name: "Alex’s MacBook Pro", remote: false, macID: nil, savedByName: nil,
                      word: .notPaired, route: "Wi\u{2011}Fi", takesPassword: true),
], saved: [], own: nil, now: now)
check("the folded name finds the same Mac",
      T.cards(answered: [status.peers.first { $0.id == "nA" }!], rows: bonjour.mine + bonjour.network).isEmpty)
check("the MagicDNS label finds it too",
      T.cards(answered: [T.Peer(id: "nK", name: "a-name-nobody-knows", dnsName: "alexs-macbook-pro.tail1234.ts.net",
                                addresses: ["100.64.0.10"])],
              rows: bonjour.mine + bonjour.network).isEmpty)
check("fold", T.fold("Alex’s MacBook Pro") == "alexsmacbookpro" && T.fold("alexs-macbook-pro") == "alexsmacbookpro"
      && T.fold("Mac mini (Office)") == "macminioffice")

// MARK: The words

check("off", T.line(.off) == "Looking on your Tailscale network is off.")
check("no Tailscale", T.line(.unready(.noTailscale)) == "Tailscale isn’t installed on this Mac.")
check("stopped's line", T.line(.unready(.stopped)) == "Tailscale isn’t running.")
check("needs login's line", T.line(.unready(.needsLogin)) == "Sign in to Tailscale to see the Macs on it.")
check("unreadable's line", T.line(.unready(.unreadable("it has no BackendState")))
      == "Couldn’t read Tailscale’s status: it has no BackendState.")
check("looking", T.line(.looking) == "Looking for Macs on your Tailscale network\u{2026}")
check("nobody to ask", T.line(.listed(macs: 0, of: 0)) == "No other Mac on your Tailscale network.")
check("asked, none answered", T.line(.listed(macs: 0, of: 3)) == "None of the 3 Macs on your Tailscale network answered Vyu.")
check("one of one", T.line(.listed(macs: 1, of: 1)) == "1 of 1 Mac on your Tailscale network runs Vyu.")
check("two of five", T.line(.listed(macs: 2, of: 5)) == "2 of 5 Macs on your Tailscale network run Vyu.")
check("every line ends in a full stop or an ellipsis", [T.State.off, .unready(.noTailscale), .unready(.stopped),
                                                        .unready(.needsLogin), .unready(.unreadable("x")), .looking,
                                                        .listed(macs: 0, of: 0), .listed(macs: 0, of: 2),
                                                        .listed(macs: 1, of: 2)]
      .allSatisfy { T.line($0).hasSuffix(".") || T.line($0).hasSuffix("\u{2026}") })

check("the empty tab with both sources on",
      T.emptyDiscovered(localNetwork: true, tailnet: true)
      == (title: "Looking for Macs", text: "Macs running Vyu on this network or your Tailscale network show here."))
check("the empty tab promises no source that is off",
      !T.emptyDiscovered(localNetwork: false, tailnet: true).text.contains("this network")
      && !T.emptyDiscovered(localNetwork: true, tailnet: false).text.contains("Tailscale"))
check("the empty tab with both off says it looks nowhere",
      T.emptyDiscovered(localNetwork: false, tailnet: false).title == "Looking nowhere"
      && T.emptyDiscovered(localNetwork: false, tailnet: false).text
      == "Turn on your local network or your Tailscale network above to look for Macs.")
check("only both off looks nowhere", [(true, true), (true, false), (false, true)].allSatisfy {
    T.emptyDiscovered(localNetwork: $0.0, tailnet: $0.1).title == "Looking for Macs" })

// MARK: The two switches

check("both sources are on unless they are turned off", {
    let d = UserDefaults(suiteName: "tailnet-discovery-check")!
    d.removePersistentDomain(forName: "tailnet-discovery-check")
    DiscoverySources.register(d)
    let on = d.bool(forKey: DiscoverySources.localNetworkKey) && d.bool(forKey: DiscoverySources.tailnetKey)
    d.set(false, forKey: DiscoverySources.tailnetKey)
    let off = !d.bool(forKey: DiscoverySources.tailnetKey) && d.bool(forKey: DiscoverySources.localNetworkKey)
    d.removePersistentDomain(forName: "tailnet-discovery-check")
    return on && off
}())
check("the keys are never sent anywhere, and say whose they are",
      DiscoverySources.localNetworkKey == "Vyu.discoverLocalNetwork" && DiscoverySources.tailnetKey == "Vyu.discoverTailnet")

// MARK: The bounds

check("the scan's bounds", T.probesAtOnce == 4 && T.probeTimeout == 3 && T.scanTimeout == 15 && T.rescanAfter == 30)

print("\(passes) passed, \(fails) failed")
exit(fails == 0 ? 0 : 1)
