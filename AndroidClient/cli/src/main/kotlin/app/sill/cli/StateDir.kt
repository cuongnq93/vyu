package app.sill.cli

import app.sill.protocol.model.WireJson
import app.sill.protocol.tls.OwnerOnlyFiles
import app.sill.protocol.tls.SoftwareCredentials
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** A Mac this client paired with: its pin, and where it was paired. */
@Serializable
data class SavedMacRecord(
    val macID: String,
    /** base64url of the Mac's SPKI fingerprint. */
    val fingerprint: String,
    val name: String,
    /** base64url of the 32-byte recognition key. */
    val recognitionKey: String,
    val host: String,
    val port: Int,
)

/** The client's own key and saved Macs, in one folder only its owner reads (OwnerOnlyFiles: the folder 0700, each file 0600). */
class StateDir(val dir: File) {
    val credentials: SoftwareCredentials by lazy { SoftwareCredentials.loadOrCreate(dir) }
    private val macsFile = File(dir, "macs.json")
    private val serializer = ListSerializer(SavedMacRecord.serializer())

    fun macs(): List<SavedMacRecord> =
        if (macsFile.exists()) WireJson.decode(serializer, macsFile.readBytes()) ?: emptyList() else emptyList()

    fun save(record: SavedMacRecord) {
        OwnerOnlyFiles.directory(dir)
        val all = macs().filter { it.macID != record.macID } + record
        // Owner-only too: each record holds a recognition key.
        val temp = File(dir, "macs.json.tmp")
        OwnerOnlyFiles.write(temp, WireJson.encode(serializer, all))
        if (!temp.renameTo(macsFile)) error("could not save $macsFile")
    }
}
