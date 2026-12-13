package com.scannerpromax.ui.camera

import com.scannerpromax.ui.camera.PreviewWatchdog.Decision
import com.scannerpromax.ui.camera.PreviewWatchdog.Estado
import org.junit.Assert.assertEquals
import org.junit.Test

/** Vigilante de la vista previa: plan B si no llega imagen, rendirse sin más configuraciones, tiempo solo activo. */
class PreviewWatchdogTest {
    private fun run(w: PreviewWatchdog, from: Long, to: Long, activo: Boolean = true): Decision {
        var t = from
        while (t <= to) { val d = w.tick(t, activo); if (d != Decision.NADA) return d; t += 500 }
        return Decision.NADA
    }

    @Test fun sinImagenConPlanBDecidePlanBTrasElTiempo() {
        val w = PreviewWatchdog(3_500)
        w.enlazado(hayPlanB = true)
        assertEquals(Decision.NADA, run(w, 0, 3_000))
        assertEquals(Decision.PLAN_B, run(w, 3_500, 6_000))
        assertEquals(1, w.planesB)
    }

    @Test fun conImagenNoHaceNada() {
        val w = PreviewWatchdog(3_500)
        w.enlazado(true)
        w.tick(0, true); w.tick(1_000, true)
        w.emitiendo()
        assertEquals(Decision.NADA, run(w, 1_500, 20_000))
        assertEquals(Estado.EMITIENDO, w.estado)
    }

    @Test fun sinPlanBSeRindeYQuedaRendido() {
        val w = PreviewWatchdog(3_000)
        w.enlazado(hayPlanB = false)
        assertEquals(Decision.RENDIRSE, run(w, 0, 10_000))
        assertEquals(Estado.RENDIDO, w.estado)
        assertEquals(Decision.NADA, run(w, 10_000, 20_000))
    }

    @Test fun elTiempoEnSegundoPlanoNoCuenta() {
        val w = PreviewWatchdog(3_000)
        w.enlazado(true)
        assertEquals(Decision.NADA, run(w, 0, 60_000, activo = false))
        // vuelve al primer plano: cuenta desde cero
        assertEquals(Decision.NADA, run(w, 60_500, 62_500))
        assertEquals(Decision.PLAN_B, run(w, 63_000, 66_000))
    }

    @Test fun imagenDetenidaYNoVuelveTrasVolverDeOtraApp() {
        val w = PreviewWatchdog(3_000)
        w.enlazado(true); w.emitiendo()
        w.detenida() // la app pasa a segundo plano (cámara del teléfono)
        assertEquals(Estado.ESPERANDO, w.estado)
        assertEquals(Decision.NADA, run(w, 0, 30_000, activo = false))
        assertEquals(Decision.PLAN_B, run(w, 30_500, 40_000))
    }

    @Test fun errorGraveDecideAlMomentoYOcupadaReiniciaLaCuenta() {
        val w = PreviewWatchdog(3_000)
        w.enlazado(true)
        run(w, 0, 2_500)
        w.ocupada()
        assertEquals(Decision.NADA, run(w, 3_000, 5_000))
        assertEquals(Decision.PLAN_B, w.errorGrave())
        // tras el plan B (nuevo enlace sin más planes) un error grave se rinde
        w.enlazado(false)
        assertEquals(Decision.RENDIRSE, w.errorGrave())
    }

    @Test fun reintentarVuelveAEsperar() {
        val w = PreviewWatchdog(3_000)
        w.enlazado(false)
        run(w, 0, 5_000)
        w.reiniciar()
        assertEquals(Estado.INACTIVO, w.estado)
        w.enlazado(false)
        assertEquals(Estado.ESPERANDO, w.estado)
    }
}
