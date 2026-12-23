package io.github.cuongnq93.vyu.cli

import io.github.cuongnq93.vyu.protocol.model.MacAddress
import io.github.cuongnq93.vyu.protocol.model.WireJson
import io.github.cuongnq93.vyu.protocol.policy.MacInfoAcceptance
import io.github.cuongnq93.vyu.protocol.saved.SavedMac
import io.github.cuongnq93.vyu.protocol.saved.applying
import io.github.cuongnq93.vyu.protocol.saved.hostPort
import io.github.cuongnq93.vyu.protocol.tls.OwnerOnlyFiles
import io.github.cuongnq93.vyu.protocol.tls.SoftwareCredentials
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
    /** From kind 18; older files lack these and read as the defaults. */
    val addresses: List<MacAddress> = emptyList(),
    val remotePort: Int? = null,
    val issuedAt: Double? = null,
    val form: String? = null,
) {
    /** As a SavedMac, for the protocol's rules (RemoteDialPolicy, MacInfoAcceptance): where it was paired is where it was reached. */
    fun asSavedMac(): SavedMac = SavedMac(
        macID = macID, fingerprint = fingerprint, name = name, recognitionKey = recognitionKey, pairedAt = 0.0,
        remotePort = remotePort, addresses = addresses, issuedAt = issuedAt, lastWorked = hostPort(host, port),
        worked = listOf(hostPort(host, port)), form = form,
    )

    fun applying(accepted: MacInfoAcceptance.Verdict.Accepted): SavedMacRecord {
        val next = asSavedMac().applying(accepted)
        return copy(name = next.name, addresses = next.addresses, remotePort = next.remotePort, issuedAt = next.issuedAt, form = next.form)
    }
}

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
        // Owner-only too, each record holding a recognition key; written whole and moved into place at once.
        OwnerOnlyFiles.write(macsFile, WireJson.encode(serializer, all))
    }
}
