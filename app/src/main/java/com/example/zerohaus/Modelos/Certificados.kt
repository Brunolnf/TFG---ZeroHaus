package com.example.zerohaus.Modelos

import com.google.firebase.storage.StorageException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * Certificaciones de un profesional (bloque F). La app solo sube el archivo y
 * llama a `certificados_enviar`; el servidor lee el documento, una persona lo
 * revisa y solo el servidor escribe `/tecnicos/{id}.certificaciones`.
 */

/** Tipos de certificación del contrato con el servidor. */
object TiposCertificado {
    const val ELECTRICISTA = "electricista"
    const val RITE = "rite"
    const val CERTIFICADOR_ENERGETICO = "certificador_energetico"
    const val GAS = "gas"
    const val FOTOVOLTAICA = "fotovoltaica"
    const val OTRO = "otro"

    val TODOS = listOf(ELECTRICISTA, RITE, CERTIFICADOR_ENERGETICO, GAS, FOTOVOLTAICA, OTRO)

    /** Un tipo desconocido (otra versión del servidor) se trata como «otro». */
    fun normalizar(tipo: String?): String = tipo?.takeIf { it in TODOS } ?: OTRO
}

/** Una certificación aprobada, tal como la guarda el servidor en el perfil público. */
data class Certificacion(
    val certId: String,
    val tipo: String,
    val entidad: String,
    val caducidad: Long?,       // ms; null = no caduca
    val verificadoEn: Long?
) {
    companion object {
        /** Lee la lista `certificaciones` de un perfil; ignora lo que no tenga la forma esperada. */
        fun listaDe(valor: Any?): List<Certificacion> =
            (valor as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.let(::deMapa) }

        private fun deMapa(m: Map<*, *>): Certificacion? {
            val id = m["certId"] as? String ?: return null
            return Certificacion(
                certId = id,
                tipo = TiposCertificado.normalizar(m["tipo"] as? String),
                entidad = (m["entidad"] as? String).orEmpty(),
                caducidad = (m["caducidad"] as? Number)?.toLong(),
                verificadoEn = (m["verificadoEn"] as? Number)?.toLong()
            )
        }
    }
}

/** Estado de revisión de un certificado enviado. */
enum class EstadoCertificado(val clave: String) {
    PENDIENTE("pendiente"), APROBADO("aprobado"), RECHAZADO("rechazado");

    companion object {
        /** Un estado desconocido se muestra como pendiente (lo más prudente: sin distintivo). */
        fun desde(clave: String?): EstadoCertificado = entries.firstOrNull { it.clave == clave } ?: PENDIENTE
    }
}

/** Lo que la IA ha leído del documento (solo es una propuesta). */
data class PropuestaCertificado(
    val titular: String,
    val entidad: String,
    val numero: String,
    val tipo: String,
    val caducidad: String?      // AAAA-MM-DD
) {
    companion object {
        fun deMapa(m: Map<*, *>?): PropuestaCertificado? = m?.let {
            PropuestaCertificado(
                titular = (it["titular"] as? String).orEmpty(),
                entidad = (it["entidad"] as? String).orEmpty(),
                numero = (it["numero"] as? String).orEmpty(),
                tipo = TiposCertificado.normalizar(it["tipo"] as? String),
                caducidad = (it["caducidad"] as? String)?.takeIf { c -> c.isNotBlank() }
            )
        }
    }
}

/** Datos definitivos tras la decisión del administrador. */
data class DatosFinalesCertificado(val tipo: String, val entidad: String, val caducidad: String?)

