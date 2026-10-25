package app.sill.android

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import app.sill.android.identity.KeystoreCredentials
import app.sill.protocol.client.PairingClient
import app.sill.protocol.client.SessionConnection
import app.sill.protocol.model.Hello
import app.sill.protocol.model.SillProtocol
import app.sill.protocol.model.StreamSource
import app.sill.protocol.model.StreamSourceSerializer
import app.sill.protocol.model.Viewport
import app.sill.protocol.model.WindowList
import app.sill.protocol.model.WireJson
import app.sill.protocol.pairing.Base64Url
import app.sill.protocol.pairing.MacId
import app.sill.protocol.pairing.PairingCode
import app.sill.protocol.wire.Kind
import kotlin.concurrent.thread

/**
 * TEST ONLY, the plan's Task 10: pairs with a Sill host and runs a session with this device's key
 * in AndroidKeyStore, to prove Conscrypt's TLS 1.3 signs with it.
 *   adb shell am start -n app.sill.android/.SpikeActivity --es target 10.0.2.2:PORT --es code 123456789012
 * Its log lines carry the tag SillSpike; the last is "SPIKE OK …" or "SPIKE FAILED …".
 */
class SpikeActivity : Activity() {
    private lateinit var text: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        text = TextView(this).apply { setTextIsSelectable(true); setPadding(32, 32, 32, 32) }
        setContentView(ScrollView(this).apply { addView(text) })
        val target = intent.getStringExtra("target")
        if (target == null) {
            log("Start with: adb shell am start -n app.sill.android/.SpikeActivity --es target HOST:PORT [--es code CODE]")
            return
        }
        val code = intent.getStringExtra("code")
        val seconds = intent.getIntExtra("seconds", 6)
        thread(name = "spike") { run(target, code, seconds) }
    }

    private fun log(line: String) {
        Log.i(TAG, line)
        runOnUiThread { text.append(line + "\n") }
    }

    private fun run(target: String, code: String?, seconds: Int) {
        try {
            val host = target.substringBeforeLast(':')
            val port = target.substringAfterLast(':').toInt()
            val credentials = KeystoreCredentials.getOrCreate()
            log("device key ${MacId.shortName(credentials.fingerprint)} from AndroidKeyStore")
            val prefs = getSharedPreferences("spike", MODE_PRIVATE)
            var pin = prefs.getString("pin", null)?.let(Base64Url::decode)
            if (code != null) {
                val checked = PairingCode.check(code) as? PairingCode.Check.Ok ?: error("not a valid code: $code")
                val client = PairingClient(credentials, "Sill spike (${Build.MODEL})", Build.MODEL)
                val asked = client.ask(host, port)
                log("ASK ${(asked as? PairingClient.Answer.Refused)?.reason ?: asked::class.simpleName} mac=${MacId.shortName(asked.macFingerprint)}")
                when (val answer = client.pairWithCode(host, port, asked.macFingerprint, checked.code)) {
                    is PairingClient.Answer.Paired -> {
                        pin = answer.macFingerprint
                        prefs.edit().putString("pin", Base64Url.encode(answer.macFingerprint)).apply()
                        log("PAIRED ${answer.macID} ${answer.name}")
                    }
                    is PairingClient.Answer.Refused -> error("refused: ${answer.reason} ${answer.message ?: ""}")
                    is PairingClient.Answer.Invalid -> error("invalid: ${answer.why}")
                }
            }
            val hello = Hello("0.1.0", "1", SillProtocol.CURRENT, "Sill spike (${Build.MODEL})")
            var windowLists = 0
            var frames = 0
            SessionConnection.open(host, port, credentials, pin ?: error("no pin: pair first with --es code"), hello).use { session ->
                log("CONNECTED mac=${MacId.shortName(session.macFingerprint)}")
                thread(isDaemon = true) {
                    Thread.sleep(seconds * 1000L)
                    session.close()
                }
                try {
                    while (true) {
                        val m = session.reader.next() ?: break
                        when (m.header.kind) {
                            Kind.WINDOW_LIST -> {
                                windowLists++
                                if (windowLists == 1) {
                                    log("WINDOWLIST ${WireJson.decode<WindowList>(m.payload)?.macName}")
                                    session.send(Kind.VIEWPORT, Viewport.serializer(), Viewport(700.0, 438.0, fps = 60))
                                    session.send(Kind.SELECT_SOURCE, StreamSourceSerializer, StreamSource.Desktop)
                                }
                            }
                            Kind.FRAME -> frames++
                            else -> Unit
                        }
                    }
                } catch (e: java.io.IOException) {
                    // The timer closed the socket.
                }
            }
            if (windowLists >= 1 && frames >= 10) log("SPIKE OK windowLists=$windowLists frames=$frames")
            else log("SPIKE FAILED windowLists=$windowLists frames=$frames")
        } catch (e: Exception) {
            log("SPIKE FAILED ${e::class.java.name}: ${e.message}")
            Log.e(TAG, "spike", e)
        }
    }

    private companion object {
        const val TAG = "SillSpike"
    }
}
