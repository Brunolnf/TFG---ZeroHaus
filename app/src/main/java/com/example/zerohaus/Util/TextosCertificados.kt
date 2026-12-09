package com.example.zerohaus.Util

import com.example.zerohaus.Modelos.Certificacion
import com.example.zerohaus.Modelos.Certificado
import com.example.zerohaus.Modelos.ErrorCertificado
import com.example.zerohaus.Modelos.EstadoCertificado
import com.example.zerohaus.Modelos.PresentacionCertificado
import com.example.zerohaus.Modelos.TiposCertificado

/** Textos de las certificaciones en el idioma de la app. */

fun AppCadenas.tipoCertificado(tipo: String): String = when (TiposCertificado.normalizar(tipo)) {
    TiposCertificado.ELECTRICISTA -> certTipoElectricista
    TiposCertificado.RITE -> certTipoRite
    TiposCertificado.CERTIFICADOR_ENERGETICO -> certTipoCertificador
    TiposCertificado.GAS -> certTipoGas
    TiposCertificado.FOTOVOLTAICA -> certTipoFotovoltaica
    else -> certTipoOtro
}

fun AppCadenas.textoErrorCertificado(error: ErrorCertificado): String = when (error) {
    ErrorCertificado.NO_ES_PROFESIONAL -> certErrNoProfesional
    ErrorCertificado.ARCHIVO_NO_VALIDO -> certErrArchivo
    ErrorCertificado.DEMASIADO_GRANDE -> certErrGrande
    ErrorCertificado.ILEGIBLE -> certErrIlegible
    ErrorCertificado.CUPO_IA -> certErrCupo
    ErrorCertificado.LIMITE -> certErrLimite
    ErrorCertificado.IA_NO_DISPONIBLE -> certErrIa
    ErrorCertificado.CERT_EXISTENTE -> certErrExistente
    ErrorCertificado.SIN_CONEXION -> errorRed
    ErrorCertificado.SIN_PERMISO -> certErrPermiso
    ErrorCertificado.NO_DISPONIBLE -> certErrServicio
    ErrorCertificado.DESHABILITADOS -> certErrDeshabilitados
}

/** «En revisión», «Aprobado» o «Rechazado: motivo». */
fun AppCadenas.estadoCertificado(cert: Certificado): String = when (cert.estado) {
    EstadoCertificado.PENDIENTE -> certEnRevision
    EstadoCertificado.APROBADO -> certAprobado
    EstadoCertificado.RECHAZADO -> PresentacionCertificado.detalleRechazo(certRechazado, cert.motivoRechazo)
}

/** «Electricista · Colegio X» y, si caduca, «Caduca el 05/10/2027» (nunca titular ni número). */
fun AppCadenas.textoDistintivo(cert: Certificacion): Pair<String, String?> {
    val titulo = listOf(tipoCertificado(cert.tipo), cert.entidad).filter { it.isNotBlank() }.joinToString(" · ")
    val caduca = cert.caducidad?.let { "$certCaduca ${PresentacionCertificado.fecha(it)}" }
    return titulo to caduca
}
