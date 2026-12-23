package io.github.cuongnq93.vyu.protocol.saved

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The saved Macs in `files/saved-macs.json`, written atomically: a temporary file, then a rename over the old one. */
class SavedMacsFile(dir: File) {
    private val file = File(dir, NAME)
    private val temporary = File(dir, "$NAME.tmp")

    @Serializable
    private data class Contents(val v: Int, val macs: List<SavedMac>)

    /** What is saved; nothing for a missing or unreadable file (those Macs pair again rather than crash the app). */
    fun load(): SavedMacs = try {
        if (!file.exists()) SavedMacs() else SavedMacs(json.decodeFromString(Contents.serializer(), file.readText(Charsets.UTF_8)).macs)
    } catch (e: IOException) {
        SavedMacs()
    } catch (e: IllegalArgumentException) {
        // SerializationException is an IllegalArgumentException.
        SavedMacs()
    }

    @Synchronized
    fun save(macs: SavedMacs) {
        FileOutputStream(temporary).use { out ->
            out.write(json.encodeToString(Contents.serializer(), Contents(VERSION, macs.macs)).toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    /** Forgets every Mac: this device's key is new, so none of them knows it. */
    @Synchronized
    fun delete() {
        file.delete()
        temporary.delete()
    }

    companion object {
        const val NAME = "saved-macs.json"
        private const val VERSION = 1
        private val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = false
        }
    }
}
