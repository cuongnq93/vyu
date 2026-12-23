package io.github.cuongnq93.vyu.protocol.tls

import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID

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

    /** [bytes] as the whole of [file], made anew owner-only (one already there, or a link at its name, is replaced at once); its folder must exist. */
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

    /**
     * The bytes go into a new file beside [file], made with nothing there before it (CREATE_NEW: a
     * link put at its name makes it fail, it never follows one) and owner-only as it is made, through
     * one channel; that file then replaces [file] in one atomic move, which replaces a link at
     * [file]'s name, never what it points to. Without POSIX, the new file is made owner-only with
     * File's flags before any byte goes in.
     */
    internal fun write(file: File, bytes: ByteArray, posix: Boolean) {
        val path = file.toPath()
        val temp = path.resolveSibling("${file.name}.${UUID.randomUUID()}.tmp")
        try {
            val options = setOf(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
            var made: SeekableByteChannel? = null
            if (posix) {
                try {
                    made = Files.newByteChannel(temp, options, PosixFilePermissions.asFileAttribute(FILE))
                } catch (e: UnsupportedOperationException) {
                    // This file's store has no POSIX permissions after all: as below.
                }
            }
            val channel = made ?: Files.newByteChannel(temp, options).also { ownerOnly(temp.toFile(), folder = false) }
            channel.use {
                val buffer = ByteBuffer.wrap(bytes)
                while (buffer.hasRemaining()) it.write(buffer)
            }
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temp)
        }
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
