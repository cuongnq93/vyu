package app.sill.protocol

import app.sill.protocol.tls.OwnerOnlyFiles
import app.sill.protocol.tls.SoftwareCredentials
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OwnerOnlyFilesTest {
    @get:Rule val temp = TemporaryFolder()

    @Before fun posixOnly() = assumeTrue("posix" in FileSystems.getDefault().supportedFileAttributeViews())

    private fun mode(f: File): String = PosixFilePermissions.toString(Files.getPosixFilePermissions(f.toPath()))

    @Test fun theCliKeysFolderAndFilesAreTheOwnersFromTheirCreation() {
        val parent = File(temp.root, "state")
        val dir = File(parent, "device")
        val first = SoftwareCredentials.loadOrCreate(dir)
        assertEquals("rwx------", mode(parent))
        assertEquals("rwx------", mode(dir))
        assertEquals("rw-------", mode(File(dir, "device-key.pk8")))
        assertEquals("rw-------", mode(File(dir, "device-key.spki")))
        // Kept: the same key the next time.
        assertArrayEquals(first.fingerprint, SoftwareCredentials.loadOrCreate(dir).fingerprint)
    }

    @Test fun aFileIsMadeAnewOwnerOnlyWithItsBytes() {
        val f = temp.newFile("macs.json.tmp")
        Files.setPosixFilePermissions(f.toPath(), PosixFilePermissions.fromString("rw-r--r--"))
        f.writeBytes(ByteArray(100) { 7 })
        OwnerOnlyFiles.write(f, byteArrayOf(1, 2, 3))
        assertEquals("rw-------", mode(f))
        assertArrayEquals(byteArrayOf(1, 2, 3), f.readBytes())
    }

    @Test fun aFolderThatExistsIsLeftAsItIs() {
        val dir = temp.newFolder("chosen")
        Files.setPosixFilePermissions(dir.toPath(), PosixFilePermissions.fromString("rwxr-xr-x"))
        OwnerOnlyFiles.directory(dir)
        assertEquals("rwxr-xr-x", mode(dir))
    }

    @Test fun withoutPosixTheFilesFlagsMakeThemTheOwnersAfter() {
        val dir = File(temp.root, "a/b")
        OwnerOnlyFiles.directory(dir, posix = false)
        assertEquals("rwx------", mode(dir))
        assertEquals("rwx------", mode(dir.parentFile))
        val f = File(dir, "key")
        OwnerOnlyFiles.write(f, byteArrayOf(9), posix = false)
        assertEquals("rw-------", mode(f))
        assertArrayEquals(byteArrayOf(9), f.readBytes())
    }
}
