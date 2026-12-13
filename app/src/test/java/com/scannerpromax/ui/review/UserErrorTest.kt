package com.scannerpromax.ui.review

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException

class UserErrorTest {
    @Test fun mensajesPropiosSeMantienen() {
        assertEquals("El PDF está protegido", UserError.message(IllegalStateException("El PDF está protegido"), "x"))
    }

    @Test fun erroresDelSistemaEnEspanol() {
        assertEquals("No queda espacio en el teléfono. Libera espacio y vuelve a intentarlo.",
            UserError.message(IOException("write failed: ENOSPC (No space left on device)"), "No se pudo guardar"))
        assertEquals("No se encontró el archivo.", UserError.message(FileNotFoundException("/x: open failed"), "f"))
        assertEquals("Falta permiso para acceder al archivo.", UserError.message(SecurityException("Permission Denial"), "f"))
        assertEquals("No hay memoria suficiente. Cierra otras apps o prueba con menos páginas.",
            UserError.message(RuntimeException("wrap", OutOfMemoryError()), "f"))
        assertEquals("No se pudo", UserError.message(NullPointerException("Attempt to invoke virtual method"), "No se pudo"))
    }
}
