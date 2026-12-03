package com.example.zerohaus

import com.example.zerohaus.Modelos.ArchivoCertificado
import com.example.zerohaus.Modelos.Certificacion
import com.example.zerohaus.Modelos.Certificado
import com.example.zerohaus.Modelos.DecisionCertificado
import com.example.zerohaus.Modelos.ErrorCertificado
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
import com.google.firebase.firestore.util.CustomClassMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CertificadosTest {

    private val es = getCadenas("Español")
    private val dia = 24L * 60 * 60 * 1000
    // 2027-10-05T00:00Z
    private val oct2027 = 1_822_694_400_000L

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
            "cert_existente" to ErrorCertificado.CERT_EXISTENTE
        )
        esperado.forEach { (motivo, error) ->
            assertEquals(motivo, error, ErroresCertificado.clasificar(false, "FAILED_PRECONDITION", mapOf("motivo" to motivo)))
        }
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
        assertEquals(Vigencia.VIGENTE, PresentacionCertificado.vigencia(oct2027, oct2027 + dia - 1))
        assertEquals(Vigencia.CADUCADO, PresentacionCertificado.vigencia(oct2027, oct2027 + dia))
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
}
