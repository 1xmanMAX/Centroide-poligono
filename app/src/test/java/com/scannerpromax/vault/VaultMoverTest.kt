package com.scannerpromax.vault

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Mover a la Bóveda / Sacar / escaneos pendientes, con una lista de documentos falsa en disco. */
class VaultMoverTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Lista normal de documentos: carpetas en documents/ID con doc.json, procesado, miniatura, OCR y caché de Coil. */
    inner class FakeSource : VaultDocSource {
        val root = File(tmp.root, "files/documents")
        val coilCache = File(tmp.root, "cache/coil")
        val pending = mutableSetOf<String>()
        val purged = mutableListOf<String>()

        fun add(id: String, title: String, pages: Int = 1, pendingVault: Boolean = false): File {
            val d = File(root, id)
            File(d, "processed").mkdirs(); File(d, "thumb").mkdirs(); File(d, "original").mkdirs()
            File(d, "doc.json").writeText("""{"id":"$id","title":"$title","createdAt":1,"updatedAt":1}""")
            repeat(pages) { i ->
                File(d, "original/p$i.jpg").writeBytes(ByteArray(10_000) { (i + 1).toByte() })
                File(d, "processed/p$i.jpg").writeBytes(ByteArray(8_000) { (i + 2).toByte() })
                File(d, "thumb/p$i.jpg").writeBytes(ByteArray(900) { (i + 3).toByte() })
            }
            if (pendingVault) {
                File(d, ".vault_pending").writeText("1")
                pending += id
            }
            File(coilCache, "$id-thumb").apply { parentFile!!.mkdirs(); writeText("cache") }
            return d
        }

        override suspend fun prepare(docId: String): PreparedDoc? {
            val d = File(root, docId)
            if (!d.isDirectory) return null
            val n = File(d, "processed").listFiles().orEmpty().size
            val title = Regex("\"title\":\"([^\"]*)\"").find(File(d, "doc.json").readText())!!.groupValues[1]
            return PreparedDoc(docId, title, "DOCUMENT", d, (0 until n).map { VaultPage("processed/p$it.jpg", "thumb/p$it.jpg") })
        }

        override suspend fun purge(docId: String) {
            SecureDelete.wipeTree(File(root, docId))
            File(coilCache, "$docId-thumb").delete()
            pending -= docId
            purged += docId
        }

        override suspend fun adopt(staging: File): String {
            val id = Regex("\"id\":\"([^\"]*)\"").find(File(staging, "doc.json").readText())!!.groupValues[1]
            File(staging, ".vault_pending").delete()
            assertTrue(staging.renameTo(File(root, id)))
            return id
        }

        override fun pendingIds(): Set<String> = pending.toSet()
        override fun skip(relPath: String): Boolean = relPath == ".vault_pending"
    }

    private val master = MemMasterKey()
    private fun unlockedStore() = VaultStore(File(tmp.root, "files/vault"), File(tmp.root, "cache/vault_tmp")).also {
        it.create(master.enc(), "a", KeyPolicy.of(34, true), null)
    }

    @Test fun moverEliminaElOriginalYSusMiniaturas() = runBlocking {
        val src = FakeSource()
        val dir = src.add("doc1", "Pasaporte de Ana", pages = 2)
        val originalThumb = File(dir, "thumb/p1.jpg").readBytes()
        val store = unlockedStore()
        val mover = VaultMover(store, src, File(tmp.root, "files/vault_restore"))

        val item = mover.moveToVault("doc1")

        assertFalse("la carpeta sin cifrar debe desaparecer", dir.exists())
        assertFalse("y su miniatura en caché", File(src.coilCache, "doc1-thumb").exists())
        assertEquals(listOf("doc1"), src.purged)
        assertEquals(VaultCategory.PASAPORTE.key, item.category)
        assertEquals(2, item.pages.size)
        assertTrue("doc.json" in item.files && "original/p0.jpg" in item.files && "thumb/p1.jpg" in item.files)
        assertArrayEquals(originalThumb, store.readBytes(item.id, "thumb/p1.jpg"))
        // Nada del documento quedó sin cifrar en disco.
        assertTrue(File(tmp.root, "files").walkTopDown().filter { it.isFile }.none { it.readBytes().toString(Charsets.ISO_8859_1).contains("Pasaporte de Ana") })
    }

    @Test fun bloqueadaNoMueveNiBorraNada() = runBlocking {
        val src = FakeSource()
        val dir = src.add("doc1", "DNI")
        val store = unlockedStore().apply { lock() }
        try {
            VaultMover(store, src, File(tmp.root, "r")).moveToVault("doc1"); fail()
        } catch (_: VaultLockedException) {
        }
        assertTrue(dir.exists())
        assertTrue(src.purged.isEmpty())
    }

    @Test fun sacarDeLaBovedaDevuelveElDocumento() = runBlocking {
        val src = FakeSource()
        val dir = src.add("doc1", "Contrato", pages = 1)
        val before = dir.walkTopDown().filter { it.isFile }.associate { it.relativeTo(dir).path to it.readBytes().toList() }
        val store = unlockedStore()
        val mover = VaultMover(store, src, File(tmp.root, "files/vault_restore"))
        val item = mover.moveToVault("doc1")
        val id = mover.restore(item.id)
        assertEquals("doc1", id)
        val after = dir.walkTopDown().filter { it.isFile }.associate { it.relativeTo(dir).path to it.readBytes().toList() }
        assertEquals(before, after)
        assertTrue(store.items.value.isEmpty())
        assertTrue("sin restos descifrados", File(tmp.root, "files/vault_restore").listFiles().orEmpty().isEmpty())
    }

    @Test fun escaneosPendientesSeCifranYLosVaciosSeDescartan() = runBlocking {
        val src = FakeSource()
        val scanned = src.add("scan1", "Escaneo DNI", pages = 1, pendingVault = true)
        val empty = src.add("scan2", "Vacío", pages = 0, pendingVault = true)
        val normal = src.add("doc3", "Factura")
        val store = unlockedStore()
        val n = VaultMover(store, src, File(tmp.root, "r")).importPending()
        assertEquals(1, n)
        assertFalse(scanned.exists())
        assertFalse(empty.exists())
        assertTrue("los documentos normales no se tocan", normal.exists())
        assertTrue(src.pending.isEmpty())
        val item = store.items.value.single()
        assertFalse("la marca interna no se guarda", ".vault_pending" in item.files)
        // Bloqueada: los pendientes esperan (no se pierden).
        src.add("scan4", "Otro", pendingVault = true)
        store.lock()
        assertEquals(0, VaultMover(store, src, File(tmp.root, "r")).importPending())
        assertTrue(File(src.root, "scan4").exists())
    }
}
