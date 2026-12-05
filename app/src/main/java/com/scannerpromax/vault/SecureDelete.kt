package com.scannerpromax.vault

import java.io.File
import java.io.RandomAccessFile

/**
 * Borrado «seguro» de archivos sin cifrar: sobrescribe con ceros, fsync y borra. En memoria flash (FTL, nivelación de
 * desgaste) no garantiza que el bloque físico antiguo desaparezca, pero Android cifra el almacenamiento (FBE/FDE) y,
 * sin la clave del usuario, esos bloques huérfanos no se leen. Es la mejor aproximación posible desde una app.
 */
object SecureDelete {
    private const val BUF = 64 * 1024

    fun wipe(f: File): Boolean {
        if (!f.exists()) return true
        if (f.isFile) runCatching {
            RandomAccessFile(f, "rw").use { raf ->
                val zeros = ByteArray(BUF)
                var left = raf.length()
                raf.seek(0)
                while (left > 0) {
                    val n = minOf(left, BUF.toLong()).toInt()
                    raf.write(zeros, 0, n)
                    left -= n
                }
                runCatching { raf.fd.sync() }
            }
        }
        return f.delete()
    }

    /** Borra [dir] entero (archivos sobrescritos). */
    fun wipeTree(dir: File): Boolean {
        if (!dir.exists()) return true
        if (dir.isFile) return wipe(dir)
        dir.listFiles()?.forEach { if (it.isDirectory) wipeTree(it) else wipe(it) }
        return dir.delete()
    }

    /** Vacía [dir] (lo deja creado). */
    fun wipeContents(dir: File) {
        dir.listFiles()?.forEach { if (it.isDirectory) wipeTree(it) else wipe(it) }
    }
}