/** Un documento de `/certificados/{certId}`. */
data class Certificado(
    val id: String,
    val uid: String,
    val tecnicoId: String,
    val ruta: String,
    val estado: EstadoCertificado,
    val propuesta: PropuestaCertificado?,
    val coincideNombre: Boolean?,
    val creado: Long,
    val decidido: Long,
    val motivoRechazo: String,
    val final: DatosFinalesCertificado?,
    val caducaEn: Long? = null      // ms; solo en aprobados con caducidad (lo usa el servidor para retirarlos)
) {
    companion object {
        /** Los tiempos ya vienen en ms (el repositorio convierte los Timestamp). */
        fun deMapa(id: String, d: Map<String, Any?>): Certificado = Certificado(
            id = id,
            uid = (d["uid"] as? String).orEmpty(),
            tecnicoId = (d["tecnicoId"] as? String).orEmpty(),
            ruta = (d["ruta"] as? String).orEmpty(),
            estado = EstadoCertificado.desde(d["estado"] as? String),
            propuesta = PropuestaCertificado.deMapa(d["propuesta"] as? Map<*, *>),
            coincideNombre = d["coincideNombre"] as? Boolean,
            creado = (d["creado"] as? Number)?.toLong() ?: 0L,
            decidido = (d["decidido"] as? Number)?.toLong() ?: 0L,
            motivoRechazo = (d["motivoRechazo"] as? String).orEmpty(),
            final = (d["final"] as? Map<*, *>)?.let {
                DatosFinalesCertificado(
                    tipo = TiposCertificado.normalizar(it["tipo"] as? String),
                    entidad = (it["entidad"] as? String).orEmpty(),
                    caducidad = (it["caducidad"] as? String)?.takeIf { c -> c.isNotBlank() }
                )
            },
            caducaEn = (d["caducaEn"] as? Number)?.toLong()
        )
    }
}

/** Errores de subir o enviar un certificado; cada uno tiene su texto. */
enum class ErrorCertificado {
    NO_ES_PROFESIONAL, ARCHIVO_NO_VALIDO, DEMASIADO_GRANDE, ILEGIBLE, CUPO_IA, LIMITE,
    IA_NO_DISPONIBLE, CERT_EXISTENTE, SIN_CONEXION, SIN_PERMISO, NO_DISPONIBLE, DESHABILITADOS;

    /** Un error tras el cual el mismo archivo no se puede reenviar: el siguiente intento usa un certId nuevo. */
    val esDefinitivo: Boolean get() = this == ILEGIBLE || this == ARCHIVO_NO_VALIDO || this == NO_ES_PROFESIONAL || this == DEMASIADO_GRANDE
}

class ErrorCertificadoException(val tipo: ErrorCertificado) : Exception(tipo.name)

sealed interface ResultadoCertificado<out T> {
    data class Ok<T>(val valor: T) : ResultadoCertificado<T>
    data class Error(val error: ErrorCertificado) : ResultadoCertificado<Nothing>
}

/**
 * Interruptor de los certificados: `certificados_habilitados` en Remote Config
 * (apagado por defecto; el servidor aplica el suyo). Solo afecta a enviar: los
 * distintivos ya aprobados del perfil público son datos verificados y se
 * siguen viendo, y el administrador decide siempre.
 */
object DisponibilidadCertificados {
    const val PARAMETRO = "certificados_habilitados"

    /**
     * Qué se enseña. [seccionPerfil]: la sección «Certificaciones» del perfil del
     * profesional (la de enviar). [distintivosPublicos] y [pestanaAdmin] van
     * siempre: los distintivos aprobados son datos verificados y el panel de
     * administrador tiene que poder decidir lo que ya esté pendiente.
     */
    data class Visibilidad(val seccionPerfil: Boolean, val distintivosPublicos: Boolean, val pestanaAdmin: Boolean)

    fun visibilidad(habilitados: Boolean) = Visibilidad(
        seccionPerfil = habilitados, distintivosPublicos = true, pestanaAdmin = true
    )
}

object ErroresCertificado {
    /** `details.motivo` de `certificados_enviar` → error. */
    val MOTIVOS: Map<String, ErrorCertificado> = mapOf(
        "no_es_profesional" to ErrorCertificado.NO_ES_PROFESIONAL,
        "archivo_no_valido" to ErrorCertificado.ARCHIVO_NO_VALIDO,
        "ilegible" to ErrorCertificado.ILEGIBLE,
        "cupo_ia" to ErrorCertificado.CUPO_IA,
        "limite" to ErrorCertificado.LIMITE,
        "ia_no_disponible" to ErrorCertificado.IA_NO_DISPONIBLE,
        "cert_existente" to ErrorCertificado.CERT_EXISTENTE,
        "certificados_deshabilitados" to ErrorCertificado.DESHABILITADOS
    )

    fun motivo(detalles: Any?): String? = (detalles as? Map<*, *>)?.get("motivo") as? String

