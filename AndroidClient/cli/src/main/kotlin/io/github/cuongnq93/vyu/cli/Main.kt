package io.github.cuongnq93.vyu.cli

import io.github.cuongnq93.vyu.protocol.Outcome
import io.github.cuongnq93.vyu.protocol.client.PairingClient
import io.github.cuongnq93.vyu.protocol.client.SessionConnection
import io.github.cuongnq93.vyu.protocol.client.RemoteConnector
import io.github.cuongnq93.vyu.protocol.model.Hello
import io.github.cuongnq93.vyu.protocol.model.HostSettingsChange
import io.github.cuongnq93.vyu.protocol.pairing.PasswordPairing
import io.github.cuongnq93.vyu.protocol.policy.LocalIPv4
import io.github.cuongnq93.vyu.protocol.policy.MacInfoAcceptance
import io.github.cuongnq93.vyu.protocol.policy.RemoteDialPolicy
import io.github.cuongnq93.vyu.protocol.policy.RemoteRoute
import io.github.cuongnq93.vyu.protocol.saved.hostPort
import java.net.InetAddress
import java.net.InetSocketAddress
import io.github.cuongnq93.vyu.protocol.model.HostSettingsState
import io.github.cuongnq93.vyu.protocol.model.InputEvent
import io.github.cuongnq93.vyu.protocol.model.InputEventSerializer
import io.github.cuongnq93.vyu.protocol.model.PointerAction
import io.github.cuongnq93.vyu.protocol.model.SignedMacInfo
import io.github.cuongnq93.vyu.protocol.model.VyuProtocol
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import io.github.cuongnq93.vyu.protocol.model.StreamSourceSerializer
import io.github.cuongnq93.vyu.protocol.model.Viewport
import io.github.cuongnq93.vyu.protocol.model.WindowList
import io.github.cuongnq93.vyu.protocol.model.WireJson
import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.MacId
import io.github.cuongnq93.vyu.protocol.pairing.MacInfoSignature
import io.github.cuongnq93.vyu.protocol.pairing.PairLink
import io.github.cuongnq93.vyu.protocol.pairing.PairingCode
import io.github.cuongnq93.vyu.protocol.tls.VyuTls
import io.github.cuongnq93.vyu.protocol.wire.Kind
import io.github.cuongnq93.vyu.protocol.wire.ParameterSets
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.system.exitProcess

private const val DEVICE_NAME = "Vyu CLI (JVM)"

fun main(args: Array<String>) {
    exitProcess(Cli(args.toList()).run())
}

class Cli(private val args: List<String>) {
    fun run(): Int = try {
        when (args.firstOrNull()) {
            "pair-code" -> pairCode()
            "pair-link" -> pairLink()
            "session" -> session()
            "pair-password" -> pairPassword()
            "dial" -> dial()
            else -> usage()
        }
    } catch (e: Exception) {
        println("ERROR ${e::class.simpleName}: ${e.message}")
        1
    }

    private fun usage(): Int {
        println("usage: vyu-cli pair-code HOST:PORT CODE --state DIR")
        println("       vyu-cli pair-link 'vyu://pair?…' --state DIR")
        println("       vyu-cli session HOST:PORT --state DIR [--seconds N] [--set-bitrate B]")
        println("       vyu-cli pair-password HOST:PORT (--password-file FILE | --one-time TEXT) --state DIR [--session N] [--set-bitrate B]")
        println("       vyu-cli dial --state DIR [--seconds N]")
        return 2
    }

