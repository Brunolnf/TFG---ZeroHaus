package com.example.zerohaus.Repositorios

import android.content.Context
import android.net.Uri
import com.example.zerohaus.Modelos.ArchivoCertificado
import com.example.zerohaus.Modelos.Certificado
import com.example.zerohaus.Modelos.ErrorCertificado
import com.example.zerohaus.Modelos.ErrorCertificadoException
import com.example.zerohaus.Modelos.ErroresCertificado
import com.example.zerohaus.Modelos.PropuestaCertificado
import com.example.zerohaus.Modelos.ResultadoCertificado
import com.example.zerohaus.Util.Diagnostico
import com.example.zerohaus.Util.Imagenes
import com.example.zerohaus.Util.esFalloDeRed
import com.google.android.gms.tasks.Task
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Lo que devuelve `certificados_enviar`. */
data class RespuestaEnvio(val propuesta: PropuestaCertificado?, val coincideNombre: Boolean?)

/**
 * Certificaciones del profesional: subida a `certificados/{uid}/{certId}.{ext}`
 * (el archivo no se puede sobrescribir ni borrar desde la app), llamada a
 * `certificados_enviar` y lectura de `/certificados` (solo lectura: los míos
 * con `uid == yo`; el administrador, los pendientes). La decisión la toma el
 * administrador con `certificados_decidir`.
 */
class RepositorioCertificados {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val storage = FirebaseStorage.getInstance()
    private val functions = FirebaseFunctions.getInstance(REGION)

    companion object {
        private const val REGION = "europe-west1"
        private const val COLECCION = "certificados"
        private const val LADO_MAX = 2048   // px: se lee igual y la foto queda en unos cientos de KB

        /**
         * Prepara lo elegido para subirlo: el PDF tal cual y las fotos reducidas
         * a JPEG (con la orientación del EXIF). Devuelve (extensión, bytes) o
         * lanza [ErrorCertificadoException]. Hacer fuera del hilo principal.
         */
        fun prepararArchivo(context: Context, uri: Uri): Pair<String, ByteArray> {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri)
            val (extension, bytes) = when {
                mime == "application/pdf" -> {
                    val b = resolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw ErrorCertificadoException(ErrorCertificado.ARCHIVO_NO_VALIDO)
                    "pdf" to b
                }
                ArchivoCertificado.esImagenOSinTipo(mime) -> {
                    val jpeg = Imagenes.comprimir(context, uri, LADO_MAX)
                        ?: throw ErrorCertificadoException(ErrorCertificado.ARCHIVO_NO_VALIDO)
                    "jpg" to jpeg
                }
                else -> throw ErrorCertificadoException(ErrorCertificado.ARCHIVO_NO_VALIDO)
            }
            ArchivoCertificado.validar(ArchivoCertificado.mimeDe(extension), bytes.size.toLong())
                ?.let { throw ErrorCertificadoException(it) }
            return extension to bytes
        }

        /** Un documento de Firestore con los Timestamp ya en milisegundos. */
        internal fun aCertificado(doc: DocumentSnapshot): Certificado {
            val datos = doc.data.orEmpty().mapValues { (_, v) -> if (v is Timestamp) v.toDate().time else v }
            return Certificado.deMapa(doc.id, datos)
        }
    }

    private fun uid(): String = auth.currentUser?.uid.orEmpty()

    /** Mis certificados, los más recientes primero. `null` = el listener ha muerto. */
    fun escucharMios(callback: (List<Certificado>?) -> Unit): ListenerRegistration =
        db.collection(COLECCION).whereEqualTo("uid", uid()).addSnapshotListener { snap, err ->
            if (err != null || snap == null) { callback(null); return@addSnapshotListener }
            callback(snap.documents.map(::aCertificado).sortedByDescending { it.creado })
        }

    /** Administrador: los pendientes de revisar, los más antiguos primero. */
    fun escucharPendientes(callback: (List<Certificado>?) -> Unit): ListenerRegistration =
        db.collection(COLECCION).whereEqualTo("estado", "pendiente").addSnapshotListener { snap, err ->
            if (err != null || snap == null) { callback(null); return@addSnapshotListener }
            callback(snap.documents.map(::aCertificado).sortedBy { it.creado })
        }

    /** Sube el archivo y pide al servidor que lo lea. */
    suspend fun enviar(extension: String, bytes: ByteArray): ResultadoCertificado<RespuestaEnvio> {
        val miUid = uid()
        if (miUid.isEmpty()) return ResultadoCertificado.Error(ErrorCertificado.NO_DISPONIBLE)
        val mime = ArchivoCertificado.mimeDe(extension)
            ?: return ResultadoCertificado.Error(ErrorCertificado.ARCHIVO_NO_VALIDO)
        val certId = db.collection(COLECCION).document().id
        val ref = storage.reference.child("$COLECCION/$miUid/$certId.$extension")
        val subida = esperar(ref.putBytes(bytes, StorageMetadata.Builder().setContentType(mime).build()))
        if (subida.isFailure) return fallo("subida_certificado", subida.exceptionOrNull())
        val llamada = esperar(
            functions.getHttpsCallable("certificados_enviar").call(hashMapOf("certId" to certId, "ext" to extension))
        )
        val datos = llamada.getOrNull()?.getData() as? Map<*, *>
            ?: return fallo("certificados_enviar", llamada.exceptionOrNull())
        return ResultadoCertificado.Ok(
            RespuestaEnvio(PropuestaCertificado.deMapa(datos["propuesta"] as? Map<*, *>), datos["coincideNombre"] as? Boolean)
        )
    }

    /** Administrador: aprueba (con los datos corregidos) o rechaza (con motivo). */
    suspend fun decidir(
        certId: String,
        aprobar: Boolean,
        motivo: String? = null,
        tipo: String? = null,
        entidad: String? = null,
        caducidad: String? = null
    ): ResultadoCertificado<Unit> {
        val datos = hashMapOf<String, Any>("certId" to certId, "decision" to if (aprobar) "aprobar" else "rechazar")
        motivo?.let { datos["motivo"] = it }
        tipo?.let { datos["tipo"] = it }
        entidad?.let { datos["entidad"] = it }
        caducidad?.let { datos["caducidad"] = it }
        val r = esperar(functions.getHttpsCallable("certificados_decidir").call(datos))
        return if (r.isSuccess) ResultadoCertificado.Ok(Unit) else fallo("certificados_decidir", r.exceptionOrNull())
    }

    /** URL de descarga del archivo (el administrador puede leerlo). Solo de la carpeta de certificados. */
    suspend fun urlArchivo(ruta: String): String? {
        if (!ruta.startsWith("$COLECCION/")) return null
        return esperar(storage.reference.child(ruta).downloadUrl).getOrNull()?.toString()
    }

    private fun fallo(nombre: String, t: Throwable?): ResultadoCertificado.Error {
        val e = t as? Exception
        val fe = e as? FirebaseFunctionsException
        val error = ErroresCertificado.clasificar(e?.esFalloDeRed() == true, fe?.code?.name, fe?.details)
        if (e != null && ErroresCertificado.esInesperado(error)) Diagnostico.errorDeFuncion(nombre, e)
        return ResultadoCertificado.Error(error)
    }

    private suspend fun <T> esperar(tarea: Task<T>): Result<T> = suspendCancellableCoroutine { cont ->
        tarea.addOnSuccessListener { cont.resume(Result.success(it)) }
            .addOnFailureListener { cont.resume(Result.failure(it)) }
    }
}
