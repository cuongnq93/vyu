package io.github.cuongnq93.vyu.protocol.pairing

import io.github.cuongnq93.vyu.protocol.model.MacInfo
import io.github.cuongnq93.vyu.protocol.model.SignedMacInfo
import io.github.cuongnq93.vyu.protocol.model.WireJson
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Kind 18's check (Remote.swift's SignedMacInfo.verified). */
object MacInfoSignature {
    class Verified(val info: MacInfo, val fingerprint: ByteArray)

    /**
     * The MacInfo and the fingerprint of the key that signed it, when the signature verifies over
     * the exact `info` bytes, the key is a P-256 point, the JSON decodes and its macID is that key's
     * Mac ID. The caller also requires the fingerprint to be its pin and the connection's own key.
     */
    fun verify(signed: SignedMacInfo): Verified? {
        val decoder = Base64.getDecoder()
        val bytes: ByteArray
        val point: ByteArray
        val signature: ByteArray
        try {
            bytes = decoder.decode(signed.info)
            point = decoder.decode(signed.key)
            signature = decoder.decode(signed.sig)
        } catch (e: IllegalArgumentException) {
            return null
        }
        if (point.size != 65 || point[0] != 4.toByte()) return null
        val ok = try {
            val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Spki.der(point)))
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(bytes)
                verify(signature)
            }
        } catch (e: GeneralSecurityException) {
            false
        }
        if (!ok) return null
        val info = WireJson.decode(MacInfo.serializer(), bytes) ?: return null
        val fp = Spki.fingerprint(point)
        if (info.macID != MacId.make(fp)) return null
        return Verified(info, fp)
    }
}
