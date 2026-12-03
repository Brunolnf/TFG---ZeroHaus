package com.example.zerohaus.UserInterface

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.zerohaus.Modelos.Certificado
import com.example.zerohaus.Modelos.DecisionCertificado
import com.example.zerohaus.Modelos.DecisionDisputa
import com.example.zerohaus.Modelos.PresentacionCertificado
import com.example.zerohaus.Modelos.TiposCertificado
import com.example.zerohaus.Util.getCadenas
import com.example.zerohaus.Util.tipoCertificado
import com.example.zerohaus.Modelos.Denuncia
import com.example.zerohaus.Modelos.FormatoPago
import com.example.zerohaus.Modelos.Pago
import com.example.zerohaus.Util.textoEstado
import com.example.zerohaus.Modelos.Moderacion
import com.example.zerohaus.Modelos.Usuario
import java.text.SimpleDateFormat
import com.example.zerohaus.Util.AdminConfig
import com.example.zerohaus.ViewModel.AdminViewModel
import java.util.*

private val VERDE = Color(0xFF16A34A)
private val ROJO = Color(0xFFDC2626)
private val NARANJA = Color(0xFFD97706)
private val AZUL = Color(0xFF2563EB)

/**
 * Panel de administración (solo con el custom claim `admin`): buscar,
 * crear, editar, bloquear y eliminar usuarios. Se deja en español a propósito:
 * solo lo usa el propietario de la app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(
    viewModel: AdminViewModel,
    onCerrarSesion: () -> Unit
) {
    LaunchedEffect(Unit) { viewModel.cargar(); viewModel.escucharDenuncias(); viewModel.escucharDisputas(); viewModel.escucharAtencion(); viewModel.escucharCertificados() }

    val context = LocalContext.current
    // Al salir del panel se borran los certificados descargados a la caché
    DisposableEffect(Unit) { onDispose { viewModel.borrarArchivosDescargados(context) } }
    var pestana by remember { mutableIntStateOf(0) }
    var denunciaBloquear by remember { mutableStateOf<Denuncia?>(null) }
    val pendientes = viewModel.denuncias.count { it.estado == Denuncia.ESTADO_PENDIENTE }
    var disputaResolver by remember { mutableStateOf<Pair<Pago, DecisionDisputa>?>(null) }
    var mostrarCrear by remember { mutableStateOf(false) }
    var usuarioEditar by remember { mutableStateOf<Usuario?>(null) }
    var usuarioConfirmarEliminar by remember { mutableStateOf<Usuario?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Panel de administración", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            "${viewModel.usuarios.size} usuarios",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.cargar() }) {
                        Icon(Icons.Default.Refresh, "Recargar", tint = Color.White)
                    }
                    IconButton(onClick = onCerrarSesion) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, "Cerrar sesión", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VERDE,
                    titleContentColor = Color.White
                )
            )
        },
        floatingActionButton = {
            if (pestana == 0) ExtendedFloatingActionButton(
                onClick = { mostrarCrear = true },
                containerColor = VERDE,
                contentColor = Color.White,
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Nuevo usuario", fontWeight = FontWeight.SemiBold) }
            )
        },
        snackbarHost = {
            val msg = viewModel.mensaje.value ?: viewModel.error.value
            ZeroToast(
                mensaje   = msg,
                tipo      = if (viewModel.error.value != null) ToastTipo.ERROR else ToastTipo.EXITO,
                alOcultar = { viewModel.limpiarMensaje(); viewModel.limpiarError() }
            )
        }
    ) { pv ->
        Column(Modifier.fillMaxSize().padding(pv)) {

            ScrollableTabRow(selectedTabIndex = pestana, edgePadding = 0.dp, containerColor = MaterialTheme.colorScheme.surface) {
                Tab(selected = pestana == 0, onClick = { pestana = 0 }, text = { Text("Usuarios") })
                Tab(
                    selected = pestana == 1,
                    onClick = { pestana = 1 },
                    text = { Text(if (pendientes > 0) "Denuncias ($pendientes)" else "Denuncias") }
                )
                Tab(
                    selected = pestana == 2,
                    onClick = { pestana = 2 },
                    text = { Text(if (viewModel.disputas.isNotEmpty()) "Disputas (${viewModel.disputas.size})" else "Disputas") }
                )
                Tab(
                    selected = pestana == 3,
                    onClick = { pestana = 3 },
                    text = { Text(if (viewModel.atencion.isNotEmpty()) "Requieren atención (${viewModel.atencion.size})" else "Requieren atención") }
                )
                Tab(
                    selected = pestana == 4,
                    onClick = { pestana = 4 },
                    text = { Text(if (viewModel.certificados.isNotEmpty()) "Certificados (${viewModel.certificados.size})" else "Certificados") }
                )
            }

            if (pestana == 4) {
                ListaCertificados(viewModel)
                return@Column
            }

            if (pestana == 2) {
                ListaDisputas(viewModel = viewModel, onResolver = { p, d -> disputaResolver = p to d })
                return@Column
            }
            if (pestana == 3) {
                ListaAtencion(viewModel)
                return@Column
            }

            if (pestana == 1) {
                ListaDenuncias(
                    viewModel = viewModel,
                    onBloquearCuenta = { denunciaBloquear = it }
                )
                return@Column
            }

            OutlinedTextField(
                value = viewModel.filtro.value,
                onValueChange = { viewModel.filtro.value = it },
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                placeholder = { Text("Buscar por nombre o email") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = VERDE, cursorColor = VERDE)
            )
            if (viewModel.cargando.value) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = VERDE)
                }
            } else {
                val lista = viewModel.usuariosFiltrados()
                if (lista.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Sin resultados", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val miUid = AdminConfig.adminUid
                        items(lista, key = { it.uid }) { u ->
                            UsuarioCard(
                                usuario = u,
                                esAdminProtegido = miUid != null && u.uid == miUid,
                                onEditar = { usuarioEditar = u },
                                onBloquear = { viewModel.toggleBloqueo(u) },
                                onVerificarEmail = { viewModel.marcarEmailVerificado(u) },
                                onEliminar = { usuarioConfirmarEliminar = u }
                            )
                        }
                        item { Spacer(Modifier.height(80.dp)) }
                    }
                }
            }
        }
    }

    // Confirmación de resolver una disputa (mueve dinero: no se puede deshacer)
    disputaResolver?.let { (pago, decision) ->
        val importe = FormatoPago.importe(pago.importeCent, pago.moneda)
        val liberar = decision == DecisionDisputa.LIBERAR
        AlertDialog(
            onDismissRequest = { disputaResolver = null },
            icon = { Icon(Icons.Default.Gavel, null, tint = if (liberar) VERDE else ROJO) },
            title = { Text(if (liberar) "Liberar al profesional" else "Reembolsar al cliente") },
            text = {
                Text(
                    if (liberar) "¿Liberar $importe a ${viewModel.nombreDe(pago.profesional)}? El cliente no recibirá el dinero. No se puede deshacer."
                    else "¿Reembolsar $importe a ${viewModel.nombreDe(pago.cliente)}? El profesional no recibirá el dinero. No se puede deshacer."
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.resolverDisputa(pago, decision); disputaResolver = null },
                    colors = ButtonDefaults.buttonColors(containerColor = if (liberar) VERDE else ROJO)
                ) { Text(if (liberar) "Liberar" else "Reembolsar", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { disputaResolver = null }) { Text("Cancelar") } }
        )
    }

    // Confirmación de bloquear la cuenta de un denunciado
    denunciaBloquear?.let { d ->
        AlertDialog(
            onDismissRequest = { denunciaBloquear = null },
            icon = { Icon(Icons.Default.Lock, null, tint = NARANJA) },
            title = { Text("Bloquear cuenta") },
            text = { Text("¿Bloquear la cuenta de ${viewModel.nombreDe(d.objetivo)}? No podrá iniciar sesión hasta que la desbloquees.") },
            confirmButton = {
                Button(
                    onClick = { viewModel.bloquearCuenta(d.objetivo); denunciaBloquear = null },
                    colors = ButtonDefaults.buttonColors(containerColor = ROJO)
                ) { Text("Bloquear", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { denunciaBloquear = null }) { Text("Cancelar") } }
        )
    }

    // Diálogo Crear
    if (mostrarCrear) {
        DialogoCrearUsuario(
            cargando = viewModel.cargando.value,
            onCancelar = { mostrarCrear = false },
            onCrear = { nombre, email, password, tipo ->
                viewModel.crear(nombre, email, password, tipo) {
                    mostrarCrear = false
                }
            }
        )
    }

    // Diálogo Editar
    usuarioEditar?.let { u ->
        DialogoEditarUsuario(
            usuario = u,
            cargando = viewModel.cargando.value,
            onCancelar = { usuarioEditar = null },
            onGuardar = { nombre, tipo ->
                viewModel.actualizar(u.uid, nombre, tipo) {
                    usuarioEditar = null
                }
            }
        )
    }

    // Confirmación eliminar
    usuarioConfirmarEliminar?.let { u ->
        AlertDialog(
            onDismissRequest = { usuarioConfirmarEliminar = null },
            icon = { Icon(Icons.Default.Delete, null, tint = ROJO) },
            title = { Text("Eliminar usuario") },
            text = {
                Text(
                    "¿Seguro que quieres eliminar a ${u.nombre.ifBlank { u.email }}?\n\n" +
                            "Se borrarán todos sus datos: viviendas, informes, chats, valoraciones y suscripciones."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.eliminar(u)
                        usuarioConfirmarEliminar = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ROJO)
                ) { Text("Eliminar", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { usuarioConfirmarEliminar = null }) { Text("Cancelar") }
            }
        )
    }

}

@Composable
private fun ListaDenuncias(viewModel: AdminViewModel, onBloquearCuenta: (Denuncia) -> Unit) {
    if (viewModel.cargandoDenuncias.value) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = VERDE) }
        return
    }
    if (viewModel.denuncias.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No hay denuncias", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val sdf = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-ES")) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(viewModel.denuncias, key = { it.id }) { d ->
            DenunciaCard(
                denuncia = d,
                autor = viewModel.nombreDe(d.autor),
                objetivo = viewModel.nombreDe(d.objetivo),
                fecha = if (d.fecha > 0) sdf.format(Date(d.fecha)) else "—",
                onRevisada = { viewModel.marcarDenuncia(d, Denuncia.ESTADO_REVISADA) },
                onDescartar = { viewModel.marcarDenuncia(d, Denuncia.ESTADO_DESCARTADA) },
                onBloquearCuenta = { onBloquearCuenta(d) }
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ListaDisputas(viewModel: AdminViewModel, onResolver: (Pago, DecisionDisputa) -> Unit) {
    if (viewModel.cargandoDisputas.value) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = VERDE) }
        return
    }
    if (viewModel.disputas.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No hay disputas abiertas", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val sdf = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-ES")) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(viewModel.disputas, key = { it.id }) { p ->
            val gris = MaterialTheme.colorScheme.onSurfaceVariant
            val ocupado = viewModel.resolviendo.value != null
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EtiquetaMini("En disputa", ROJO)
                        Spacer(Modifier.weight(1f))
                        val fecha = p.disputa?.fecha ?: 0L
                        Text(if (fecha > 0) sdf.format(Date(fecha)) else "—", fontSize = 11.sp, color = gris)
                    }
                    Text(
                        "${FormatoPago.importe(p.importeCent, p.moneda)} (comisión ${FormatoPago.importe(p.comisionCent, p.moneda)}, neto ${FormatoPago.importe(p.netoCent, p.moneda)})",
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp
                    )
                    Text("Cliente: ${viewModel.nombreDe(p.cliente)}", fontSize = 13.sp)
                    Text("Profesional: ${viewModel.nombreDe(p.profesional)}", fontSize = 13.sp)
                    if (p.descripcion.isNotBlank()) Text("Trabajo: ${p.descripcion}", fontSize = 13.sp, color = gris)
                    Text("Motivo: «${p.disputa?.motivo.orEmpty()}»", fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onResolver(p, DecisionDisputa.LIBERAR) }, enabled = !ocupado,
                            colors = ButtonDefaults.buttonColors(containerColor = VERDE)
                        ) { Text("Liberar al profesional", fontSize = 12.sp, color = Color.White) }
                        OutlinedButton(
                            onClick = { onResolver(p, DecisionDisputa.REEMBOLSAR) }, enabled = !ocupado
                        ) { Text("Reembolsar al cliente", fontSize = 12.sp, color = ROJO) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** Pagos que el servidor marca con `requiereAdmin`: solo informativo. */
