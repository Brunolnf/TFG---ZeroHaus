package com.example.zerohaus

import com.example.zerohaus.Repositorios.AlgoritmoEnergetico
import com.example.zerohaus.Repositorios.ValorVivienda
import com.example.zerohaus.Util.AppEstado
import com.example.zerohaus.Util.Formato
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.After
import org.junit.Test

class ValorViviendaTest {

    @After
    fun restaurar() {
        AppEstado.idioma = "Español"
        AppEstado.unidadMoneda = "EUR"
    }

    @Test
    fun hayPrecioParaTodasLasProvinciasYNingunaMas() {
        assertEquals(
            AlgoritmoEnergetico.provinciasOrdenadas,
            ValorVivienda.precioM2PorProvincia.keys.sorted()
        )
    }

    @Test
    fun madridCienMetros() {
        assertEquals(
            ValorVivienda.Estimacion(minimo = 327_200, maximo = 490_800, precioM2 = 4090),
            ValorVivienda.estimar(100, "Madrid")
        )
    }

    @Test
    fun elRangoVaSinRedondear() {
        // 50 m² × 854 = 42.700
        assertEquals(
            ValorVivienda.Estimacion(minimo = 34_160, maximo = 51_240, precioM2 = 854),
            ValorVivienda.estimar(50, "Ciudad Real")
        )
    }

    @Test
    fun sinSuperficieValidaNoHayEstimacion() {
        listOf(null, 0, -1, 5001).forEach {
            assertNull("superficie $it", ValorVivienda.estimar(it, "Madrid"))
        }
    }

    @Test
    fun sinProvinciaConocidaNoHayEstimacion() {
        assertNull(ValorVivienda.estimar(100, ""))
        assertNull(ValorVivienda.estimar(100, "Atlántida"))
    }

    @Test
    fun laSuperficieMaximaNoDesborda() {
        assertEquals(
            ValorVivienda.Estimacion(minimo = 16_360_000, maximo = 24_540_000, precioM2 = 4090),
            ValorVivienda.estimar(5000, "Madrid")
        )
    }

    @Test
    fun elRangoSeRedondeaAlMillarDespuesDeConvertirLaMoneda() {
        AppEstado.idioma = "Español"
        val madrid = ValorVivienda.estimar(100, "Madrid")!!
        fun rango() = listOf(madrid.minimo, madrid.maximo).map { Formato.formatMonedaAlMillar(it.toDouble()) }

        AppEstado.unidadMoneda = "EUR"
        assertEquals(listOf("327.000 €", "491.000 €"), rango())
        AppEstado.unidadMoneda = "USD"
        assertEquals(listOf("353.000 $", "530.000 $"), rango())
        AppEstado.unidadMoneda = "GBP"
        assertEquals(listOf("278.000 £", "417.000 £"), rango())
    }
}
