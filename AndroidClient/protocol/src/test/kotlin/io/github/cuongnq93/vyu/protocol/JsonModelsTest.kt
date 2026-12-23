package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.model.AppInfo
import io.github.cuongnq93.vyu.protocol.model.AwayQuality
import io.github.cuongnq93.vyu.protocol.model.ClientStats
import io.github.cuongnq93.vyu.protocol.model.Goodbye
import io.github.cuongnq93.vyu.protocol.model.Hello
import io.github.cuongnq93.vyu.protocol.model.HostSettingsChange
import io.github.cuongnq93.vyu.protocol.model.HostSettingsState
import io.github.cuongnq93.vyu.protocol.model.InputEvent
import io.github.cuongnq93.vyu.protocol.model.InputEventSerializer
import io.github.cuongnq93.vyu.protocol.model.LaunchApp
import io.github.cuongnq93.vyu.protocol.model.LinkReport
import io.github.cuongnq93.vyu.protocol.model.MacAddress
import io.github.cuongnq93.vyu.protocol.model.MacInfo
import io.github.cuongnq93.vyu.protocol.model.MacPointer
import io.github.cuongnq93.vyu.protocol.model.PairRequest
import io.github.cuongnq93.vyu.protocol.model.PairResult
import io.github.cuongnq93.vyu.protocol.model.PointerAction
import io.github.cuongnq93.vyu.protocol.model.QualityPreset
import io.github.cuongnq93.vyu.protocol.model.RunningStream
import io.github.cuongnq93.vyu.protocol.model.ScrollPhase
import io.github.cuongnq93.vyu.protocol.model.SettingsChoices
import io.github.cuongnq93.vyu.protocol.model.VyuProtocol
import io.github.cuongnq93.vyu.protocol.model.StreamSettings
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import io.github.cuongnq93.vyu.protocol.model.StreamSourceSerializer
import io.github.cuongnq93.vyu.protocol.model.Viewport
import io.github.cuongnq93.vyu.protocol.model.WindowCommand
import io.github.cuongnq93.vyu.protocol.model.WindowInfo
import io.github.cuongnq93.vyu.protocol.model.WindowList
import io.github.cuongnq93.vyu.protocol.model.WireJson
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JsonModelsTest {
    private class Case<T>(val serializer: KSerializer<T>, val value: T)

    private fun <T> case(serializer: KSerializer<T>, value: T) = Case(serializer, value)

    private val settings = StreamSettings(120, 15_000_000, 2.0, false, false, null)

    private val cases: Map<String, Case<*>> = mapOf(
        "InputEvent.pointer.move" to case(InputEventSerializer, InputEvent.Pointer(PointerAction.MOVE, 0.5, 0.25)),
        "InputEvent.pointer.leftDown" to case(InputEventSerializer, InputEvent.Pointer(PointerAction.LEFT_DOWN, 0.0, 1.0)),
        "InputEvent.pointer.leftUp" to case(InputEventSerializer, InputEvent.Pointer(PointerAction.LEFT_UP, 0.125, 0.75)),
        "InputEvent.pointer.rightDown" to case(InputEventSerializer, InputEvent.Pointer(PointerAction.RIGHT_DOWN, 0.3, 0.6)),
        "InputEvent.pointer.rightUp" to case(InputEventSerializer, InputEvent.Pointer(PointerAction.RIGHT_UP, 0.3, 0.6)),
        "InputEvent.scroll" to case(InputEventSerializer, InputEvent.Scroll(0.5, 0.5, 0.0, -0.125)),
        "InputEvent.text" to case(InputEventSerializer, InputEvent.Text("a/b\n\u0008é")),
        "InputEvent.scrollGesture.began" to case(InputEventSerializer, InputEvent.ScrollGesture(ScrollPhase.BEGAN, 0.1, 0.2)),
        "InputEvent.scrollGesture.ended" to case(InputEventSerializer, InputEvent.ScrollGesture(ScrollPhase.ENDED, 0.1, 0.2)),
        "InputEvent.scrollGesture.momentumBegan" to case(InputEventSerializer, InputEvent.ScrollGesture(ScrollPhase.MOMENTUM_BEGAN, 0.1, 0.2)),
        "InputEvent.scrollGesture.momentumEnded" to case(InputEventSerializer, InputEvent.ScrollGesture(ScrollPhase.MOMENTUM_ENDED, 0.1, 0.2)),
        "InputEvent.key.down" to case(InputEventSerializer, InputEvent.Key(4, true, 1L shl 20)),
        "InputEvent.key.up" to case(InputEventSerializer, InputEvent.Key(41, false, 0)),
        "StreamSource.none" to case(StreamSourceSerializer, StreamSource.None),
        "StreamSource.desktop" to case(StreamSourceSerializer, StreamSource.Desktop),
        "StreamSource.window" to case(StreamSourceSerializer, StreamSource.Window(42)),
        "StreamSource.windowMax" to case(StreamSourceSerializer, StreamSource.Window(4294967295L)),
        "WindowList.full" to case(WindowList.serializer(), WindowList(
            "Mac mini", listOf(WindowInfo(7, "Notes — Shopping", "Notes", "com.apple.Notes", 900, 600)),
            StreamSource.Window(7), "L1", "0.5.1", 1, 1, 1)),
        "WindowList.minimal" to case(WindowList.serializer(), WindowList("Mac", emptyList(), StreamSource.None)),
        "AppInfo.list" to case(ListSerializer(AppInfo.serializer()), listOf(AppInfo("TextEdit", "com.apple.TextEdit"))),
        "LaunchApp" to case(LaunchApp.serializer(), LaunchApp("com.apple.TextEdit")),
        "WindowCommand.close" to case(WindowCommand.serializer(), WindowCommand(7, WindowCommand.Action.CLOSE)),
        "WindowCommand.minimize" to case(WindowCommand.serializer(), WindowCommand(7, WindowCommand.Action.MINIMIZE)),
        "WindowCommand.fullScreen" to case(WindowCommand.serializer(), WindowCommand(7, WindowCommand.Action.FULL_SCREEN)),
        "Viewport.noScale" to case(Viewport.serializer(), Viewport(377.0, 235.5, fps = 120)),
        "Viewport.full" to case(Viewport.serializer(), Viewport(1000.0, 600.0, 1.25, true, 60)),
        "ClientStats" to case(ClientStats.serializer(), ClientStats(60, 9, 7, "Fold (SM-F956B)", 20, 30)),
        "Hello" to case(Hello.serializer(), Hello("0.1.0", "1", 1, "Fold (SM-F956B)")),
        "PairRequest.ask" to case(PairRequest.serializer(), PairRequest(method = "ask", proof = "", name = "Fold", model = "SM-F956B")),
        "PairRequest.code" to case(PairRequest.serializer(), PairRequest(method = "code", proof = "AAEC", name = "Fold")),
        "PairRequest.cancel" to case(PairRequest.serializer(), PairRequest(method = "cancel", proof = "", name = "Fold", model = "SM-F956B")),
        "PairResult.ok" to case(PairResult.serializer(), PairResult(ok = true, proof = "cHJvb2Y", macID = "GA5CA6G8FS50QJQV", name = "Mac mini", recognitionKey = "a2V5")),
        "PairResult.shown" to case(PairResult.serializer(), PairResult(ok = false, reason = "shown")),
        "PairResult.code" to case(PairResult.serializer(), PairResult(ok = false, reason = "code", triesLeft = 3)),
        "PairResult.busy" to case(PairResult.serializer(), PairResult(ok = false, reason = "busy", retryAfter = 1.5)),
        "PairResult.cable" to case(PairResult.serializer(), PairResult(ok = true, macID = "GA5CA6G8FS50QJQV", name = "Mac", recognitionKey = "a2V5", method = "cable")),
        "PairResult.unknown" to case(PairResult.serializer(), PairResult(ok = false, reason = "later", message = "Ask later.")),
        "Goodbye.removed" to case(Goodbye.serializer(), Goodbye("removed")),
        "Goodbye.update" to case(Goodbye.serializer(), Goodbye("update", "Update Vyu.", "1.2", false)),
        "MacAddress.port" to case(MacAddress.serializer(), MacAddress("example.org", 17455, "internet", "Address name")),
        "MacInfo" to case(MacInfo.serializer(), MacInfo(
            macID = "GA5CA6G8FS50QJQV", name = "Mac mini", issuedAt = 1_760_000_000.5, remoteAccess = true, remotePort = 7455,
            internet = false, addresses = listOf(MacAddress("mac-mini.tail1234.ts.net", null, "vpn", "Tailscale")))),
        "PairRequest.password" to case(PairRequest.serializer(), PairRequest.make("password", "AAEC", "Fold", "SM-F956B")),
        "PairRequest.oneTime" to case(PairRequest.serializer(), PairRequest.make("oneTime", "AAEC", "Fold", null)),
        "PairResult.guest" to case(PairResult.serializer(), PairResult(ok = true, proof = "cHJvb2Y", macID = "GA5CA6G8FS50QJQV", name = "Mac mini", recognitionKey = "a2V5", access = "guest")),
        "PairResult.wrongPassword" to case(PairResult.serializer(), PairResult(ok = false, reason = "password", triesLeft = 4, message = "Wrong password.")),
        "PairResult.paused" to case(PairResult.serializer(), PairResult(ok = false, reason = "paused", retryAfter = 300.0, message = "Password pairing is paused.")),
        "PairResult.off" to case(PairResult.serializer(), PairResult(ok = false, reason = "off", message = "No password is set.")),
        "Goodbye.guestEnded" to case(Goodbye.serializer(), Goodbye(reason = "guestEnded", message = "Mac mini ended your guest session.", reconnect = false)),
        "MacInfo.form" to case(MacInfo.serializer(), MacInfo(
            macID = "GA5CA6G8FS50QJQV", name = "MacBook Pro", issuedAt = 1_760_000_001.25, remoteAccess = true, remotePort = 7455,
            internet = false, addresses = listOf(MacAddress("100.101.102.103", null, "vpn", "Tailscale")), form = "laptop",
        )),
        "StreamSettings" to case(StreamSettings.serializer(), settings),
        "HostSettingsState.minimal" to case(HostSettingsState.serializer(), HostSettingsState(settings, true, true, softwareEncoder = false)),
        "HostSettingsState.full" to case(HostSettingsState.serializer(), HostSettingsState(
            settings = StreamSettings(60, 4_000_000, 1.0, true, true, false),
            persistent = false, virtualDisplayAvailable = false, virtualDisplayNote = "Needs macOS 14.", softwareEncoder = true,
            stream = RunningStream(1512, 982, 60, 4, true), answering = 3,
            away = AwayQuality(40_000_000, 2.0, 4_000_000, 1.0, true, true),
            link = LinkReport("behind", 52, 40_000_000, 6400, 4_000_000, 1.0))),
        "HostSettingsChange" to case(HostSettingsChange.serializer(), HostSettingsChange(token = 3, bitrate = 15_000_000)),
        "HostSettingsChange.all" to case(HostSettingsChange.serializer(), HostSettingsChange(token = 4, maxFPS = 60, bitrate = 8_000_000, captureScale = 1.0, prioritizeSpeed = true, virtualDisplay = false)),
        "MacPointer.inside" to case(MacPointer.serializer(), MacPointer(0.25, 0.75, true, 12)),
        "MacPointer.outside" to case(MacPointer.serializer(), MacPointer(inside = false, seen = 3)),
    )

    private val swift: Map<String, String> = Golden.load("json.json").jsonArray.associate {
        it.jsonObject.getValue("name").jsonPrimitive.content to it.jsonObject.getValue("json").jsonPrimitive.content
    }

    private fun <T> encode(c: Case<T>): String = WireJson.json.encodeToString(c.serializer, c.value)
    private fun <T> decode(c: Case<T>, text: String): T = WireJson.json.decodeFromString(c.serializer, text)

    @Test fun everySwiftCaseHasAKotlinValue() {
        assertEquals(swift.keys.sorted(), cases.keys.sorted())
    }

    @Test fun kotlinWritesWhatSwiftWrites() {
        for ((name, c) in cases) JsonAssert.assertSameJson(name, swift.getValue(name), encode(c))
    }

    @Test fun kotlinReadsWhatSwiftWrites() {
        for ((name, c) in cases) assertEquals(name, c.value, decode(c, swift.getValue(name)))
    }

    @Test fun unknownFieldsAreSkippedAndWhatDoesNotDecodeIsNull() {
        assertEquals(Goodbye("quit"), WireJson.decode<Goodbye>("""{"reason":"quit","later":1}""".toByteArray()))
        assertNull(WireJson.decode<Goodbye>("{}".toByteArray()))
        assertNull(WireJson.decode(StreamSourceSerializer, """{"later":{}}""".toByteArray()))
        assertNull(WireJson.decode(StreamSourceSerializer, """{"window":{"_0":"seven"}}""".toByteArray()))
        assertNull(WireJson.decode(InputEventSerializer, "[1]".toByteArray()))
        assertNull(WireJson.decode(InputEventSerializer, """{"pointer":{"_0":"middleDown","x":0,"y":0}}""".toByteArray()))
        assertNull(WireJson.decode<WindowList>("not json".toByteArray()))
    }

    @Test fun constantsMatchSwift() {
        val constants = Golden.load("constants.json").jsonObject
        val presets = constants.getValue("presets").jsonArray.map { it.jsonObject }
        assertEquals(presets.map { it.getValue("bitrate").jsonPrimitive.int }, QualityPreset.entries.map { it.bitrate })
        assertEquals(presets.map { it.getValue("name").jsonPrimitive.content }, QualityPreset.entries.map { it.title })
        val choices = constants.getValue("choices").jsonObject
        assertEquals(choices.getValue("maxFPS").jsonArray.map { it.jsonPrimitive.int }, SettingsChoices.MAX_FPS)
        assertEquals(choices.getValue("captureScale").jsonArray.map { it.jsonPrimitive.double }, SettingsChoices.CAPTURE_SCALE)
        assertEquals(choices.getValue("bitrate").jsonArray.map { it.jsonPrimitive.int }, SettingsChoices.BITRATE)
        assertEquals(constants.getValue("pairRequestVersion").jsonPrimitive.int, PairRequest.VERSION)
        assertEquals(constants.getValue("protocol").jsonPrimitive.int, VyuProtocol.CURRENT)
    }

    @Test fun theSecondGenerationsVersionFollowsItsMethod() {
        assertEquals(2, PairRequest.versionFor(PairRequest.PASSWORD))
        assertEquals(2, PairRequest.versionFor(PairRequest.ONE_TIME))
        for (m in listOf(PairRequest.QR, PairRequest.CODE, PairRequest.ASK, PairRequest.CANCEL, "later")) assertEquals(1, PairRequest.versionFor(m))
        assertEquals(1, PairRequest.make(PairRequest.ASK, "", "Fold", null).v)
    }

    @Test fun theFrozenReasonsStayFrozen() =
        assertEquals(setOf("code", "closed", "expired", "stopped", "busy", "shown", "openOnMac", "locked"), PairResult.KNOWN_REASONS)

    @Test fun aMacInfoFromBeforeFormDecodesWithout() {
        val old = """{"v":1,"macID":"GA5CA6G8FS50QJQV","name":"Mac","issuedAt":1,"remoteAccess":false,"remotePort":7455,"internet":false,"addresses":[]}"""
        assertNull(WireJson.decode<MacInfo>(old.toByteArray())!!.form)
    }
}
