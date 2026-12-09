package com.example.zerohaus

import com.example.zerohaus.Modelos.ArchivoCertificado
import com.example.zerohaus.Modelos.Certificacion
import com.example.zerohaus.Modelos.Certificado
import com.example.zerohaus.Modelos.DecisionCertificado
import com.example.zerohaus.Modelos.DisponibilidadCertificados
import com.example.zerohaus.Modelos.ErrorCertificado
import com.example.zerohaus.Modelos.ErroresDecisionCertificado
import com.example.zerohaus.Modelos.ErroresCertificado
import com.example.zerohaus.Modelos.EstadoCertificado
import com.example.zerohaus.Modelos.PresentacionCertificado
import com.example.zerohaus.Modelos.PresentacionCertificado.Vigencia
import com.example.zerohaus.Modelos.Tecnico
import com.example.zerohaus.Modelos.TiposCertificado
import com.example.zerohaus.Modelos.datosPerfilReasignado
import com.example.zerohaus.Util.estadoCertificado
import com.example.zerohaus.Util.getCadenas
import com.example.zerohaus.Util.textoDistintivo
import com.example.zerohaus.Util.textoErrorCertificado
import com.example.zerohaus.Util.tipoCertificado
import com.example.zerohaus.Modelos.FlujoEnvioCertificado
import com.example.zerohaus.Modelos.PropuestaCertificado
import com.example.zerohaus.Modelos.RespuestaEnvio
import com.example.zerohaus.Modelos.ResultadoCertificado
import com.example.zerohaus.Modelos.ServicioCertificados
import com.google.firebase.firestore.util.CustomClassMapper
import com.google.firebase.storage.StorageException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CertificadosTest {

    private val es = getCadenas("Español")
    private val dia = 24L * 60 * 60 * 1000
    // Último milisegundo del 2027-10-05 en Madrid (CEST, UTC+2), como lo guarda el servidor
    private val oct2027 = 1_822_694_400_000L + 22 * 3_600_000L - 1

    // ---- Validación del archivo ----

    @Test fun aceptaPdfJpegYPng() {
        assertNull(ArchivoCertificado.validar("application/pdf", 1000))
        assertNull(ArchivoCertificado.validar("image/jpeg", 1000))
        assertNull(ArchivoCertificado.validar("image/png", 1000))
        assertEquals("pdf", ArchivoCertificado.extension("application/pdf"))
        assertEquals("jpg", ArchivoCertificado.extension("image/jpeg"))
        assertEquals("png", ArchivoCertificado.extension("image/png"))
    }

    @Test fun rechazaOtrosTiposYArchivosVacios() {
        assertEquals(ErrorCertificado.ARCHIVO_NO_VALIDO, ArchivoCertificado.validar("image/gif", 1000))
        assertEquals(ErrorCertificado.ARCHIVO_NO_VALIDO, ArchivoCertificado.validar("text/html", 1000))
        assertEquals(ErrorCertificado.ARCHIVO_NO_VALIDO, ArchivoCertificado.validar(null, 1000))
        assertEquals(ErrorCertificado.ARCHIVO_NO_VALIDO, ArchivoCertificado.validar("application/pdf", 0))
    }

    @Test fun tamanoMenorDeDiezMegas() {
        assertNull(ArchivoCertificado.validar("application/pdf", ArchivoCertificado.MAX_BYTES - 1))
        assertEquals(ErrorCertificado.DEMASIADO_GRANDE, ArchivoCertificado.validar("application/pdf", ArchivoCertificado.MAX_BYTES))
        assertEquals(10L * 1024 * 1024, ArchivoCertificado.MAX_BYTES)
    }

    @Test fun mimeDeCadaExtensionYElegidoSinTipo() {
        assertEquals("application/pdf", ArchivoCertificado.mimeDe("pdf"))
        assertEquals("image/jpeg", ArchivoCertificado.mimeDe("jpg"))
        assertNull(ArchivoCertificado.mimeDe("exe"))
        assertTrue(ArchivoCertificado.esImagenOSinTipo(null))   // la cámara
        assertTrue(ArchivoCertificado.esImagenOSinTipo("image/heic"))
        assertFalse(ArchivoCertificado.esImagenOSinTipo("application/zip"))
    }

    // ---- Errores del servidor ----

    @Test fun cadaMotivoDelServidorTieneSuError() {
        val esperado = mapOf(
            "no_es_profesional" to ErrorCertificado.NO_ES_PROFESIONAL,
            "archivo_no_valido" to ErrorCertificado.ARCHIVO_NO_VALIDO,
            "ilegible" to ErrorCertificado.ILEGIBLE,
            "cupo_ia" to ErrorCertificado.CUPO_IA,
            "limite" to ErrorCertificado.LIMITE,
            "ia_no_disponible" to ErrorCertificado.IA_NO_DISPONIBLE,
            "cert_existente" to ErrorCertificado.CERT_EXISTENTE,
            "certificados_deshabilitados" to ErrorCertificado.DESHABILITADOS
        )
        esperado.forEach { (motivo, error) ->
            assertEquals(motivo, error, ErroresCertificado.clasificar(false, "FAILED_PRECONDITION", mapOf("motivo" to motivo)))
        }
    }

    @Test fun losMotivosDelServidorSeCubrenTodos() {
        val py = listOf(java.io.File("../functions/certificados.py"), java.io.File("functions/certificados.py")).firstOrNull { it.isFile }?.readText()
        org.junit.Assume.assumeTrue("No se encuentra functions/certificados.py", py != null)
        // Los de enviar (los de decidir los clasifica ErroresDecisionCertificado)
        val enviar = py!!.substringAfter("# certificados_enviar").substringBefore("# certificados_decidir")
        val delServidor = Regex("""^\s+"([a-z_]+)": \(_F\.""", RegexOption.MULTILINE).findAll(enviar).map { it.groupValues[1] }.toSet()
        org.junit.Assume.assumeTrue(delServidor.isNotEmpty())
        val sinClasificar = delServidor - ErroresCertificado.MOTIVOS.keys - setOf("cuenta_en_borrado")
        assertEquals("Motivos de certificados_enviar sin clasificar en la app", emptySet<String>(), sinClasificar)
    }

    // ---- Interruptor certificados_habilitados ----

    @Test fun apagadoSoloSeOcultaLaSeccionDelPerfil() {
        val apagado = DisponibilidadCertificados.visibilidad(false)
        assertFalse(apagado.seccionPerfil)
        // Datos verificados y decisiones pendientes: siempre
        assertTrue(apagado.distintivosPublicos)
        assertTrue(apagado.pestanaAdmin)
    }

    @Test fun encendidoSeVeTodo() {
        val encendido = DisponibilidadCertificados.visibilidad(true)
        assertTrue(encendido.seccionPerfil && encendido.distintivosPublicos && encendido.pestanaAdmin)
    }

    @Test fun elParametroSeLlamaComoEnRemoteConfig() {
        assertEquals("certificados_habilitados", DisponibilidadCertificados.PARAMETRO)
        val plantilla = listOf(java.io.File("../remoteconfig.template.json"), java.io.File("remoteconfig.template.json")).firstOrNull { it.isFile }?.readText()
        org.junit.Assume.assumeTrue("No se encuentra remoteconfig.template.json", plantilla != null)
        assertTrue(plantilla!!.contains("\"${DisponibilidadCertificados.PARAMETRO}\""))
    }

    @Test fun losDistintivosAprobadosVigentesSeSiguenMostrandoConLaSeccionOculta() {
        val ahora = 1_000L
        val vigente = Certificacion(certId = "a", tipo = "gas", entidad = "X", caducidad = null, verificadoEn = 1L)
        val caducado = Certificacion(certId = "b", tipo = "gas", entidad = "X", caducidad = 500L, verificadoEn = 1L)
        assertFalse(DisponibilidadCertificados.visibilidad(false).seccionPerfil)
        assertEquals(listOf(vigente), PresentacionCertificado.visibles(listOf(vigente, caducado), ahora))
    }

    @Test fun redYCodigosSinMotivo() {
        assertEquals(ErrorCertificado.SIN_CONEXION, ErroresCertificado.clasificar(true, "INTERNAL", mapOf("motivo" to "cupo_ia")))
        assertEquals(ErrorCertificado.SIN_CONEXION, ErroresCertificado.clasificar(false, "UNAVAILABLE", null))
        assertEquals(ErrorCertificado.LIMITE, ErroresCertificado.clasificar(false, "RESOURCE_EXHAUSTED", null))
        assertEquals(ErrorCertificado.NO_DISPONIBLE, ErroresCertificado.clasificar(false, "INTERNAL", null))
        assertEquals(ErrorCertificado.NO_DISPONIBLE, ErroresCertificado.clasificar(false, "INTERNAL", mapOf("motivo" to "otra_cosa")))
        assertEquals(ErrorCertificado.NO_DISPONIBLE, ErroresCertificado.clasificar(false, null, "texto"))
    }

    @Test fun soloLoInesperadoSeRegistra() {
        assertTrue(ErroresCertificado.esInesperado(ErrorCertificado.NO_DISPONIBLE))
        assertTrue(ErroresCertificado.esInesperado(ErrorCertificado.IA_NO_DISPONIBLE))
        assertFalse(ErroresCertificado.esInesperado(ErrorCertificado.CUPO_IA))
        assertFalse(ErroresCertificado.esInesperado(ErrorCertificado.SIN_CONEXION))
    }

    @Test fun cadaErrorTieneTextoPropioEnTodosLosIdiomas() {
        val idiomas = listOf("Español", "English", "Català", "Euskara", "Galego", "Português", "Français",
            "Deutsch", "Italiano", "العربية", "中文", "Română", "Nederlands", "Polski")
        idiomas.forEach { idioma ->
            val c = getCadenas(idioma)
            val textos = ErrorCertificado.entries.map { c.textoErrorCertificado(it) }
            textos.forEach { assertTrue("$idioma: texto vacío", it.isNotBlank()) }
            assertEquals("$idioma: textos repetidos", textos.size, textos.toSet().size)
            TiposCertificado.TODOS.forEach { assertTrue(c.tipoCertificado(it).isNotBlank()) }
        }
    }

    // ---- Estado y caducidad ----

    @Test fun estadoDesconocidoSeTrataComoPendiente() {
        assertEquals(EstadoCertificado.APROBADO, EstadoCertificado.desde("aprobado"))
        assertEquals(EstadoCertificado.RECHAZADO, EstadoCertificado.desde("rechazado"))
        assertEquals(EstadoCertificado.PENDIENTE, EstadoCertificado.desde("pendiente"))
        assertEquals(EstadoCertificado.PENDIENTE, EstadoCertificado.desde("algo_nuevo"))
        assertEquals(EstadoCertificado.PENDIENTE, EstadoCertificado.desde(null))
    }

    private fun doc(estado: String, motivo: String = "") = Certificado.deMapa(
        "c1", mapOf("uid" to "u", "estado" to estado, "motivoRechazo" to motivo, "ruta" to "certificados/u/c1.pdf")
    )

    @Test fun textoDeEstadoConMotivoSoloEnRechazo() {
        assertEquals("En revisión", es.estadoCertificado(doc("pendiente")))
        assertEquals("Aprobado", es.estadoCertificado(doc("aprobado", "no se usa")))
        assertEquals("Rechazado: Documento caducado", es.estadoCertificado(doc("rechazado", " Documento caducado ")))
        assertEquals("Rechazado", es.estadoCertificado(doc("rechazado")))
    }

    @Test fun vigenciaHastaQueTerminaElDia() {
        assertEquals(Vigencia.SIN_CADUCIDAD, PresentacionCertificado.vigencia(null, oct2027))
        assertEquals(Vigencia.VIGENTE, PresentacionCertificado.vigencia(oct2027, oct2027 - dia))
        assertEquals(Vigencia.VIGENTE, PresentacionCertificado.vigencia(oct2027, oct2027))
        assertEquals(Vigencia.CADUCADO, PresentacionCertificado.vigencia(oct2027, oct2027 + 1))
    }

    @Test fun fechasEnUtcSinDesfaseDeZonaHoraria() {
        assertEquals("05/10/2027", PresentacionCertificado.fecha(oct2027))
        assertEquals("05/10/2027", PresentacionCertificado.fechaDeIso("2027-10-05"))
        assertEquals("no-es-fecha", PresentacionCertificado.fechaDeIso("no-es-fecha"))
    }

    @Test fun elPerfilPublicoOcultaLasCaducadas() {
        val vigente = Certificacion("a", "gas", "Colegio", oct2027, 1L)
        val sinCaducidad = Certificacion("b", "rite", "Industria", null, 1L)
        val caducada = Certificacion("c", "otro", "X", oct2027 - 400 * dia, 1L)
        val visibles = PresentacionCertificado.visibles(listOf(vigente, sinCaducidad, caducada), oct2027 - dia)
        assertEquals(listOf("a", "b"), visibles.map { it.certId })
    }

    @Test fun distintivoSoloConTipoEntidadYCaducidad() {
        val (titulo, caduca) = es.textoDistintivo(Certificacion("a", "gas", "Colegio de Gas", oct2027, 1L))
        assertEquals("Instalador de gas · Colegio de Gas", titulo)
        assertEquals("Caduca el 05/10/2027", caduca)
        val (t2, c2) = es.textoDistintivo(Certificacion("b", "tipo_raro", "", null, null))
        assertEquals("Otra certificación", t2)
        assertNull(c2)
    }

    @Test fun leeLasCertificacionesDelPerfilIgnorandoLoMalformado() {
        val lista = Certificacion.listaDe(listOf(
            mapOf("certId" to "a", "tipo" to "electricista", "entidad" to "E", "caducidad" to oct2027, "verificadoEn" to 5L),
            mapOf("tipo" to "gas"),               // sin certId
            "texto",
            mapOf("certId" to "b", "tipo" to "nuevo", "caducidad" to null)
        ))
        assertEquals(listOf("a", "b"), lista.map { it.certId })
        assertEquals(oct2027, lista[0].caducidad)
        assertEquals("otro", lista[1].tipo)
        assertNull(lista[1].caducidad)
        assertTrue(Certificacion.listaDe(null).isEmpty())
        assertTrue(Certificacion.listaDe("x").isEmpty())
    }

    @Test fun leeUnDocumentoDeCertificados() {
        val c = Certificado.deMapa("id1", mapOf(
            "uid" to "u1", "tecnicoId" to "t1", "ruta" to "certificados/u1/id1.pdf", "estado" to "pendiente",
            "propuesta" to mapOf("titular" to "Ana", "entidad" to "Col", "numero" to "123", "tipo" to "rite", "caducidad" to "2027-10-05"),
            "coincideNombre" to false, "creado" to 10L
        ))
        assertEquals("Ana", c.propuesta?.titular)
        assertEquals("2027-10-05", c.propuesta?.caducidad)
        assertEquals(false, c.coincideNombre)
        assertNull(c.final)
        assertNull(Certificado.deMapa("x", emptyMap()).propuesta)
    }

    // ---- Formulario del administrador ----

    @Test fun caducidadVaciaOFechaRealDelCalendario() {
        assertTrue(DecisionCertificado.caducidadValida(""))
        assertTrue(DecisionCertificado.caducidadValida("2027-10-05"))
        assertTrue(DecisionCertificado.caducidadValida(" 2028-02-29 "))
        assertFalse(DecisionCertificado.caducidadValida("2027-02-29"))
        assertFalse(DecisionCertificado.caducidadValida("05/10/2027"))
        assertFalse(DecisionCertificado.caducidadValida("2027-13-01"))
    }

    @Test fun aprobarPideEntidadYRechazarPideMotivo() {
        assertTrue(DecisionCertificado.puedeAprobar("Colegio", ""))
        assertFalse(DecisionCertificado.puedeAprobar("  ", ""))
        assertFalse(DecisionCertificado.puedeAprobar("Colegio", "mañana"))
        assertTrue(DecisionCertificado.puedeRechazar("Ilegible"))
        assertFalse(DecisionCertificado.puedeRechazar("   "))
        assertFalse(DecisionCertificado.puedeRechazar("x".repeat(DecisionCertificado.MOTIVO_MAX + 1)))
    }

    // ---- El perfil no escribe `certificaciones` ----

    @Test fun elPerfilNoSerializaCertificaciones() {
        val t = Tecnico(id = "u", uid = "u", nombre = "Ana",
            certificaciones = listOf(Certificacion("a", "gas", "E", null, 1L)))
        val mapa = CustomClassMapper.convertToPlainJavaTypes(t) as Map<*, *>
        assertFalse(mapa.containsKey("certificaciones"))
        assertEquals("Ana", mapa["nombre"])
    }

    @Test fun reparaYClonarNoReenvianCertificaciones() {
        val datos = datosPerfilReasignado(
            mapOf("nombre" to "Ana", "emailVerificado" to true, "certificaciones" to listOf(mapOf("certId" to "a"))), "nuevo"
        )
        assertFalse(datos.containsKey("certificaciones"))
        assertFalse(datos.containsKey("emailVerificado"))
        assertEquals("nuevo", datos["uid"])
    }

    // ---- Errores de Storage ----

    @Test fun erroresDeStorageSeVenConSuMotivo() {
        assertEquals(ErrorCertificado.SIN_CONEXION, ErroresCertificado.clasificarStorage(true, StorageException.ERROR_NOT_AUTHORIZED))
        assertEquals(ErrorCertificado.SIN_CONEXION, ErroresCertificado.clasificarStorage(false, StorageException.ERROR_RETRY_LIMIT_EXCEEDED))
        assertEquals(ErrorCertificado.SIN_PERMISO, ErroresCertificado.clasificarStorage(false, StorageException.ERROR_NOT_AUTHORIZED))
        assertEquals(ErrorCertificado.SIN_PERMISO, ErroresCertificado.clasificarStorage(false, StorageException.ERROR_NOT_AUTHENTICATED))
        assertEquals(ErrorCertificado.NO_DISPONIBLE, ErroresCertificado.clasificarStorage(false, StorageException.ERROR_UNKNOWN))
        assertEquals(ErrorCertificado.NO_DISPONIBLE, ErroresCertificado.clasificarStorage(false, null))
        assertTrue(ErroresCertificado.esInesperado(ErrorCertificado.SIN_PERMISO))
        assertFalse(ErroresCertificado.esInesperado(ErrorCertificado.SIN_CONEXION))
    }

    // ---- Reintento sin duplicados ----

    private class Falso : ServicioCertificados {
        var ids = 0
        val subidos = mutableSetOf<String>()
        var subidas = 0
        var lecturas = mutableListOf<ResultadoCertificado<RespuestaEnvio>>()
        var enviado: RespuestaEnvio? = null
        val llamadasA = mutableListOf<String>()
        var falloSubida: ErrorCertificado? = null
        override fun nuevoId() = "id${++ids}"
        override suspend fun existeArchivo(certId: String, ext: String) = "$certId.$ext" in subidos
        override suspend fun subir(certId: String, ext: String, bytes: ByteArray): ErrorCertificado? {
            falloSubida?.let { return it }
            subidas++; subidos += "$certId.$ext"; return null
        }
        override suspend fun pedirLectura(certId: String, ext: String): ResultadoCertificado<RespuestaEnvio> {
            llamadasA += certId; return lecturas.removeAt(0)
        }
        override suspend fun leerEnviado(certId: String) = enviado
    }

    private val ok = ResultadoCertificado.Ok(RespuestaEnvio(null, true))
    private val bytes = ByteArray(3)

    @Test fun reintentarTrasFalloDelServidorNoVuelveASubir() = runBlocking {
        val f = Falso(); val flujo = FlujoEnvioCertificado(f)
        f.lecturas += ResultadoCertificado.Error(ErrorCertificado.IA_NO_DISPONIBLE)
        f.lecturas += ok
        assertTrue(flujo.enviar("pdf", bytes) is ResultadoCertificado.Error)
        assertEquals("id1", flujo.pendiente?.certId)
        assertTrue(flujo.enviar("pdf", bytes) is ResultadoCertificado.Ok)
        assertEquals(1, f.subidas)
        assertEquals(listOf("id1", "id1"), f.llamadasA)
        assertNull(flujo.pendiente)
    }

    @Test fun otroArchivoEnElReintentoUsaUnCertIdNuevo() = runBlocking {
        val f = Falso(); val flujo = FlujoEnvioCertificado(f)
        f.lecturas += ResultadoCertificado.Error(ErrorCertificado.IA_NO_DISPONIBLE)
        flujo.enviar("pdf", bytes)
        f.lecturas += ok
        flujo.enviar("pdf", byteArrayOf(9, 9, 9))
        assertEquals(listOf("id1", "id2"), f.llamadasA)
        assertEquals(2, f.subidas)
    }

    @Test fun siElArchivoNoSeSubioElReintentoLoSubeConElMismoId() = runBlocking {
        val f = Falso(); val flujo = FlujoEnvioCertificado(f)
        f.falloSubida = ErrorCertificado.SIN_CONEXION
        assertEquals(ErrorCertificado.SIN_CONEXION, (flujo.enviar("jpg", bytes) as ResultadoCertificado.Error).error)
        f.falloSubida = null; f.lecturas += ok
        flujo.enviar("jpg", bytes)
        assertEquals(1, f.subidas)
        assertEquals(listOf("id1"), f.llamadasA)
        assertEquals(1, f.ids)
    }

    @Test fun certExistenteSeMuestraComoEnviado() = runBlocking {
        val f = Falso(); val flujo = FlujoEnvioCertificado(f)
        f.lecturas += ResultadoCertificado.Error(ErrorCertificado.LIMITE)
        flujo.enviar("pdf", bytes)
        f.lecturas += ResultadoCertificado.Error(ErrorCertificado.CERT_EXISTENTE)
        f.enviado = RespuestaEnvio(PropuestaCertificado("A", "E", "1", "gas", null), false)
        val r = flujo.enviar("pdf", bytes)
        assertEquals(f.enviado, (r as ResultadoCertificado.Ok).valor)
        assertNull(flujo.pendiente)
    }

    @Test fun certExistenteSinDocumentoSigueSiendoError() = runBlocking {
        val f = Falso(); val flujo = FlujoEnvioCertificado(f)
        f.lecturas += ResultadoCertificado.Error(ErrorCertificado.CERT_EXISTENTE)
        assertTrue(flujo.enviar("pdf", bytes) is ResultadoCertificado.Error)
    }

    @Test fun errorDefinitivoPasaAUnCertIdNuevo() = runBlocking {
        val f = Falso(); val flujo = FlujoEnvioCertificado(f)
        f.lecturas += ResultadoCertificado.Error(ErrorCertificado.ILEGIBLE)
        flujo.enviar("jpg", bytes)
        assertNull(flujo.pendiente)
        f.lecturas += ok
        flujo.enviar("jpg", bytes)
        assertEquals(listOf("id1", "id2"), f.llamadasA)
        assertEquals(2, f.subidas)
    }

    @Test fun erroresDefinitivosYReintentables() {
        listOf(ErrorCertificado.ILEGIBLE, ErrorCertificado.ARCHIVO_NO_VALIDO, ErrorCertificado.NO_ES_PROFESIONAL)
            .forEach { assertTrue(it.esDefinitivo) }
        listOf(ErrorCertificado.CUPO_IA, ErrorCertificado.LIMITE, ErrorCertificado.SIN_CONEXION, ErrorCertificado.IA_NO_DISPONIBLE)
            .forEach { assertFalse(it.esDefinitivo) }
    }

    // ---- Archivo local del administrador ----

    @Test fun soloSeDescargaDeLaCarpetaDeCertificados() {
        assertTrue(ArchivoCertificado.rutaValida("certificados/uid1/abc123.pdf"))
        assertEquals("abc123.jpg", ArchivoCertificado.nombreLocal("certificados/uid1/abc123.jpg"))
        assertEquals("application/pdf", ArchivoCertificado.mimeDeNombre("abc123.pdf"))
        listOf("chats/u/a.pdf", "certificados/../x/a.pdf", "certificados/u/a.exe", "certificados/u/a/b.pdf", "certificados/u/../../a.pdf", "")
            .forEach { assertFalse(it, ArchivoCertificado.rutaValida(it)); assertNull(ArchivoCertificado.nombreLocal(it)) }
    }

    @Test fun avisaDeCaducidadPasadaSinImpedirAprobar() {
        assertTrue(DecisionCertificado.caducidadPasada("2027-10-05", oct2027 + 1))
        assertFalse(DecisionCertificado.caducidadPasada("2027-10-05", oct2027))
        assertFalse(DecisionCertificado.caducidadPasada("", oct2027))
        assertFalse(DecisionCertificado.caducidadPasada("basura", oct2027))
        assertTrue(DecisionCertificado.puedeAprobar("Colegio", "2000-01-01"))
    }

    // ---- Leer un Tecnico con certificaciones ----

    @Test fun leerUnTecnicoConCertificacionesComoListaDeMapas() {
        val crudo = mapOf(
            "id" to "u", "uid" to "u", "nombre" to "Ana",
            "certificaciones" to listOf(mapOf("certId" to "a", "tipo" to "gas", "entidad" to "E", "caducidad" to oct2027, "verificadoEn" to 1L))
        )
        val t = CustomClassMapper.convertToCustomClass(crudo, Tecnico::class.java, null)
        assertEquals("Ana", t.nombre)
        assertTrue(t.certificaciones.isEmpty())   // el modelo no lo lee: lo rellena el repositorio
        val completo = t.copy(certificaciones = Certificacion.listaDe(crudo["certificaciones"]))
        assertEquals(listOf("a"), completo.certificaciones.map { it.certId })
        assertEquals(oct2027, completo.certificaciones[0].caducidad)
    }

    // ---- Contrato con certificados_decidir ----

    @Test fun aprobarMandaCaducidadNullSiNoCaduca() {
        val d = DecisionCertificado.datosDecision("c1", true, "ignorado", "gas", " Colegio ", "  ")
        assertTrue(d.containsKey("caducidad"))
        assertNull(d["caducidad"])
        assertEquals("Colegio", d["entidad"])
        assertEquals("gas", d["tipo"])
        assertFalse(d.containsKey("motivo"))
        assertEquals("2027-10-05", DecisionCertificado.datosDecision("c1", true, null, "gas", "E", "2027-10-05")["caducidad"])
    }

    @Test fun rechazarSoloMandaMotivo() {
        val d = DecisionCertificado.datosDecision("c1", false, " Ilegible ", "gas", "E", "2027-10-05")
        assertEquals(mapOf("certId" to "c1", "decision" to "rechazar", "motivo" to "Ilegible"), d)
    }

    @Test fun cadaMotivoDeDecidirTieneTextoYSoloDosRefrescan() {
        listOf("decision_no_valida", "datos_no_validos", "caducado", "cert_no_encontrado", "cert_ya_decidido", "cert_propio", "perfil_no_encontrado")
            .forEach { assertTrue(it, !ErroresDecisionCertificado.texto(it).isNullOrBlank()) }
        assertNull(ErroresDecisionCertificado.texto("otro"))
        assertTrue(ErroresDecisionCertificado.refrescaLista("cert_ya_decidido"))
        assertTrue(ErroresDecisionCertificado.refrescaLista("cert_no_encontrado"))
        assertFalse(ErroresDecisionCertificado.refrescaLista("caducado"))
    }

    @Test fun leeUnCertificadoDecididoComoLoGuardaElServidor() {
        val c = Certificado.deMapa("c1", mapOf(
            "uid" to "u", "tecnicoId" to "u", "ruta" to "certificados/u/c1.pdf", "estado" to "aprobado",
            "propuesta" to mapOf("entidad" to "E", "tipo" to "gas", "caducidad" to "2027-10-05"),   // sin titular ni número
            "final" to mapOf("tipo" to "gas", "entidad" to "E2", "caducidad" to "2027-10-05"),
            "creado" to 1L, "decidido" to 2L, "caducaEn" to oct2027
        ))
        assertEquals(EstadoCertificado.APROBADO, c.estado)
        assertEquals("", c.propuesta?.titular)
        assertEquals("E2", c.final?.entidad)
        assertEquals(oct2027, c.caducaEn)
        assertEquals(2L, c.decidido)
    }
}