    private fun option(name: String): String? = args.indexOf(name).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }

    private fun state(): StateDir = StateDir(File(option("--state") ?: error("--state DIR is required")))

    private fun hostPort(text: String): Pair<String, Int> {
        val colon = text.lastIndexOf(':')
        require(colon > 0) { "HOST:PORT expected, got $text" }
        return text.substring(0, colon).removePrefix("[").removeSuffix("]") to text.substring(colon + 1).toInt()
    }

    private fun pairCode(): Int {
        val (host, port) = hostPort(args.getOrNull(1) ?: return usage())
        val code = when (val c = PairingCode.check(args.getOrNull(2) ?: return usage())) {
            is PairingCode.Check.Ok -> c.code
            else -> {
                println("ERROR not a code: $c")
                return 2
            }
        }
        val state = state()
        val client = PairingClient(state.credentials, DEVICE_NAME, "JVM")
        val asked = client.ask(host, port)
        val reason = (asked as? PairingClient.Answer.Refused)?.reason ?: asked::class.simpleName
        println("ASK reason=$reason mac=${MacId.shortName(asked.macFingerprint)}")
        return finish(state, client.pairWithCode(host, port, asked.macFingerprint, code), host, port)
    }

    private fun pairLink(): Int {
        val link = when (val p = PairLink.parse(args.getOrNull(1) ?: return usage())) {
            is Outcome.Ok -> p.value
            is Outcome.Err -> {
                println("ERROR link: ${p.error}")
                return 2
            }
        }
        val state = state()
        val client = PairingClient(state.credentials, DEVICE_NAME, "JVM")
        // The link's code is single-use: one address at a time, in the dial order.
        for (c in RemoteDialPolicy.linkCandidates(link, localIPv4())) {
            val answer = try {
                client.pairWithSecret(c.host, c.port, link.fingerprint, link.secret)
            } catch (e: IOException) {
                println("TRIED ${c.key}: ${e::class.simpleName} ${e.message}")
                continue
            }
            return finish(state, answer, c.host, c.port)
        }
        println("ERROR nothing answered at the link's addresses")
        return 1
    }

    private fun pairPassword(): Int {
        val (host, port) = hostPort(args.getOrNull(1) ?: return usage())
        val state = state()
        val typed: CharArray = option("--password-file")?.let(::firstLine)
            // --one-time TEXT is visible in `ps`: acceptable for this single-use test CLI only.
            ?: option("--one-time")?.toCharArray()
            ?: return usage()
        val address = InetSocketAddress(InetAddress.getByName(host), port)
        val client = PairingClient(state.credentials, DEVICE_NAME, "JVM")
        // A Mac this client saved at this address: its key alone; else the key a probe sees, as the app does.
        val pin = state.macs().firstOrNull { it.host == host && it.port == port }?.let { Base64Url.decode(it.fingerprint) }
            ?: client.probeKey(address).also { println("PROBED mac=${MacId.shortName(it)}") }
        val classified = PasswordPairing.classify(typed)
        typed.fill('\u0000')
        val answer = client.pairWithPassword(address, pin, classified)
        return when (answer) {
            is PairingClient.Answer.Guest -> {
                println("GUEST macID=${answer.macID} name=${answer.name}")
                val seconds = option("--session")?.toInt() ?: return 0
                // A guest is kept in memory alone: nothing of it goes to the state folder.
                val session = SessionConnection.open(address, state.credentials, answer.macFingerprint, hello())
                println("CONNECTED mac=${MacId.shortName(session.macFingerprint)} guest=true")
                runSession(session, record = null, guest = true, seconds = seconds, state = state)
            }
            else -> finish(state, answer, host, port)
        }
    }

    /** The first line of a file, as chars; the bytes read are zeroed. */
    private fun firstLine(path: String): CharArray {
        val bytes = File(path).readBytes()
        try {
            val chars = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes))
            val end = (0 until chars.length).firstOrNull { chars[it] == '\n' || chars[it] == '\r' } ?: chars.length
            val out = CharArray(end) { chars[it] }
            if (chars.hasArray()) chars.array().fill('\u0000')
            return out
        } finally {
            bytes.fill(0)
        }
    }

    private fun hello() = Hello(appVersion = "0.1.0", build = "1", protocolVersion = VyuProtocol.CURRENT, device = DEVICE_NAME)

    private fun localIPv4(): List<LocalIPv4> = java.net.NetworkInterface.getNetworkInterfaces().toList()
        .flatMap { it.interfaceAddresses }
        .filter { it.address is java.net.Inet4Address }
        .map { LocalIPv4(it.address.address.map { b -> b.toInt() and 0xFF }, it.networkPrefixLength.toInt()) }

    private fun dial(): Int {
        val state = state()
        val record = state.macs().firstOrNull() ?: run {
            println("ERROR no paired Mac in ${state.dir}")
            return 2
        }
        val pin = Base64Url.decode(record.fingerprint) ?: error("a saved fingerprint does not decode")
        val candidates = RemoteDialPolicy.candidatesFor(record.asSavedMac(), localIPv4())
        println("CANDIDATES ${candidates.joinToString(" ") { it.key }}")
        val connector = RemoteConnector(candidates, { c, dial ->
            SessionConnection.open(InetSocketAddress(InetAddress.getByName(c.host), c.port), state.credentials, pin, hello(),
                dial = dial, connectTimeoutMs = RemoteDialPolicy.ATTEMPT_MS)
        }, { it.close() }, pin, { it.macFingerprint })
        return when (val r = connector.run()) {
            is RemoteConnector.Result.Won -> {
                val tunnel = RemoteRoute.isTunnelInterface(r.value.localAddress?.let { java.net.NetworkInterface.getByInetAddress(it)?.name })
                println("DIALED ${r.candidate.key} route=${RemoteRoute.of(r.candidate, tunnel)}")
                println("CONNECTED mac=${MacId.shortName(r.value.macFingerprint)}")
                runSession(r.value, record, guest = false, seconds = option("--seconds")?.toInt() ?: 6, state = state)
            }
            is RemoteConnector.Result.Failed -> {
                val failures = r.ends.mapNotNull { (c, e) -> RemoteDialPolicy.classify(RemoteDialPolicy.End.of(e), c, null) }
                println("DIAL-FAILED worst=${RemoteDialPolicy.worst(failures)} ends=${r.ends.map { (c, e) -> "${c.key}:${e::class.simpleName}" }}")
                1
            }
        }
    }

    private fun finish(state: StateDir, answer: PairingClient.Answer, host: String, port: Int): Int = when (answer) {
        is PairingClient.Answer.Paired -> {
            state.save(SavedMacRecord(answer.macID, Base64Url.encode(answer.macFingerprint), answer.name, Base64Url.encode(answer.recognitionKey), host, port))
            println("PAIRED macID=${answer.macID} name=${answer.name} via=${hostPort(host, port)}")
            0
        }
        is PairingClient.Answer.Guest -> {
            println("GUEST macID=${answer.macID} name=${answer.name}")
            0
        }
        is PairingClient.Answer.Refused -> {
            println("REFUSED reason=${answer.reason} triesLeft=${answer.triesLeft} retryAfter=${answer.retryAfter} message=${answer.message}")
            1
        }
        is PairingClient.Answer.Invalid -> {
            println("INVALID ${answer.why}")
            1
        }
    }

    private class Counts {
        var windowLists = 0
        var parameterSets = 0
        var frames = 0
        var keyframes = 0
        var pongs = 0
        var settings = 0
        var macInfo = 0
        var pointers = 0
    }

    private fun session(): Int {
        val (host, port) = hostPort(args.getOrNull(1) ?: return usage())
        val seconds = option("--seconds")?.toInt() ?: 8
        val state = state()
        val mac = state.macs().firstOrNull() ?: run {
            println("ERROR no paired Mac in ${state.dir}")
            return 2
        }
        val pin = Base64Url.decode(mac.fingerprint) ?: error("a saved fingerprint does not decode")
        val session = SessionConnection.open(host, port, state.credentials, pin, hello())
        println("CONNECTED mac=${MacId.shortName(session.macFingerprint)}")
        return runSession(session, mac, guest = false, seconds = seconds, state = state)
    }

    private fun runSession(session: SessionConnection, record: SavedMacRecord?, guest: Boolean, seconds: Int, state: StateDir): Int {
        // Each SAVED replaces the record, so a later kind 18 is judged against the current one.
        var record = record
        val counts = Counts()
        val stop = AtomicBoolean(false)
        thread(isDaemon = true, name = "ping") {
            while (!stop.get()) {
                Thread.sleep(250)
                try {
                    session.send(Kind.PING, ByteBuffer.allocate(8).putDouble(System.nanoTime() / 1e9).array())
                } catch (e: IOException) {
                    break
                }
            }
        }
        thread(isDaemon = true, name = "timer") {
            Thread.sleep(seconds * 1000L)
            stop.set(true)
            session.close()
        }
        var tapped = false
        try {
            while (true) {
                val m = session.reader.next() ?: break
                when (m.header.kind) {
                    Kind.WINDOW_LIST -> {
                        val list = WireJson.decode<WindowList>(m.payload)
                        counts.windowLists++
                        println("WINDOWLIST mac=${list?.macName} windows=${list?.windows?.size} active=${list?.active}")
                        if (counts.windowLists == 1) {
                            session.send(Kind.VIEWPORT, Viewport.serializer(), Viewport(1000.0, 625.0, fps = 60))
                            session.send(Kind.SELECT_SOURCE, StreamSourceSerializer, StreamSource.Desktop)
                        }
                    }
                    Kind.PARAMETER_SETS -> {
                        counts.parameterSets++
                        val sets = ParameterSets.decode(m.payload)
                        println("PARAMETERS sets=${sets?.sets?.size} nal=${sets?.nalUnitHeaderLength}")
                    }
                    Kind.FRAME -> {
                        counts.frames++
                        if (m.header.isKeyframe) counts.keyframes++
                        if (!tapped && counts.frames >= 10) {
                            tapped = true
                            for (action in listOf(PointerAction.MOVE, PointerAction.LEFT_DOWN, PointerAction.LEFT_UP)) {
                                session.send(Kind.INPUT, InputEventSerializer, InputEvent.Pointer(action, 0.5, 0.5))
                            }
                            println("TAPPED 0.5,0.5")
                        }
                    }
                    Kind.PONG -> counts.pongs++
                    Kind.HOST_SETTINGS -> {
                        counts.settings++
                        val s = WireJson.decode<HostSettingsState>(m.payload)
                        println("SETTINGS bitrate=${s?.settings?.bitrate} stream=${s?.stream?.let { "${it.width}x${it.height}@${it.fps}" }}")
                        val wanted = option("--set-bitrate")?.toInt()
                        if (wanted != null && counts.settings == 1) {
                            session.send(Kind.CHANGE_SETTINGS, HostSettingsChange.serializer(), HostSettingsChange(token = 1, bitrate = wanted))
                            println("SET bitrate=$wanted")
                        }
                    }
                    Kind.MAC_INFO -> {
                        counts.macInfo++
                        val signed = WireJson.decode<SignedMacInfo>(m.payload)
                        val v = signed?.let(MacInfoSignature::verify)
                        val ours = v != null && v.fingerprint.contentEquals(session.macFingerprint)
                        val pin = record?.fingerprint?.let(Base64Url::decode)
                        // The CLI talks to test hosts on this Mac: loopback addresses are kept.
                        val verdict = signed?.let { MacInfoAcceptance.judge(it, session.macFingerprint, pin, record?.asSavedMac(), guest, allowLoopback = true) }
                        val accepted = verdict as? MacInfoAcceptance.Verdict.Accepted
                        println("MACINFO verified=$ours accepted=${accepted != null} why=${(verdict as? MacInfoAcceptance.Verdict.Refused)?.why} " +
                            "addresses=${v?.info?.addresses?.size} form=${v?.info?.form}")
                        val current = record
                        if (accepted != null && current != null) {
                            val next = current.applying(accepted)
                            state.save(next)
                            record = next
                            println("SAVED addresses=${next.addresses.size} issuedAt=${next.issuedAt}")
                        }
                    }
                    Kind.MAC_POINTER -> counts.pointers++
                    Kind.GOODBYE -> {
                        println("GOODBYE ${m.payload.toString(Charsets.UTF_8)}")
                        break
                    }
                    else -> Unit
                }
            }
        } catch (e: IOException) {
            if (!stop.get()) {
                println("ENDED ${e::class.simpleName}: ${e.message}")
                if (VyuTls.peerRefusedOurKey(e)) println("REFUSED-KEY")
            }
        }
        stop.set(true)
        session.close()
        println(
            "SUMMARY windowLists=${counts.windowLists} parameterSets=${counts.parameterSets} frames=${counts.frames} " +
                "keyframes=${counts.keyframes} pongs=${counts.pongs} settings=${counts.settings} macInfo=${counts.macInfo} pointers=${counts.pointers}",
        )
        val passed = counts.windowLists >= 1 && counts.parameterSets >= 1 && counts.frames >= 30 && counts.pongs >= 1 && counts.settings >= 1
        return if (passed) 0 else 1
    }
}
