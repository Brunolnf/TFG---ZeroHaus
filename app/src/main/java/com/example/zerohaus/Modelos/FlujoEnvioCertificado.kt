package com.example.zerohaus.Modelos

/** Lo que devuelve `certificados_enviar`. */
data class RespuestaEnvio(val propuesta: PropuestaCertificado?, val coincideNombre: Boolean?)

/** La última subida que aún no se ha procesado: un reintento la reutiliza en vez de duplicarla. */
data class EnvioPendiente(val certId: String, val ext: String, val huella: String = "")

/** Lo que el flujo necesita de Storage, Functions y Firestore (la implementación real está en RepositorioCertificados). */
interface ServicioCertificados {
    fun nuevoId(): String
    /** true/false si se sabe; null si no se pudo comprobar. */
    suspend fun existeArchivo(certId: String, ext: String): Boolean?
    /** null = subido; si no, el motivo. */
    suspend fun subir(certId: String, ext: String, bytes: ByteArray): ErrorCertificado?
    suspend fun pedirLectura(certId: String, ext: String): ResultadoCertificado<RespuestaEnvio>
    /** Lee `/certificados/{certId}` (mío) para mostrarlo como enviado. */
    suspend fun leerEnviado(certId: String): RespuestaEnvio?
}

/**
 * Envío de un certificado sin duplicados: el `certId` y la extensión de la
 * última subida sin procesar se conservan. Al reintentar, si el archivo ya
 * está en Storage no se sube otra vez; si el servidor dice `cert_existente`,
 * se lee el documento y se da por enviado. Se pasa a un `certId` nuevo solo
 * cuando el anterior terminó (con éxito o con un error definitivo).
 */
class FlujoEnvioCertificado(private val servicio: ServicioCertificados) {

    var pendiente: EnvioPendiente? = null
        private set

    suspend fun enviar(ext: String, bytes: ByteArray): ResultadoCertificado<RespuestaEnvio> {
        // Solo se reutiliza el pendiente con el mismo archivo: otro distinto lleva un certId nuevo
        // (el anterior lo borra la limpieza del servidor)
        val huella = huellaDe(bytes)
        val previo = pendiente?.takeIf { it.huella == huella }
        val actual = previo ?: EnvioPendiente(servicio.nuevoId(), ext, huella)
        pendiente = actual

        val yaSubido = previo != null && servicio.existeArchivo(actual.certId, actual.ext) == true
        if (!yaSubido) {
            // El primer intento sube con la extensión elegida; un reintento sin archivo usa la anterior
            val subida = servicio.subir(actual.certId, actual.ext, bytes)
            if (subida != null) return ResultadoCertificado.Error(subida)
        }

        return when (val r = servicio.pedirLectura(actual.certId, actual.ext)) {
            is ResultadoCertificado.Ok -> { pendiente = null; r }
            is ResultadoCertificado.Error -> {
                if (r.error == ErrorCertificado.CERT_EXISTENTE) {
                    val enviado = servicio.leerEnviado(actual.certId)
                    if (enviado != null) { pendiente = null; return ResultadoCertificado.Ok(enviado) }
                }
                if (r.error.esDefinitivo) pendiente = null
                r
            }
        }
    }

    private fun huellaDe(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
