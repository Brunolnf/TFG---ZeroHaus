package com.example.zerohaus.ViewModel

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.zerohaus.Modelos.Certificado
import com.example.zerohaus.Modelos.ErrorCertificado
import com.example.zerohaus.Modelos.FlujoEnvioCertificado
import com.example.zerohaus.Modelos.ErrorCertificadoException
import com.example.zerohaus.Modelos.ResultadoCertificado
import com.example.zerohaus.Repositorios.RepositorioCertificados
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class CertificadosEstado(
    val mios: List<Certificado> = emptyList(),
    val cargando: Boolean = true,
    val enviando: Boolean = false,
    val error: ErrorCertificado? = null,
    // El listener de mis certificados murió: se muestra el error con reintento, no «sin certificados»
    val errorCarga: Boolean = false
)

/**
 * Certificaciones del propio profesional: sus certificados con el estado de
 * revisión (en tiempo real) y el envío de uno nuevo.
 */
class CertificadosViewModel(application: Application) : AndroidViewModel(application) {

    var estado by mutableStateOf(CertificadosEstado())
        private set

    private val repo = RepositorioCertificados()
    private val flujo = FlujoEnvioCertificado(repo)
    private var listener: ListenerRegistration? = null

    init { escuchar() }

    /** Si el listener murió por un error, se vuelve a suscribir. */
    fun escuchar() {
        if (listener != null || FirebaseAuth.getInstance().currentUser == null) return
        listener = repo.escucharMios { lista ->
            if (lista == null) {
                listener?.remove(); listener = null
                estado = estado.copy(cargando = false, errorCarga = true)
            } else estado = estado.copy(mios = lista, cargando = false, errorCarga = false)
        }
    }

    /** Botón de reintentar tras un fallo del listener. */
    fun reintentarCarga() {
        estado = estado.copy(cargando = true, errorCarga = false)
        escuchar()
        if (listener == null) estado = estado.copy(cargando = false, errorCarga = true)
    }

    /**
     * Prepara el archivo elegido (el PDF tal cual, las fotos reducidas), lo
     * sube y pide al servidor que lo lea. [temporal] es la foto de la cámara:
     * se borra al terminar. La propuesta llega después por el listener.
     */
    fun enviar(uri: Uri, temporal: File? = null) {
        if (estado.enviando) { temporal?.delete(); return }
        estado = estado.copy(enviando = true, error = null)
        viewModelScope.launch {
            val archivo = try {
                withContext(Dispatchers.IO) {
                    try { RepositorioCertificados.prepararArchivo(getApplication(), uri) } finally { temporal?.delete() }
                }
            } catch (e: ErrorCertificadoException) {
                estado = estado.copy(enviando = false, error = e.tipo); return@launch
            } catch (e: Exception) {
                estado = estado.copy(enviando = false, error = ErrorCertificado.ARCHIVO_NO_VALIDO); return@launch
            } catch (e: OutOfMemoryError) {
                // Foto enorme en un móvil con poca memoria: mejor un aviso que cerrar la app
                estado = estado.copy(enviando = false, error = ErrorCertificado.DEMASIADO_GRANDE); return@launch
            }
            when (val r = flujo.enviar(archivo.first, archivo.second)) {
                is ResultadoCertificado.Ok -> estado = estado.copy(enviando = false)
                is ResultadoCertificado.Error -> estado = estado.copy(enviando = false, error = r.error)
            }
        }
    }

    /** No hay cámara o el selector falló al abrirse. */
    fun errorAlElegir() { estado = estado.copy(error = ErrorCertificado.ARCHIVO_NO_VALIDO) }

    fun limpiarError() { estado = estado.copy(error = null) }

    override fun onCleared() {
        listener?.remove()
        super.onCleared()
    }
}
