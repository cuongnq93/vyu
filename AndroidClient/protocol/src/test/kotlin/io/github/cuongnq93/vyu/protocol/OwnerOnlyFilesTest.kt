package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.tls.OwnerOnlyFiles
import io.github.cuongnq93.vyu.protocol.tls.SoftwareCredentials
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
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

    @Test fun aLinkAtTheNameIsReplacedAndWhatItPointsToIsLeftAlone() {
        val elsewhere = temp.newFile("elsewhere")
        elsewhere.writeBytes(byteArrayOf(5, 5))
        Files.setPosixFilePermissions(elsewhere.toPath(), PosixFilePermissions.fromString("rw-r--r--"))
        val dir = temp.newFolder("state")
        val key = File(dir, "device-key.pk8")
        Files.createSymbolicLink(key.toPath(), elsewhere.toPath())
        OwnerOnlyFiles.write(key, byteArrayOf(1, 2, 3))
        assertFalse(Files.isSymbolicLink(key.toPath()))
        assertEquals("rw-------", mode(key))
        assertArrayEquals(byteArrayOf(1, 2, 3), key.readBytes())
        assertArrayEquals(byteArrayOf(5, 5), elsewhere.readBytes())
        assertEquals("rw-r--r--", mode(elsewhere))
    }

    @Test fun noTemporaryFileIsLeftBehind() {
        val dir = temp.newFolder("state")
        OwnerOnlyFiles.write(File(dir, "macs.json"), byteArrayOf(1))
        OwnerOnlyFiles.write(File(dir, "macs.json"), ByteArray(70_000) { 2 })
        OwnerOnlyFiles.write(File(dir, "key"), byteArrayOf(3), posix = false)
        assertEquals(listOf("key", "macs.json"), dir.list()!!.sorted())
        assertEquals(70_000, File(dir, "macs.json").length())
    }

    @Test fun aFailedWriteLeavesTheOldFileAndNoTemporaryOne() {
        val dir = temp.newFolder("state")
        val f = File(dir, "macs.json")
        OwnerOnlyFiles.write(f, byteArrayOf(1, 2))
        // A folder where the file is: the move fails, the old bytes elsewhere untouched, the temporary file gone.
        val blocked = File(dir, "blocked").also { it.mkdir(); File(it, "inside").writeText("x") }
        try {
            OwnerOnlyFiles.write(blocked, byteArrayOf(9))
            fail("a write over a folder that is not empty succeeded")
        } catch (e: java.io.IOException) {
            // As expected.
        }
        assertArrayEquals(byteArrayOf(1, 2), f.readBytes())
        assertEquals(listOf("blocked", "macs.json"), dir.list()!!.sorted())
    }
}
