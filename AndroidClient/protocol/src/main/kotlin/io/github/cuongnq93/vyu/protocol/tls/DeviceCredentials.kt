package io.github.cuongnq93.vyu.protocol.tls

import java.security.PrivateKey
import java.security.cert.X509Certificate

/** This device's P-256 key and the self-signed certificate TLS presents. The Mac pins the key, nothing else. */
interface DeviceCredentials {
    val certificate: X509Certificate
    val privateKey: PrivateKey

    /** SHA-256 of this device's SPKI: what the Mac pins. */
    val fingerprint: ByteArray
}