    fun clasificar(esFalloDeRed: Boolean, codigo: String?, detalles: Any?): ErrorCertificado {
        if (esFalloDeRed) return ErrorCertificado.SIN_CONEXION
        MOTIVOS[motivo(detalles)]?.let { return it }
        return when (codigo) {
            "RESOURCE_EXHAUSTED" -> ErrorCertificado.LIMITE
            "UNAVAILABLE" -> ErrorCertificado.SIN_CONEXION
            else -> ErrorCertificado.NO_DISPONIBLE
        }
    }

    /**
     * Fallo de Cloud Storage al subir o leer. [codigo] es `StorageException.errorCode`
     * (null si no es una StorageException). La red (también como causa) y el
     * agotar los reintentos son «sin conexión»; sin permiso se distingue del resto.
     */
    fun clasificarStorage(esFalloDeRed: Boolean, codigo: Int?): ErrorCertificado = when {
        esFalloDeRed -> ErrorCertificado.SIN_CONEXION
        codigo == StorageException.ERROR_RETRY_LIMIT_EXCEEDED -> ErrorCertificado.SIN_CONEXION
        codigo == StorageException.ERROR_NOT_AUTHORIZED || codigo == StorageException.ERROR_NOT_AUTHENTICATED ->
            ErrorCertificado.SIN_PERMISO
        else -> ErrorCertificado.NO_DISPONIBLE
    }

    /** Solo lo inesperado se registra en Crashlytics: lo demás es uso normal. */
    fun esInesperado(error: ErrorCertificado): Boolean =
        error == ErrorCertificado.NO_DISPONIBLE || error == ErrorCertificado.IA_NO_DISPONIBLE ||
            error == ErrorCertificado.SIN_PERMISO
}

/** Validación del archivo antes de subirlo (el servidor y Storage la repiten). */
object ArchivoCertificado {
    const val MAX_BYTES = 10L * 1024 * 1024

    /** Extensión de Storage de un tipo MIME admitido, o null. */
    fun extension(mime: String?): String? = when (mime) {
        "application/pdf" -> "pdf"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        else -> null
    }

    /** Tipo MIME que lleva el archivo subido para cada extensión. */
    fun mimeDe(ext: String): String? = when (ext) {
        "pdf" -> "application/pdf"
        "jpg" -> "image/jpeg"
        "png" -> "image/png"
        else -> null
    }

    /** null = válido. */
    fun validar(mime: String?, tamano: Long): ErrorCertificado? = when {
        extension(mime) == null -> ErrorCertificado.ARCHIVO_NO_VALIDO
        tamano <= 0L -> ErrorCertificado.ARCHIVO_NO_VALIDO
        tamano >= MAX_BYTES -> ErrorCertificado.DEMASIADO_GRANDE
        else -> null
    }

    private val RUTA = Regex("""certificados/[A-Za-z0-9]+/([A-Za-z0-9]+)\.(pdf|jpg|png)""")

    /** Solo se descargan rutas de la carpeta de certificados con la forma exacta del contrato. */
    fun rutaValida(ruta: String): Boolean = RUTA.matches(ruta)

    /** Nombre del archivo temporal de un certificado descargado («{certId}.{ext}»), o null si la ruta no es válida. */
    fun nombreLocal(ruta: String): String? = RUTA.matchEntire(ruta)?.let { "${it.groupValues[1]}.${it.groupValues[2]}" }

    /** Tipo MIME para abrir un archivo local por su nombre. */
    fun mimeDeNombre(nombre: String): String? = mimeDe(nombre.substringAfterLast('.', ""))

    /** Lo elegido en el selector: PDF tal cual; imagen (o sin tipo, como la cámara) se reduce a JPEG. */
    fun esImagenOSinTipo(mime: String?): Boolean = mime.isNullOrBlank() || mime.startsWith("image/")
}

/** Cómo se pintan estado y caducidad. */
object PresentacionCertificado {
    private val FORMATO = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    enum class Vigencia { SIN_CADUCIDAD, VIGENTE, CADUCADO }

    /**
     * El servidor guarda la caducidad como el último milisegundo de ese día en
     * Madrid: vale hasta entonces (incluido).
     */
    fun vigencia(caducidad: Long?, ahora: Long): Vigencia = when {
        caducidad == null -> Vigencia.SIN_CADUCIDAD
        ahora <= caducidad -> Vigencia.VIGENTE
        else -> Vigencia.CADUCADO
    }

