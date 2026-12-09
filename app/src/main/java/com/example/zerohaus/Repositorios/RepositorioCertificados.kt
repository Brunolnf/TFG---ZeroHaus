package com.example.zerohaus.Repositorios

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.google.firebase.storage.StorageException
import com.example.zerohaus.Modelos.DecisionCertificado
import com.example.zerohaus.Modelos.ResultadoDecision
import com.example.zerohaus.Modelos.RespuestaEnvio
import com.example.zerohaus.Modelos.ServicioCertificados
import com.example.zerohaus.Modelos.ArchivoCertificado
import com.example.zerohaus.Modelos.Certificado
import com.example.zerohaus.Modelos.DisponibilidadCertificados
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
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.remoteconfig.remoteConfig
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Certificaciones del profesional: subida a `certificados/{uid}/{certId}.{ext}`
 * (el archivo no se puede sobrescribir ni borrar desde la app), llamada a
 * `certificados_enviar` y lectura de `/certificados` (solo lectura: los míos
 * con `uid == yo`; el administrador, los pendientes). La decisión la toma el
 * administrador con `certificados_decidir`.
 */
class RepositorioCertificados : ServicioCertificados {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val storage = FirebaseStorage.getInstance()
    private val functions = FirebaseFunctions.getInstance(REGION)

    companion object {
        /** `certificados_habilitados` de Remote Config (como `pagos_habilitados`); sin descargar, false. */
        fun certificadosHabilitados(): Boolean =
            runCatching { Firebase.remoteConfig.getBoolean(DisponibilidadCertificados.PARAMETRO) }.getOrDefault(false)

        /** Los archivos de certificados descargados viven en una subcarpeta de la que ya expone file_paths.xml. */
        fun carpetaLocal(context: Context) = File(File(context.cacheDir, "compartidos"), "certificados")

        /** Borra los certificados descargados (al salir del panel y antes de abrir otro). */
        fun borrarDescargas(context: Context) { runCatching { carpetaLocal(context).deleteRecursively() } }

        private const val REGION = "europe-west1"
        private const val COLECCION = "certificados"
        private const val TOPE_SUBIDA_MS = 60_000L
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
                    // El tamaño se mira antes de leer el PDF entero
                    var tamano = -1L
                    resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { q ->
                        if (q.moveToFirst() && !q.isNull(0)) tamano = q.getLong(0)
                    }
                    if (tamano >= 0) ArchivoCertificado.validar(mime, maxOf(tamano, 1L))?.let { throw ErrorCertificadoException(it) }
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

    override fun nuevoId(): String = db.collection(COLECCION).document().id

    private fun refArchivo(certId: String, ext: String) = storage.reference.child("$COLECCION/${uid()}/$certId.$ext")

    /** El usuario puede leer sus propios archivos: si existe, los metadatos responden. */
    override suspend fun existeArchivo(certId: String, ext: String): Boolean? {
        val r = esperar(refArchivo(certId, ext).metadata)
        if (r.isSuccess) return true
        return if ((r.exceptionOrNull() as? StorageException)?.errorCode == StorageException.ERROR_OBJECT_NOT_FOUND) false else null
    }

    /** Sube con un tope de tiempo propio: sin red, putBytes reintenta durante minutos. */
    override suspend fun subir(certId: String, ext: String, bytes: ByteArray): ErrorCertificado? {
        if (uid().isEmpty()) return ErrorCertificado.NO_DISPONIBLE
        val mime = ArchivoCertificado.mimeDe(ext) ?: return ErrorCertificado.ARCHIVO_NO_VALIDO
        val tarea = refArchivo(certId, ext).putBytes(bytes, StorageMetadata.Builder().setContentType(mime).build())
        val r = withTimeoutOrNull(TOPE_SUBIDA_MS) { esperar(tarea) }
        if (r == null) { tarea.cancel(); return ErrorCertificado.SIN_CONEXION }
        val e = r.exceptionOrNull() as? Exception ?: return null
        val error = ErroresCertificado.clasificarStorage(e.esFalloDeRed(), (e as? StorageException)?.errorCode)
        if (ErroresCertificado.esInesperado(error)) Diagnostico.errorDeFuncion("subida_certificado", e)
        return error
    }

    override suspend fun pedirLectura(certId: String, ext: String): ResultadoCertificado<RespuestaEnvio> {
        val llamada = esperar(
            functions.getHttpsCallable("certificados_enviar").call(hashMapOf("certId" to certId, "ext" to ext))
        )
        val datos = llamada.getOrNull()?.getData() as? Map<*, *>
            ?: return fallo("certificados_enviar", llamada.exceptionOrNull())
        return ResultadoCertificado.Ok(
            RespuestaEnvio(PropuestaCertificado.deMapa(datos["propuesta"] as? Map<*, *>), datos["coincideNombre"] as? Boolean)
        )
    }

    override suspend fun leerEnviado(certId: String): RespuestaEnvio? {
        val doc = esperar(db.collection(COLECCION).document(certId).get()).getOrNull() ?: return null
        if (!doc.exists()) return null
        val c = aCertificado(doc)
        return if (c.uid == uid()) RespuestaEnvio(c.propuesta, c.coincideNombre) else null
    }

    /** Administrador: aprueba (con los datos corregidos) o rechaza (con motivo). */
    suspend fun decidir(
        certId: String,
        aprobar: Boolean,
        motivo: String? = null,
        tipo: String? = null,
        entidad: String? = null,
        caducidad: String? = null
    ): ResultadoDecision {
        val datos = HashMap(DecisionCertificado.datosDecision(certId, aprobar, motivo, tipo, entidad, caducidad))
        val r = esperar(functions.getHttpsCallable("certificados_decidir").call(datos))
        if (r.isSuccess) return ResultadoDecision.Ok
        val e = r.exceptionOrNull()
        val error = (fallo("certificados_decidir", e)).error
        return ResultadoDecision.Error(ErroresCertificado.motivo((e as? FirebaseFunctionsException)?.details), error)
    }

    /**
     * Administrador: descarga el archivo (tope de 10 MB) a `cache/compartidos/certificados/`
     * y devuelve el Uri del FileProvider para abrirlo. No se usa `downloadUrl`: su token es
     * permanente y la URL acaba en el historial de otra app.
     */
    suspend fun descargarArchivo(context: Context, ruta: String): Uri? {
        val nombre = ArchivoCertificado.nombreLocal(ruta) ?: return null
        val bytes = esperar(storage.reference.child(ruta).getBytes(ArchivoCertificado.MAX_BYTES)).getOrNull() ?: return null
        return withContext(Dispatchers.IO) {
            val carpeta = carpetaLocal(context).apply { mkdirs() }
            val archivo = File(carpeta, nombre)
            archivo.writeBytes(bytes)
            runCatching { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", archivo) }.getOrNull()
        }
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
