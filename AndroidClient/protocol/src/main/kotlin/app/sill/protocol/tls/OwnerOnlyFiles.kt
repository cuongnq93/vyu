package app.sill.protocol.tls

import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

/**
 * Folders and files only their owner can read (the security review of 2026-11-08, I2): a folder made
 * 0700 and a file 0600 as each is created, so a private key is never readable by anyone else, not
 * for an instant between its write and a chmod. Where the file system has no POSIX permissions
 * (Windows), File's owner-only flags are set right after instead, as they always were.
 */
object OwnerOnlyFiles {
    private val FOLDER = PosixFilePermissions.fromString("rwx------")
    private val FILE = PosixFilePermissions.fromString("rw-------")

    /** [dir], and each missing folder above it, made owner-only; one that exists already is left as it is. */
    fun directory(dir: File) = directory(dir, posix())

    /** [bytes] as the whole of [file], made anew owner-only (one already there is replaced); its folder must exist. */
    fun write(file: File, bytes: ByteArray) = write(file, bytes, posix())

    internal fun directory(dir: File, posix: Boolean) {
        if (dir.isDirectory) return
        if (posix) {
            try {
                Files.createDirectories(dir.toPath(), PosixFilePermissions.asFileAttribute(FOLDER))
                return
            } catch (e: UnsupportedOperationException) {
                // This folder's file system has no POSIX permissions after all: as below.
            }
        }
        val missing = generateSequence(dir.absoluteFile) { it.parentFile }.takeWhile { !it.exists() }.toList()
        Files.createDirectories(dir.toPath())
        for (folder in missing) ownerOnly(folder, folder = true)
    }

    internal fun write(file: File, bytes: ByteArray, posix: Boolean) {
        val path = file.toPath()
        Files.deleteIfExists(path)
        var made = false
        if (posix) {
            try {
                Files.createFile(path, PosixFilePermissions.asFileAttribute(FILE))
                made = true
            } catch (e: UnsupportedOperationException) {
                // As below.
            }
        }
        if (!made) {
            Files.createFile(path)
            ownerOnly(file, folder = false)
        }
        Files.write(path, bytes)
    }

    /** Whether the default file system takes POSIX permissions (macOS, Linux; not Windows). */
    private fun posix(): Boolean = "posix" in FileSystems.getDefault().supportedFileAttributeViews()

    private fun ownerOnly(f: File, folder: Boolean) {
        f.setReadable(false, false)
        f.setReadable(true, true)
        f.setWritable(false, false)
        f.setWritable(true, true)
        if (folder) {
            f.setExecutable(false, false)
            f.setExecutable(true, true)
        }
    }
}