@Composable
private fun ListaAtencion(viewModel: AdminViewModel) {
    if (viewModel.cargandoAtencion.value) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = VERDE) }
        return
    }
    if (viewModel.atencion.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No hay pagos que requieran atención", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val es = remember { com.example.zerohaus.Util.getCadenas("Español") }
    val sdf = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-ES")) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(viewModel.atencion, key = { it.id }) { p ->
            val gris = MaterialTheme.colorScheme.onSurfaceVariant
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EtiquetaMini(es.textoEstado(p.estado), NARANJA)
                        Spacer(Modifier.weight(1f))
                        Text(FormatoPago.importe(p.importeCent, p.moneda), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                    Text("Cliente: ${viewModel.nombreDe(p.cliente)}", fontSize = 13.sp)
                    Text("Profesional: ${viewModel.nombreDe(p.profesional)}", fontSize = 13.sp)
                    if (p.descripcion.isNotBlank()) Text("Trabajo: ${p.descripcion}", fontSize = 13.sp, color = gris)
                    p.liberacion?.let { l ->
                        val prox = l.proximoIntento?.takeIf { it > 0 }?.let { " (próximo intento: ${sdf.format(Date(it))})" }.orEmpty()
                        Text("Fallos al liberar: ${l.fallos}$prox", fontSize = 13.sp)
                    }
                    p.contracargo?.let { c ->
                        val res = when (c.resultado) {
                            com.example.zerohaus.Modelos.ResultadoContracargo.GANADO -> "ganado"
                            com.example.zerohaus.Modelos.ResultadoContracargo.PERDIDO -> "perdido"
                            com.example.zerohaus.Modelos.ResultadoContracargo.DESCONOCIDO -> "abierto"
                        }
                        val f = if (c.fecha > 0) " (${sdf.format(Date(c.fecha))})" else ""
                        Text("Contracargo: $res$f", fontSize = 13.sp, color = ROJO)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun DenunciaCard(
    denuncia: Denuncia,
    autor: String,
    objetivo: String,
    fecha: String,
    onRevisada: () -> Unit,
    onDescartar: () -> Unit,
    onBloquearCuenta: () -> Unit
) {
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    val colorEstado = when (denuncia.estado) {
        Denuncia.ESTADO_REVISADA -> VERDE
        Denuncia.ESTADO_DESCARTADA -> gris
        else -> NARANJA
    }
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EtiquetaMini(Moderacion.etiquetaMotivo(denuncia.motivo), ROJO)
                EtiquetaMini(Moderacion.etiquetaContexto(denuncia.contexto), AZUL)
                EtiquetaMini(denuncia.estado, colorEstado)
                Spacer(Modifier.weight(1f))
                Text(fecha, fontSize = 11.sp, color = gris)
            }
            Text("Autor: $autor", fontSize = 13.sp)
            Text("Denunciado: $objetivo", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (denuncia.comentario.isNotBlank()) {
                Text("«${denuncia.comentario}»", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
            }
            val evidencia = Moderacion.resumenEvidencia(denuncia.evidencia)
            if (evidencia.isNotEmpty()) {
                Text(
                    evidencia,
                    fontSize = 11.sp,
                    color = gris,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(gris.copy(alpha = 0.08f))
                        .padding(8.dp)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (denuncia.estado == Denuncia.ESTADO_PENDIENTE) {
                    TextButton(onClick = onRevisada, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Marcar revisada", color = VERDE, fontSize = 12.sp)
                    }
                    TextButton(onClick = onDescartar, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Descartar", color = gris, fontSize = 12.sp)
                    }
                }
                TextButton(onClick = onBloquearCuenta, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Bloquear cuenta", color = ROJO, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun UsuarioCard(
    usuario: Usuario,
    esAdminProtegido: Boolean,
    onEditar: () -> Unit,
    onBloquear: () -> Unit,
    onVerificarEmail: () -> Unit,
    onEliminar: () -> Unit
) {
    var menuExpandido by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Avatar
            val (colorAvatar, inicial) = avatarColor(usuario)
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(50))
                    .background(colorAvatar.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(inicial, color = colorAvatar, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            Spacer(Modifier.width(12.dp))

            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        usuario.nombre.ifBlank { "(sin nombre)" },
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (esAdminProtegido) {
                        Spacer(Modifier.width(6.dp))
                        EtiquetaMini("ADMIN", VERDE)
                    }
                }
                Text(
                    usuario.email,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EtiquetaMini(usuario.tipoUsuario, AZUL)
                    if (usuario.bloqueado) EtiquetaMini("Bloqueado", NARANJA)
                    else EtiquetaMini("Activo", VERDE)
                }
            }

            // Menú de acciones
            Box {
                IconButton(
                    onClick = { menuExpandido = true },
                    enabled = !esAdminProtegido
                ) {
                    Icon(
                        Icons.Default.MoreVert,
                        "Acciones",
                        tint = if (esAdminProtegido)
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
                DropdownMenu(
                    expanded = menuExpandido,
                    onDismissRequest = { menuExpandido = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Editar") },
                        leadingIcon = { Icon(Icons.Default.Edit, null, tint = AZUL) },
                        onClick = { menuExpandido = false; onEditar() }
                    )
                    DropdownMenuItem(
                        text = { Text(if (usuario.bloqueado) "Desbloquear" else "Bloquear") },
                        leadingIcon = {
                            Icon(
                                if (usuario.bloqueado) Icons.Default.LockOpen else Icons.Default.Lock,
                                null,
                                tint = NARANJA
                            )
                        },
                        onClick = { menuExpandido = false; onBloquear() }
                    )
                    // Para cuentas que no pueden recibir el código por email
                    // (p. ej. la cuenta de prueba de los revisores de Google Play)
                    DropdownMenuItem(
                        text = { Text("Marcar email como verificado") },
                        leadingIcon = { Icon(Icons.Default.MarkEmailRead, null, tint = VERDE) },
                        onClick = { menuExpandido = false; onVerificarEmail() }
                    )
                    DropdownMenuItem(
                        text = { Text("Eliminar", color = ROJO) },
                        leadingIcon = { Icon(Icons.Default.Delete, null, tint = ROJO) },
                        onClick = { menuExpandido = false; onEliminar() }
                    )
                }
            }
        }
    }
}

@Composable
private fun EtiquetaMini(texto: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.13f))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(texto, color = color, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun avatarColor(u: Usuario): Pair<Color, String> {
    val inicial = (u.nombre.firstOrNull() ?: u.email.firstOrNull() ?: '?').uppercaseChar().toString()
    val colores = listOf(VERDE, AZUL, NARANJA, Color(0xFF7C3AED), Color(0xFFEA580C))
    val hash = (u.uid.hashCode() and Int.MAX_VALUE) % colores.size
    return colores[hash] to inicial
}

@Composable
private fun DialogoCrearUsuario(
    cargando: Boolean,
    onCancelar: () -> Unit,
    onCrear: (nombre: String, email: String, password: String, tipo: String) -> Unit
) {
    var nombre by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var tipo by remember { mutableStateOf("Propietario") }
    var mostrarPwd by remember { mutableStateOf(false) }

    val valido = nombre.isNotBlank() &&
            android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches() &&
            password.length >= 8 && password.any { it.isDigit() } && password.any { it.isLetter() }

    AlertDialog(
        onDismissRequest = { if (!cargando) onCancelar() },
        title = { Text("Nuevo usuario", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nombre,
                    onValueChange = { nombre = it },
                    label = { Text("Nombre") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = VERDE, cursorColor = VERDE)
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it.trim() },
                    label = { Text("Email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = VERDE, cursorColor = VERDE)
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Contraseña (min 8, con letra y número)") },
                    singleLine = true,
                    visualTransformation = if (mostrarPwd) androidx.compose.ui.text.input.VisualTransformation.None
                    else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { mostrarPwd = !mostrarPwd }) {
                            Icon(
                                if (mostrarPwd) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                null
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = VERDE, cursorColor = VERDE)
                )
                SelectorTipo(tipo) { tipo = it }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCrear(nombre.trim(), email.trim(), password, tipo) },
                enabled = valido && !cargando,
                colors = ButtonDefaults.buttonColors(containerColor = VERDE)
            ) {
                if (cargando) {
                    CircularProgressIndicator(
                        Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp
                    )
                } else {
                    Text("Crear")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancelar, enabled = !cargando) { Text("Cancelar") }
        }
    )
}

@Composable
private fun DialogoEditarUsuario(
    usuario: Usuario,
    cargando: Boolean,
    onCancelar: () -> Unit,
    onGuardar: (nombre: String, tipo: String) -> Unit
) {
    var nombre by remember { mutableStateOf(usuario.nombre) }
    var tipo by remember { mutableStateOf(usuario.tipoUsuario) }
    val valido = nombre.isNotBlank()

    AlertDialog(
        onDismissRequest = { if (!cargando) onCancelar() },
        title = { Text("Editar usuario", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(usuario.email, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = nombre,
                    onValueChange = { nombre = it },
                    label = { Text("Nombre") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = VERDE, cursorColor = VERDE)
                )
                SelectorTipo(tipo) { tipo = it }
            }
        },
        confirmButton = {
            Button(
                onClick = { onGuardar(nombre.trim(), tipo) },
                enabled = valido && !cargando,
                colors = ButtonDefaults.buttonColors(containerColor = VERDE)
            ) {
                if (cargando) {
                    CircularProgressIndicator(
                        Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp
                    )
                } else {
                    Text("Guardar")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancelar, enabled = !cargando) { Text("Cancelar") }
        }
    )
}

@Composable
private fun SelectorTipo(tipoActual: String, onCambiar: (String) -> Unit) {
    val opciones = listOf("Propietario", "Técnico", "Empresa")
    Column {
        Text("Tipo de usuario", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            opciones.forEach { op ->
                val sel = op == tipoActual
                FilterChip(
                    selected = sel,
                    onClick = { onCambiar(op) },
                    label = { Text(op) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = VERDE.copy(alpha = 0.15f),
                        selectedLabelColor = VERDE
                    )
                )
            }
        }
    }
}

/** Certificados pendientes: propuesta de la IA, archivo y decisión con confirmación. */
@Composable
private fun ListaCertificados(viewModel: AdminViewModel) {
    if (viewModel.cargandoCertificados.value) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = VERDE) }
        return
    }
    if (viewModel.certificados.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No hay certificados pendientes", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(viewModel.certificados, key = { it.id }) { cert -> CertificadoCard(cert, viewModel) }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CertificadoCard(cert: Certificado, viewModel: AdminViewModel) {
    val context = LocalContext.current
    val es = remember { getCadenas("Español") }
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    val p = cert.propuesta
    val sdf = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-ES")) }
    // El formulario parte de la propuesta de la IA y el administrador la corrige
    var tipo by remember(cert.id) { mutableStateOf(p?.tipo ?: TiposCertificado.OTRO) }
    var entidad by remember(cert.id) { mutableStateOf(p?.entidad.orEmpty()) }
    var caducidad by remember(cert.id) { mutableStateOf(p?.caducidad.orEmpty()) }
    var motivo by remember(cert.id) { mutableStateOf("") }
    var confirmar by remember(cert.id) { mutableStateOf<Boolean?>(null) }   // true = aprobar, false = rechazar
    val ocupado = viewModel.decidiendoCertificado.value != null
    val puedeAprobar = DecisionCertificado.puedeAprobar(entidad, caducidad)

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EtiquetaMini("Pendiente", NARANJA)
                Spacer(Modifier.weight(1f))
                Text(if (cert.creado > 0) sdf.format(Date(cert.creado)) else "—", fontSize = 11.sp, color = gris)
            }
            Text("Profesional: ${viewModel.nombreDe(cert.uid)}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            if (p != null) {
                Text("Propuesta de la IA", fontSize = 12.sp, color = gris)
                Text("Titular: ${p.titular.ifBlank { "—" }}", fontSize = 13.sp)
                Text("Número: ${p.numero.ifBlank { "—" }}", fontSize = 13.sp)
                Text("Tipo: ${es.tipoCertificado(p.tipo)} · Entidad: ${p.entidad.ifBlank { "—" }}", fontSize = 13.sp)
                Text("Caducidad: ${p.caducidad?.let { PresentacionCertificado.fechaDeIso(it) } ?: "sin caducidad"}", fontSize = 13.sp)
            }
            when (cert.coincideNombre) {
                true -> Text("El nombre coincide con el del perfil", fontSize = 13.sp, color = VERDE, fontWeight = FontWeight.Medium)
                false -> Text("El nombre NO coincide con el del perfil", fontSize = 13.sp, color = ROJO, fontWeight = FontWeight.Medium)
                null -> {}
            }
            OutlinedButton(enabled = !viewModel.abriendoArchivo.value, onClick = {
                viewModel.abrirArchivo(context, cert) { uri, mime ->
                    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    runCatching { context.startActivity(intent) }
                }
            }) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Abrir archivo", fontSize = 12.sp)
            }

            Text("Datos definitivos", fontSize = 12.sp, color = gris)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TiposCertificado.TODOS.forEach { t ->
                    FilterChip(selected = t == tipo, onClick = { tipo = t }, label = { Text(es.tipoCertificado(t), fontSize = 12.sp) })
                }
            }
            OutlinedTextField(
                value = entidad, onValueChange = { entidad = it.take(DecisionCertificado.ENTIDAD_MAX) },
                label = { Text("Entidad") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = caducidad, onValueChange = { caducidad = it.take(10) },
                label = { Text("Caducidad (AAAA-MM-DD, vacío = no caduca)") }, singleLine = true,
                isError = !DecisionCertificado.caducidadValida(caducidad), modifier = Modifier.fillMaxWidth(),
                supportingText = if (DecisionCertificado.caducidadPasada(caducidad, System.currentTimeMillis())) {
                    { Text("Aviso: esa fecha ya ha pasado (se puede aprobar igualmente)", color = NARANJA) }
                } else null
            )
            OutlinedTextField(
                value = motivo, onValueChange = { motivo = it.take(DecisionCertificado.MOTIVO_MAX) },
                label = { Text("Motivo del rechazo (obligatorio para rechazar)") }, modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { confirmar = true }, enabled = !ocupado && puedeAprobar,
                    colors = ButtonDefaults.buttonColors(containerColor = VERDE)
                ) { Text("Aprobar", fontSize = 12.sp, color = Color.White) }
                OutlinedButton(
                    onClick = { confirmar = false }, enabled = !ocupado && DecisionCertificado.puedeRechazar(motivo)
                ) { Text("Rechazar", fontSize = 12.sp, color = ROJO) }
            }
        }
    }

    confirmar?.let { aprobar ->
        AlertDialog(
            onDismissRequest = { confirmar = null },
            icon = { Icon(Icons.Default.Verified, null, tint = if (aprobar) VERDE else ROJO) },
            title = { Text(if (aprobar) "Aprobar certificado" else "Rechazar certificado") },
            text = {
                Text(
                    if (aprobar) "¿Aprobar como «${es.tipoCertificado(tipo)}» de ${entidad.trim()}" +
                        (if (caducidad.isBlank()) ", sin caducidad" else ", caduca el ${PresentacionCertificado.fechaDeIso(caducidad.trim())}") +
                        "? Saldrá como distintivo en el perfil público de ${viewModel.nombreDe(cert.uid)} y el archivo se borrará."
                    else "¿Rechazar con el motivo «${motivo.trim()}»? Se lo verá el profesional y el archivo se borrará."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmar = null
                        if (aprobar) viewModel.decidirCertificado(cert, true, tipo = tipo, entidad = entidad, caducidad = caducidad)
                        else viewModel.decidirCertificado(cert, false, motivo = motivo)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (aprobar) VERDE else ROJO)
                ) { Text(if (aprobar) "Aprobar" else "Rechazar", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmar = null }) { Text("Cancelar") } }
        )
    }
}