    /** dd/MM/yyyy en UTC: el último ms del día en Madrid cae siempre en ese mismo día UTC. */
    fun fecha(ms: Long): String = FORMATO.format(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC))

    /** «AAAA-MM-DD» → dd/MM/yyyy; si no es una fecha válida se devuelve tal cual. */
    fun fechaDeIso(iso: String): String = try {
        FORMATO.format(LocalDate.parse(iso))
    } catch (_: DateTimeParseException) { iso }

    /** Las que se enseñan en el perfil público: sin las caducadas. */
    fun visibles(certificaciones: List<Certificacion>, ahora: Long): List<Certificacion> =
        certificaciones.filter { vigencia(it.caducidad, ahora) != Vigencia.CADUCADO }

    /** El motivo solo acompaña a un rechazo; sin motivo, solo el estado. */
    fun detalleRechazo(textoRechazado: String, motivo: String): String =
        if (motivo.isBlank()) textoRechazado else "$textoRechazado: ${motivo.trim()}"
}

/** Formulario de decisión del administrador. */
object DecisionCertificado {
    const val MOTIVO_MAX = 300
    const val ENTIDAD_MAX = 120

    /** Vacío = sin caducidad. Si no, AAAA-MM-DD real. */
    fun caducidadValida(texto: String): Boolean {
        val t = texto.trim()
        if (t.isEmpty()) return true
        if (!Regex("""\d{4}-\d{2}-\d{2}""").matches(t)) return false
        return try { LocalDate.parse(t); true } catch (_: DateTimeParseException) { false }
    }

    /** Una caducidad válida que ya ha pasado: se avisa al administrador, sin impedir aprobar. */
    fun caducidadPasada(texto: String, ahora: Long): Boolean {
        val t = texto.trim()
        if (t.isEmpty() || !caducidadValida(t)) return false
        val fin = LocalDate.parse(t).plusDays(1).atStartOfDay(ZoneId.of("Europe/Madrid")).toInstant().toEpochMilli() - 1
        return ahora > fin
    }

    fun puedeAprobar(entidad: String, caducidad: String): Boolean =
        entidad.isNotBlank() && entidad.trim().length <= ENTIDAD_MAX && caducidadValida(caducidad)

    fun puedeRechazar(motivo: String): Boolean = motivo.isNotBlank() && motivo.trim().length <= MOTIVO_MAX

    /**
     * Datos de `certificados_decidir`. Al aprobar, `caducidad` va siempre y a
     * `null` significa «no caduca» (sin el campo el servidor usaría la propuesta);
     * tipo y entidad van con lo que dejó el formulario. Al rechazar solo va el motivo.
     */
    fun datosDecision(
        certId: String, aprobar: Boolean, motivo: String?, tipo: String?, entidad: String?, caducidad: String?
    ): Map<String, Any?> = if (aprobar) mapOf(
        "certId" to certId, "decision" to "aprobar",
        "tipo" to tipo, "entidad" to entidad?.trim(),
        "caducidad" to caducidad?.trim()?.takeIf { it.isNotEmpty() }
    ) else mapOf("certId" to certId, "decision" to "rechazar", "motivo" to motivo?.trim().orEmpty())
}

/** Errores de `certificados_decidir`, en español fijo (el panel de admin no se traduce). */
object ErroresDecisionCertificado {
    val TEXTOS: Map<String, String> = mapOf(
        "decision_no_valida" to "Decisión no válida.",
        "datos_no_validos" to "Tipo, entidad, caducidad o motivo no válidos.",
        "caducado" to "La caducidad ya ha pasado: no se puede aprobar (rechaza o corrige la fecha).",
        "cert_no_encontrado" to "El certificado ya no existe.",
        "cert_ya_decidido" to "Este certificado ya estaba decidido.",
        "cert_propio" to "No puedes decidir sobre un certificado propio.",
        "perfil_no_encontrado" to "El perfil profesional ya no existe: rechaza el certificado."
    )

    fun texto(motivo: String?): String? = TEXTOS[motivo]

    /** Tras estos dos la lista está desfasada: se refresca. */
    fun refrescaLista(motivo: String?): Boolean = motivo == "cert_ya_decidido" || motivo == "cert_no_encontrado"
}

sealed interface ResultadoDecision {
    data object Ok : ResultadoDecision
    data class Error(val motivo: String?, val error: ErrorCertificado) : ResultadoDecision
}
