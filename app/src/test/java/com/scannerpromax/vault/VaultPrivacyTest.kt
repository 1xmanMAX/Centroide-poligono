package com.scannerpromax.vault

import com.scannerpromax.data.VaultVisibility
import com.scannerpromax.domain.Document
import com.scannerpromax.domain.Page
import com.scannerpromax.ui.home.homeSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** La Bóveda no se filtra: listas, búsqueda, integración (PinDesk/ACTION_EDIT), copias de seguridad y política. */
class VaultPrivacyTest {
    private fun read(vararg candidates: String) = candidates.map(::File).first { it.isFile }.readText()

    private fun doc(id: String, title: String, ocr: String? = null) = Document(
        id = id, title = title, createdAt = 1, updatedAt = 1,
        pages = listOf(Page(id = "p", originalFile = "o.jpg", width = 1, height = 1, ocrText = ocr)),
    )

    @Test fun pendientesNoSalenEnListaNiBusquedaNiIntegracion() {
        val all = listOf(doc("a", "Factura luz"), doc("dni", "DNI Juan", ocr = "REPUBLICA DEL PERU 12345678"))
        val pending = setOf("dni")
        val listed = VaultVisibility.listed(all, pending)
        assertEquals(listOf("a"), listed.map { it.id })
        assertTrue(homeSearch(listed, "12345678").isEmpty())
        assertTrue(homeSearch(listed, "DNI").isEmpty())
        assertEquals(1, homeSearch(listed, "factura").size)
        // Sin pendientes, la búsqueda sí lo encuentra (el filtro es lo que lo oculta).
        assertEquals(1, homeSearch(VaultVisibility.listed(all, emptySet()), "12345678").size)
        assertNull(VaultVisibility.forIntegration(all[1], pending))
        assertNotNull(VaultVisibility.forIntegration(all[0], pending))
        assertNull(VaultVisibility.forIntegration(null, pending))
    }

    @Test fun pantallasUsanLaListaVisible() {
        val home = read("src/main/java/com/scannerpromax/ui/home/HomeScreen.kt", "app/src/main/java/com/scannerpromax/ui/home/HomeScreen.kt")
        assertTrue(home.contains("container.documents.listed.collectAsStateWithLifecycle()"))
        assertFalse(home.contains("container.documents.documents.collectAsStateWithLifecycle()"))
        val picker = read("src/main/java/com/scannerpromax/ui/album/BackgroundPicker.kt", "app/src/main/java/com/scannerpromax/ui/album/BackgroundPicker.kt")
        assertFalse(picker.contains("documents.documents.collectAsStateWithLifecycle()"))
        // Integración con otras apps (PinDesk usa ACTION_EDIT con el id): nunca un documento de la Bóveda.
        val scan = read("src/main/java/com/scannerpromax/ScanForResultActivity.kt", "app/src/main/java/com/scannerpromax/ScanForResultActivity.kt")
        assertEquals(2, Regex("getForIntegration\\(").findAll(scan).count())
        assertFalse(scan.contains("container.documents.get("))
        // Proveedor de archivos: la carpeta de la Bóveda (files/vault) nunca se expone.
        val paths = read("src/main/res/xml/file_paths.xml", "app/src/main/res/xml/file_paths.xml")
        assertFalse(paths.contains("vault"))
        assertFalse(Regex("<files-path[^>]*path=\"\\.?/?\"").containsMatchIn(paths))
    }

    private fun excludes(xml: String, section: String?): List<String> {
        val dom = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream())
        val scope = if (section == null) dom.documentElement else dom.getElementsByTagName(section).item(0) as org.w3c.dom.Element
        val nodes = scope.getElementsByTagName("exclude")
        return (0 until nodes.length).map { nodes.item(it) as org.w3c.dom.Element }
            .filter { it.getAttribute("domain") == "file" }.map { it.getAttribute("path") }
    }

    @Test fun bovedaExcluidaDeLasCopiasDeSeguridad() {
        val full = read("src/main/res/xml/backup_rules.xml", "app/src/main/res/xml/backup_rules.xml")
        val extraction = read("src/main/res/xml/data_extraction_rules.xml", "app/src/main/res/xml/data_extraction_rules.xml")
        for (paths in listOf(excludes(full, null), excludes(extraction, "cloud-backup"), excludes(extraction, "device-transfer"))) {
            assertTrue(paths.toString(), "vault/" in paths)
            assertTrue(paths.toString(), "vault_restore/" in paths)
        }
        assertEquals(VaultManager.VAULT_DIR + "/", "vault/")
        assertEquals(VaultManager.RESTORE_DIR + "/", "vault_restore/")
        val manifest = read("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("android:fullBackupContent=\"@xml/backup_rules\""))
        assertTrue(manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))
    }

    @Test fun politicaDeClaves() {
        // Solo huella: por uso, invalidada al registrar una huella nueva (quien sepa el PIN no puede añadir la suya).
        for (sdk in listOf(24, 28, 29, 30, 34)) {
            val p = KeyPolicy.of(sdk, allowDeviceCredential = false)
            assertTrue(p.perUse)
            assertTrue(p.invalidatedByBiometricEnrollment)
            assertEquals(KeyPolicy.BIOMETRIC_STRONG, p.promptAuthenticators)
            assertEquals(0, p.timeoutSeconds)
        }
        // Huella o PIN en Android 11+: por uso con CryptoObject para ambos.
        val p30 = KeyPolicy.of(30, allowDeviceCredential = true)
        assertTrue(p30.perUse)
        assertFalse(p30.invalidatedByBiometricEnrollment)
        assertEquals(KeyPolicy.BIOMETRIC_STRONG or KeyPolicy.DEVICE_CREDENTIAL, p30.promptAuthenticators)
        assertEquals(KeyPolicy.AUTH_BIOMETRIC_STRONG or KeyPolicy.AUTH_DEVICE_CREDENTIAL, p30.keystoreAuthTypes)
        // Android 7-10 con PIN: ventana corta; en 9-10 androidx.biometric no admite STRONG|CREDENTIAL.
        val p29 = KeyPolicy.of(29, allowDeviceCredential = true)
        assertFalse(p29.perUse)
        assertTrue(p29.timeoutSeconds in 1..30)
        assertEquals(KeyPolicy.BIOMETRIC_WEAK or KeyPolicy.DEVICE_CREDENTIAL, p29.promptAuthenticators)
        assertEquals(KeyPolicy.BIOMETRIC_STRONG or KeyPolicy.DEVICE_CREDENTIAL, KeyPolicy.of(26, true).promptAuthenticators)
        // Constantes iguales a las de Android / androidx.
        assertEquals(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG, KeyPolicy.BIOMETRIC_STRONG)
        assertEquals(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK, KeyPolicy.BIOMETRIC_WEAK)
        assertEquals(androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL, KeyPolicy.DEVICE_CREDENTIAL)
    }

    /** Biometría y Keystore son aptos para Google Play: sin permisos nuevos sensibles en el manifiesto. */
    @Test fun aptaParaPlay() {
        val manifest = read("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml")
        assertFalse(manifest.contains("MANAGE_EXTERNAL_STORAGE"))
        assertFalse(manifest.contains("QUERY_ALL_PACKAGES"))
        assertFalse(manifest.contains("BIND_ACCESSIBILITY_SERVICE"))
    }
}
