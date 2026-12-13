package com.scannerpromax.imaging

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** B40: los bucles de [Par] se abandonan al cancelarse el trabajo que los pidió. */
class ParCancellationTest {

    @Test fun sinFichaElBucleTerminaEntero() {
        val n = AtomicInteger()
        Par.forEach(200) { n.incrementAndGet() }
        assertEquals(200, n.get())
    }

    @Test fun fichaCanceladaCortaElBucleEnSerieYEnParalelo() {
        for (threads in listOf(1, 4)) {
            val old = Par.threads
            Par.threads = threads
            try {
                val stop = AtomicBoolean(false)
                val done = AtomicInteger()
                try {
                    Par.withToken({ stop.get() }) {
                        Par.forEach(10_000) { i ->
                            if (i == 20) stop.set(true)
                            Thread.sleep(1)
                            done.incrementAndGet()
                        }
                    }
                    fail("debía cancelarse (threads=$threads)")
                } catch (_: CancellationException) { }
                assertTrue("hechos ${done.get()} con $threads hilos", done.get() < 500)
                assertEquals(null, Par.currentToken)
            } finally { Par.threads = old }
        }
    }

    @Test fun cancelarLaCorrutinaCortaElProcesado() = runBlocking {
        val done = AtomicInteger()
        val d = async(Dispatchers.Default) {
            Par.cancellable { Par.forEach(100_000) { Thread.sleep(1); done.incrementAndGet() } }
        }
        delay(50)
        d.cancel()
        try { d.await(); fail("debía cancelarse") } catch (_: CancellationException) { }
        val at = done.get()
        assertTrue("siguió procesando: $at", at < 100_000)
    }
}
