package com.example.zerohaus.UserInterface

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.zerohaus.Modelos.Certificado
import com.example.zerohaus.Modelos.EstadoCertificado
import com.example.zerohaus.Modelos.PresentacionCertificado
import com.example.zerohaus.Util.LocalCadenas
import com.example.zerohaus.Util.estadoCertificado
import com.example.zerohaus.Util.textoErrorCertificado
import com.example.zerohaus.Util.tipoCertificado
import com.example.zerohaus.ViewModel.CertificadosViewModel
import com.google.firebase.auth.FirebaseAuth
import java.io.File

/**
 * Sección «Certificaciones» del perfil del profesional: elegir un PDF o una
 * foto (galería o cámara), enviarlo para que lo lea la IA y ver el estado de
 * la revisión. La app nunca escribe las certificaciones del perfil: las
 * aprueba una persona y las guarda el servidor.
 */
@Composable
fun SeccionCertificaciones() {
    // Una clave por cuenta: otra sesión no hereda el listener de la anterior
    val viewModel: CertificadosViewModel = viewModel(key = "certificados-${FirebaseAuth.getInstance().currentUser?.uid}")
    val c = LocalCadenas.current
    val ctx = LocalContext.current
    val verde = MaterialTheme.colorScheme.primary
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    val borde = MaterialTheme.colorScheme.outline
    val estado = viewModel.estado

    LaunchedEffect(Unit) { viewModel.escuchar() }

    // La foto va a la caché privada (la carpeta que file_paths.xml deja escribir a la cámara) y se borra al enviarla
    val archivoFoto = remember { File(File(ctx.cacheDir, "compartidos").apply { mkdirs() }, "certificado.jpg") }
    val uriFoto = remember {
        runCatching { FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", archivoFoto) }.getOrNull()
    }
    // Doble toque: la cámara se considera abierta hasta que devuelve el resultado
    var camaraAbierta by remember { mutableStateOf(false) }
    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        camaraAbierta = false
        if (ok && uriFoto != null) viewModel.enviar(uriFoto, archivoFoto) else archivoFoto.delete()
    }
    val selector = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.enviar(uri)
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Verified, null, tint = verde, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(c.certTitulo, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
            Text(c.certInfo, fontSize = 12.sp, color = gris)

            if (estado.enviando) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = verde, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(c.certEnviando, color = gris, fontSize = 13.sp)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !camaraAbierta,
                        onClick = {
                            // Sin app de cámara (o sin FileProvider) no se puede hacer la foto
                            camaraAbierta = true
                            val ok = uriFoto != null && runCatching { camara.launch(uriFoto) }.isSuccess
                            if (!ok) { camaraAbierta = false; viewModel.errorAlElegir() }
                        },
                        border = BorderStroke(1.dp, borde),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PhotoCamera, null, modifier = Modifier.size(16.dp), tint = verde)
                        Spacer(Modifier.width(6.dp))
                        Text(c.facFoto, fontSize = 13.sp, color = verde)
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching { selector.launch(arrayOf("image/*", "application/pdf")) }
                                .onFailure { viewModel.errorAlElegir() }
                        },
                        border = BorderStroke(1.dp, borde),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.UploadFile, null, modifier = Modifier.size(16.dp), tint = verde)
                        Spacer(Modifier.width(6.dp))
                        Text(c.certElegir, fontSize = 13.sp, color = verde)
                    }
                }
            }

            estado.error?.let {
                Text(c.textoErrorCertificado(it), color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            }

            when {
                estado.cargando -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = verde)
                estado.errorCarga -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.certErrCarga, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = viewModel::reintentarCarga) { Text(c.comReintentar) }
                }
                estado.mios.isEmpty() -> Text(c.certVacio, fontSize = 12.sp, color = gris)
                else -> estado.mios.forEach { TarjetaCertificado(it) }
            }
        }
    }
}

@Composable
private fun TarjetaCertificado(cert: Certificado) {
    val c = LocalCadenas.current
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    val (colorEstado, icono) = when (cert.estado) {
        EstadoCertificado.PENDIENTE -> Color(0xFFD97706) to Icons.Default.HourglassTop
        EstadoCertificado.APROBADO -> Color(0xFF16A34A) to Icons.Default.CheckCircle
        EstadoCertificado.RECHAZADO -> Color(0xFFDC2626) to Icons.Default.Cancel
    }
    // Aprobado: lo que fijó la persona que revisó; si no, la propuesta de la IA
    val tipo = cert.final?.tipo ?: cert.propuesta?.tipo
    val entidad = cert.final?.entidad ?: cert.propuesta?.entidad
    val caducidad = (cert.final?.caducidad ?: cert.propuesta?.caducidad)

    OutlinedCard(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icono, null, tint = colorEstado, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(c.estadoCertificado(cert), color = colorEstado, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            if (cert.propuesta != null) {
                if (cert.estado == EstadoCertificado.PENDIENTE) {
                    Text(c.certPropuesta, fontSize = 12.sp, color = gris)
                    FilaCert(c.certTitular, cert.propuesta.titular)
                    FilaCert(c.certNumero, cert.propuesta.numero)
                }
                FilaCert(c.certTipo, tipo?.let { c.tipoCertificado(it) })
                FilaCert(c.certEntidad, entidad)
                FilaCert(c.certCaducidad, caducidad?.let { PresentacionCertificado.fechaDeIso(it) })
                if (cert.estado == EstadoCertificado.PENDIENTE && cert.coincideNombre != null) {
                    val coincide = cert.coincideNombre
                    Text(
                        if (coincide) c.certCoincide else c.certNoCoincide,
                        fontSize = 12.sp,
                        color = if (coincide) Color(0xFF16A34A) else Color(0xFFD97706)
                    )
                }
            }
        }
    }
}

@Composable
private fun FilaCert(etiqueta: String, valor: String?) {
    if (valor.isNullOrBlank()) return
    Row {
        Text("$etiqueta: ", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}
