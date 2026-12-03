"""Certificados contra el emulador de Firestore (bloque F): lo que el Firestore
simulado de test_certificados.py no puede garantizar, con el cliente de verdad.
Que `update` con rutas («propuesta.titular») y DELETE_FIELD borra solo esos
campos del mapa, la agregación count() de los pendientes, las consultas por
rango de caducaEn y pendienteHasta, y las transacciones.

Sin FIRESTORE_EMULATOR_HOST se salta (la suite normal no necesita emulador).
Para ejecutarlo, desde rules-tests/:
    firebase emulators:exec --only firestore --project demo-zerohaus \
        "<python> -m unittest discover -s ../functions-tests -p test_certificados_emulador.py -v"
"""
import os
import sys
import unittest
import urllib.request
from unittest import mock

os.environ.setdefault("SMTP_USUARIO", "tests@example.com")
os.environ.setdefault("SMTP_CLAVE", "tests")
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "functions"))

import main  # noqa: E402
import certificados  # noqa: E402

EMULADOR = os.environ.get("FIRESTORE_EMULATOR_HOST")
PROYECTO = "demo-zerohaus"


@unittest.skipUnless(EMULADOR, "sin emulador de Firestore (FIRESTORE_EMULATOR_HOST)")
class EmuladorFirestoreTest(unittest.TestCase):

    def setUp(self):
        from google.cloud import firestore as cliente_firestore
        # Con FIRESTORE_EMULATOR_HOST el cliente va al emulador como «owner» (sin reglas)
        self.db = cliente_firestore.Client(project=PROYECTO)
        peticion = urllib.request.Request(
            f"http://{EMULADOR}/emulator/v1/projects/{PROYECTO}/databases/(default)/documents", method="DELETE")
        urllib.request.urlopen(peticion).close()
        self.borrados, self.pushes = [], []
        for parche in (
            mock.patch.dict(certificados._AYUDAS, borrar_o_encolar_storage=lambda db, ruta: self.borrados.append(ruta),
                            enviar_push=lambda *a: self.pushes.append(a)),
            mock.patch("builtins.print"),
        ):
            parche.start()
            self.addCleanup(parche.stop)
        self.ahora = certificados._ahora_ms()
        self.poner("usuarios/pro", {"uid": "pro", "tipoUsuario": "Técnico"})
        self.poner("tecnicos/pro", {"uid": "pro", "nombre": "Juan García"})
        self.poner("certificados/c1", self.pendiente())

    def pendiente(self, **extra):
        return {"uid": "pro", "tecnicoId": "pro", "ruta": "certificados/pro/c1.pdf", "estado": "pendiente",
                "propuesta": {"titular": "GARCÍA, JUAN", "entidad": "Industria", "numero": "BT-1",
                              "tipo": "electricista", "caducidad": "2030-05-31"},
                "coincideNombre": True, "creado": self.ahora, "pendienteHasta": self.ahora + certificados.PENDIENTE_MS,
                **extra}

    def poner(self, ruta, datos):
        self.db.document(ruta).set(datos)

    def leer(self, ruta):
        return self.db.document(ruta).get().to_dict()

    def test_aprobar_borra_solo_titular_y_numero_del_mapa(self):
        certificados._decidir(self.db, "admin", {"certId": "c1", "decision": "aprobar"})
        cert = self.leer("certificados/c1")
        self.assertEqual(cert["propuesta"], {"entidad": "Industria", "tipo": "electricista", "caducidad": "2030-05-31"})
        self.assertNotIn("pendienteHasta", cert)
        self.assertEqual((cert["estado"], cert["decididoPor"]), ("aprobado", "admin"))
        self.assertEqual(cert["caducaEn"], certificados.caducidad_ms("2030-05-31"))
        entrada, = self.leer("tecnicos/pro")["certificaciones"]
        self.assertEqual((entrada["certId"], entrada["tipo"], entrada["entidad"]), ("c1", "electricista", "Industria"))
        self.assertNotIn("BT-1", str(self.leer("tecnicos/pro")))
        self.assertEqual(self.borrados, ["certificados/pro/c1.pdf"])

    def test_rechazar_borra_solo_titular_y_numero_del_mapa(self):
        certificados._decidir(self.db, "admin", {"certId": "c1", "decision": "rechazar", "motivo": "No se lee"})
        cert = self.leer("certificados/c1")
        self.assertEqual(cert["propuesta"], {"entidad": "Industria", "tipo": "electricista", "caducidad": "2030-05-31"})
        self.assertEqual((cert["estado"], cert["motivoRechazo"]), ("rechazado", "No se lee"))
        self.assertNotIn("certificaciones", self.leer("tecnicos/pro"))

    def test_dos_decisiones_seguidas_la_segunda_se_rechaza(self):
        certificados._decidir(self.db, "admin", {"certId": "c1", "decision": "rechazar"})
        with self.assertRaises(certificados.ErrorCertificado) as error:
            certificados._decidir(self.db, "admin2", {"certId": "c1", "decision": "aprobar"})
        self.assertEqual(error.exception.codigo, "cert_ya_decidido")

    def test_count_de_los_pendientes(self):
        self.poner("certificados/c2", self.pendiente())
        self.poner("certificados/c3", self.pendiente(estado="aprobado"))
        self.poner("certificados/c4", self.pendiente(uid="otro"))
        self.assertEqual(certificados._pendientes(self.db, "pro"), 2)

    def test_tareas_diarias_por_rango(self):
        self.poner("tecnicos/pro", {"uid": "pro", "certificaciones": [
            {"certId": "c0", "tipo": "rite", "entidad": "X", "caducidad": self.ahora - 1, "verificadoEn": 1}]})
        self.poner("certificados/c0", {"uid": "pro", "tecnicoId": "pro", "estado": "aprobado",
                                       "caducaEn": self.ahora - 1})
        self.assertEqual(certificados.retirar_caducadas(self.db), 1)
        self.assertEqual(self.leer("tecnicos/pro")["certificaciones"], [])
        self.assertNotIn("caducaEn", self.leer("certificados/c0"))
        self.poner("certificados/c1", self.pendiente(pendienteHasta=self.ahora - 1))
        self.assertEqual(certificados.rechazar_sin_revisar(self.db), 1)
        cert = self.leer("certificados/c1")
        self.assertEqual((cert["estado"], cert["motivoRechazo"]), ("rechazado", certificados.MOTIVO_SIN_REVISAR))
        self.assertNotIn("titular", cert["propuesta"])
        self.assertNotIn("pendienteHasta", cert)


if __name__ == "__main__":
    unittest.main()
