package com.example.zerohaus

import com.example.zerohaus.UserInterface.ALTO_TARJETA
import com.example.zerohaus.UserInterface.pasoTarjetas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Las mejoras del PDF caben todas en la página, también con factura. */
class PasoTarjetasPdfTest {
    @Test
    fun `ocho mejoras con factura caben sobre el pie`() {
        // Con factura las tarjetas empiezan en 384; el aviso ocupa hasta tres líneas de 8 pt
        for (altoAviso in listOf(10f, 20f, 30f)) {
            val alto = 842f - 22f - altoAviso - 384f
            val paso = pasoTarjetas(alto, 8)
            assertTrue(7 * paso + ALTO_TARJETA <= alto)
            assertTrue(paso > ALTO_TARJETA)
        }
    }

    @Test
    fun `con pocas mejoras se mantiene la separación normal`() {
        assertEquals(56f, pasoTarjetas(400f, 1), 0f)
        assertEquals(56f, pasoTarjetas(400f, 3), 0f)
    }
}
