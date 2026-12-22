package com.example.zerohaus.Repositorios

/**
 * Estimación orientativa del precio de venta de una vivienda: superficie por el
 * precio medio del m² de su provincia. No es una tasación.
 *
 * Fuente: valor tasado medio de la vivienda libre, 2.º trimestre de 2026
 * (Ministerio de Vivienda y Agenda Urbana), en €/m².
 */
object ValorVivienda {

    /** Mismas claves que [AlgoritmoEnergetico.zonaClimaticaPorProvincia]. */
    val precioM2PorProvincia: Map<String, Int> = mapOf(
        "Madrid" to 4090, "Illes Balears" to 3981, "Gipuzkoa" to 3515, "Barcelona" to 3204,
        "Málaga" to 3084, "Bizkaia" to 3025, "Álava" to 2531, "Santa Cruz de Tenerife" to 2297,
        "Las Palmas" to 2263, "Ceuta" to 2215, "Melilla" to 2165, "Girona" to 2163,
        "Cantabria" to 2122, "Cádiz" to 2043, "Alicante" to 2021, "Valencia" to 1980,
        "Zaragoza" to 1944, "Navarra" to 1936, "Sevilla" to 1890, "Pontevedra" to 1826,
        "Tarragona" to 1818, "Asturias" to 1799, "Guadalajara" to 1755, "A Coruña" to 1750,
        "Granada" to 1673, "Valladolid" to 1658, "Huelva" to 1567, "Segovia" to 1530,
        "Salamanca" to 1504, "Burgos" to 1500, "Huesca" to 1493, "Almería" to 1493,
        "La Rioja" to 1477, "Castellón" to 1465, "Murcia" to 1350, "Córdoba" to 1307,
        "Lleida" to 1277, "Toledo" to 1261, "Albacete" to 1236, "Soria" to 1193,
        "Lugo" to 1173, "Ávila" to 1167, "Palencia" to 1128, "León" to 1087,
        "Ourense" to 1070, "Teruel" to 1052, "Badajoz" to 1029, "Zamora" to 1006,
        "Cáceres" to 951, "Cuenca" to 950, "Jaén" to 913, "Ciudad Real" to 854
    )

    /** Las superficies que admite el preestudio. */
    val SUPERFICIE_VALIDA = 1..5000

    /** Rango de precio en euros y el precio medio del m² con el que se ha calculado. */
    data class Estimacion(val minimo: Int, val maximo: Int, val precioM2: Int)

    /**
     * Rango = valor medio ±20 %, en euros y sin redondear: se redondea al
     * mostrarlo, ya en la moneda elegida. El ±20 % es un margen nuestro, no de la
     * fuente, y dentro de una provincia la diferencia real entre zonas puede ser
     * mayor.
     *
     * Devuelve null si falta la superficie, no está entre 1 y 5000 m² o la
     * provincia no está en la tabla.
     */
    fun estimar(superficie: Int?, provincia: String): Estimacion? {
        if (superficie == null || superficie !in SUPERFICIE_VALIDA) return null
        val precioM2 = precioM2PorProvincia[provincia] ?: return null
        val medio = superficie.toLong() * precioM2
        return Estimacion(
            minimo = (medio * 80 / 100).toInt(),
            maximo = (medio * 120 / 100).toInt(),
            precioM2 = precioM2
        )
    }
}
