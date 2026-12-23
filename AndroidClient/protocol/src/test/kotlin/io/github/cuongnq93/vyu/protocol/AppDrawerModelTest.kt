package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.model.AppInfo
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import io.github.cuongnq93.vyu.protocol.model.WindowInfo
import io.github.cuongnq93.vyu.protocol.policy.AppDrawerModel
import io.github.cuongnq93.vyu.protocol.policy.OpenApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppDrawerModelTest {
    private fun window(id: Long, app: String, bundleID: String = "com.example.${app.lowercase()}") =
        WindowInfo(id, "$app $id", app, bundleID, 800, 600)

    private val safari1 = window(1, "Safari")
    private val notes = window(2, "Notes")
    private val safari2 = window(3, "Safari")
    private val terminal = window(4, "Terminal")
    private val windows = listOf(safari1, notes, safari2, terminal)

    @Test fun openAppsKeepTheWindowListsOrder() = assertEquals(
        listOf(
            OpenApp("com.example.safari", "Safari", listOf(safari1, safari2)),
            OpenApp("com.example.notes", "Notes", listOf(notes)),
            OpenApp("com.example.terminal", "Terminal", listOf(terminal)),
        ),
        AppDrawerModel.openApps(windows, ""),
    )

    @Test fun anOpenAppTakesItsFirstWindowsName() {
        val code = listOf(window(7, "Code", "com.microsoft.VSCode"), window(8, "Visual Studio Code", "com.microsoft.VSCode"))
        assertEquals(listOf("Code"), AppDrawerModel.openApps(code, "").map { it.name })
    }

    @Test fun theSearchIgnoresCaseAndTheSpacesAroundIt() {
        assertEquals(listOf("Safari"), AppDrawerModel.openApps(windows, "  sAF ").map { it.name })
        assertEquals(listOf("Safari", "Notes", "Terminal"), AppDrawerModel.openApps(windows, "   ").map { it.name })
        assertEquals(emptyList<OpenApp>(), AppDrawerModel.openApps(windows, "xcode"))
    }

    @Test fun closedAppsHaveNoWindowAndGoByName() {
        val apps = listOf(
            AppInfo("Safari", "com.example.safari"),
            AppInfo("zoom.us", "us.zoom.xos"),
            AppInfo("Calculator", "com.apple.calculator"),
            AppInfo("chess", "com.apple.Chess"),
        )
        assertEquals(listOf("Calculator", "chess", "zoom.us"), AppDrawerModel.closedApps(apps, windows, "").map { it.name })
    }

    @Test fun theSearchNarrowsClosedAppsToo() {
        val apps = listOf(AppInfo("Calculator", "com.apple.calculator"), AppInfo("Chess", "com.apple.Chess"))
        assertEquals(listOf("Calculator"), AppDrawerModel.closedApps(apps, emptyList(), " CALC").map { it.name })
    }

    @Test fun aTapOnAnAppNotShowingStreamsItsFirstWindow() {
        val safari = AppDrawerModel.openApps(windows, "").first()
        assertEquals(1L, AppDrawerModel.windowToShow(safari, StreamSource.Desktop))
        assertEquals(1L, AppDrawerModel.windowToShow(safari, StreamSource.None))
        assertEquals(1L, AppDrawerModel.windowToShow(safari, StreamSource.Window(notes.id)))
    }

    @Test fun aTapOnTheAppShowingStreamsItsNextWindowRoundToTheFirst() {
        val safari = AppDrawerModel.openApps(windows, "").first()
        assertEquals(3L, AppDrawerModel.windowToShow(safari, StreamSource.Window(1)))
        assertEquals(1L, AppDrawerModel.windowToShow(safari, StreamSource.Window(3)))
        val notesApp = AppDrawerModel.openApps(windows, "notes").single()
        assertEquals(2L, AppDrawerModel.windowToShow(notesApp, StreamSource.Window(2)))
    }

    @Test fun anAppWithNoWindowHasNoneToShow() =
        assertNull(AppDrawerModel.windowToShow(OpenApp("com.example.x", "X", emptyList()), StreamSource.Desktop))

    @Test fun theStreamingAppIsTheActiveWindows() {
        assertEquals("com.example.notes", AppDrawerModel.activeBundleID(windows, StreamSource.Window(2)))
        assertNull(AppDrawerModel.activeBundleID(windows, StreamSource.Desktop))
        assertNull(AppDrawerModel.activeBundleID(windows, StreamSource.None))
        assertNull(AppDrawerModel.activeBundleID(windows, StreamSource.Window(99)))
    }

    @Test fun matchRangeOfAnEmptyQueryIsNull() {
        assertNull(AppDrawerModel.matchRange("Safari", ""))
        assertNull(AppDrawerModel.matchRange("Safari", "  "))
    }

    @Test fun matchRangeWithNoMatchIsNull() = assertNull(AppDrawerModel.matchRange("Safari", "zz"))

    @Test fun matchRangeIgnoresCase() = assertEquals(0..1, AppDrawerModel.matchRange("Terminal", "te"))

    @Test fun matchRangeInTheMiddleIndexesTheName() {
        assertEquals(2..4, AppDrawerModel.matchRange("Digital Color Meter", "git"))
        assertEquals(8..11, AppDrawerModel.matchRange("Digital Color Meter", " COLO "))
    }

    @Test fun matchRangeAfterAnEmojiCountsItsTwoChars() {
        val name = "\uD83D\uDE00 Notes"
        val r = AppDrawerModel.matchRange(name, "note")!!
        assertEquals(3..6, r)
        assertEquals("Note", name.substring(r.first, r.last + 1))
    }

    @Test fun matchRangeWithCombiningCharacters() {
        val name = "Cafe\u0301 Cafe"
        assertEquals(0..3, AppDrawerModel.matchRange(name, "cafe"))
        val r = AppDrawerModel.matchRange(name, "e\u0301")!!
        assertEquals("e\u0301", name.substring(r.first, r.last + 1))
    }

    @Test fun matchRangeAgreesWithTheFilter() {
        val apps = listOf(AppInfo("Notes", "b.notes"), AppInfo("Safari", "b.safari"))
        for (q in listOf("", "no", "SAF", "x", " ari ")) {
            val listed = AppDrawerModel.closedApps(apps, emptyList(), q).map { it.name }
            val matching = apps.map { it.name }.filter { q.isBlank() || AppDrawerModel.matchRange(it, q) != null }
            assertEquals(matching, listed)
        }
    }
}
