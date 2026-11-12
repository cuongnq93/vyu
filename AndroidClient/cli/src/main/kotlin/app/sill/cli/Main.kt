package app.sill.cli

import app.sill.protocol.Outcome
import app.sill.protocol.client.PairingClient
import app.sill.protocol.client.SessionConnection
import app.sill.protocol.model.Hello
import app.sill.protocol.model.HostSettingsState
import app.sill.protocol.model.InputEvent
import app.sill.protocol.model.InputEventSerializer
import app.sill.protocol.model.PointerAction
import app.sill.protocol.model.SignedMacInfo
import app.sill.protocol.model.SillProtocol
import app.sill.protocol.model.StreamSource
import app.sill.protocol.model.StreamSourceSerializer
import app.sill.protocol.model.Viewport
import app.sill.protocol.model.WindowList
import app.sill.protocol.model.WireJson
import app.sill.protocol.pairing.Base64Url
import app.sill.protocol.pairing.MacId
import app.sill.protocol.pairing.MacInfoSignature
import app.sill.protocol.pairing.PairLink
import app.sill.protocol.pairing.PairingCode
import app.sill.protocol.tls.SillTls
import app.sill.protocol.wire.Kind
import app.sill.protocol.wire.ParameterSets
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.system.exitProcess

private const val DEVICE_NAME = "Sill CLI (JVM)"

fun main(args: Array<String>) {
    exitProcess(Cli(args.toList()).run())
}

class Cli(private val args: List<String>) {
    fun run(): Int = try {
        when (args.firstOrNull()) {
            "pair-code" -> pairCode()
            "pair-link" -> pairLink()
            "session" -> session()
            else -> usage()
        }
    } catch (e: Exception) {
        println("ERROR ${e::class.simpleName}: ${e.message}")
        1
    }

    private fun usage(): Int {
        println("usage: sill-cli pair-code HOST:PORT CODE --state DIR")
        println("       sill-cli pair-link 'sill://pair?…' --state DIR")
        println("       sill-cli session HOST:PORT --state DIR [--seconds N]")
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
        for (address in link.addresses) {
            val port = address.port ?: link.port
            val answer = try {
                client.pairWithSecret(address.host, port, link.fingerprint, link.secret)
            } catch (e: IOException) {
                println("TRIED ${address.text}: ${e::class.simpleName} ${e.message}")
                continue
            }
            return finish(state, answer, address.host, port)
        }
        println("ERROR nothing answered at the link's addresses")
        return 1
    }

    private fun finish(state: StateDir, answer: PairingClient.Answer, host: String, port: Int): Int = when (answer) {
        is PairingClient.Answer.Paired -> {
            state.save(SavedMacRecord(answer.macID, Base64Url.encode(answer.macFingerprint), answer.name, Base64Url.encode(answer.recognitionKey), host, port))
            println("PAIRED macID=${answer.macID} name=${answer.name}")
            0
        }
        is PairingClient.Answer.Guest -> {
            println("GUEST macID=${answer.macID} name=${answer.name}")
            0
        }
        is PairingClient.Answer.Refused -> {
            println("REFUSED reason=${answer.reason} triesLeft=${answer.triesLeft} message=${answer.message}")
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
        val counts = Counts()
        val hello = Hello(appVersion = "0.1.0", build = "1", protocolVersion = SillProtocol.CURRENT, device = DEVICE_NAME)
        val session = SessionConnection.open(host, port, state.credentials, pin, hello)
        println("CONNECTED mac=${MacId.shortName(session.macFingerprint)}")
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
                    }
                    Kind.MAC_INFO -> {
                        counts.macInfo++
                        val v = WireJson.decode<SignedMacInfo>(m.payload)?.let(MacInfoSignature::verify)
                        val ours = v != null && v.fingerprint.contentEquals(session.macFingerprint)
                        println("MACINFO verified=$ours macID=${v?.info?.macID} addresses=${v?.info?.addresses?.size}")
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
                if (SillTls.peerRefusedOurKey(e)) println("REFUSED-KEY")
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
