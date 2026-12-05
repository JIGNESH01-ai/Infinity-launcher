package net.kdt.pojavlaunch.infinity.core

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ZipBackupHelper {

    fun zipDirectory(sourceDir: File, destStream: OutputStream, includeRootFolder: Boolean = false) {
        ZipOutputStream(BufferedOutputStream(destStream)).use { zos ->
            val basePrefix = if (includeRootFolder) "${sourceDir.name}/" else ""
            addToZip(sourceDir, basePrefix, zos)
        }
    }

    fun zipFiles(files: List<File>, destFile: File) {
        destFile.parentFile?.mkdirs()
        ZipOutputStream(BufferedOutputStream(FileOutputStream(destFile))).use { zos ->
            val buf = ByteArray(16384)
            for (f in files) {
                if (!f.exists()) continue
                if (f.isDirectory) {
                    addToZip(f, "${f.name}/", zos)
                } else {
                    zos.putNextEntry(ZipEntry(f.name))
                    FileInputStream(f).use { fis ->
                        var r: Int
                        while (fis.read(buf).also { r = it } != -1) {
                            zos.write(buf, 0, r)
                        }
                    }
                    zos.closeEntry()
                }
            }
        }
    }

    fun zipDirectoryToFile(sourceDir: File, destFile: File, includeRootFolder: Boolean = false) {
        destFile.parentFile?.mkdirs()
        FileOutputStream(destFile).use { fos ->
            zipDirectory(sourceDir, fos, includeRootFolder)
        }
    }

    private fun addToZip(dir: File, prefix: String, zos: ZipOutputStream) {
        val children = dir.listFiles() ?: return
        val buf = ByteArray(16384)
        for (child in children) {
            val entryName = prefix + child.name
            if (child.isDirectory) {
                zos.putNextEntry(ZipEntry("$entryName/"))
                zos.closeEntry()
                addToZip(child, "$entryName/", zos)
            } else if (child.isFile && child.canRead()) {
                zos.putNextEntry(ZipEntry(entryName))
                FileInputStream(child).use { fis ->
                    var r: Int
                    while (fis.read(buf).also { r = it } != -1) {
                        zos.write(buf, 0, r)
                    }
                }
                zos.closeEntry()
            }
        }
    }

    /** Extracts a ZIP stream safely with Zip-Slip path traversal protection. */
    fun unzipSafely(inputStream: InputStream, destDir: File, maxEntries: Int = 20000): Int {
        if (!destDir.exists() && !destDir.mkdirs()) {
            throw IOException("Cannot create target directory: ${destDir.absolutePath}")
        }
        val destCanonical = destDir.canonicalPath + File.separator
        var count = 0
        val buf = ByteArray(16384)
        ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                count++
                if (count > maxEntries) throw IOException("ZIP archive exceeds safe entry limit ($maxEntries)")
                val name = entry.name.replace('\\', '/')
                val outFile = File(destDir, name)
                val outCanonical = outFile.canonicalPath
                if (!outCanonical.startsWith(destCanonical) && outCanonical != destDir.canonicalPath) {
                    throw IOException("Blocked unsafe ZIP entry path: $name")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        var r: Int
                        while (zis.read(buf).also { r = it } != -1) {
                            fos.write(buf, 0, r)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return count
    }

    fun isValidZipHeader(file: File): Boolean {
        if (!file.isFile || file.length() < 4) return false
        return try {
            FileInputStream(file).use { fis ->
                val header = ByteArray(4)
                fis.read(header) == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    (header[2] == 0x03.toByte() || header[2] == 0x05.toByte())
            }
        } catch (_: Exception) {
            false
        }
    }
}
