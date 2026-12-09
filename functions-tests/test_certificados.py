"""Tests de los certificados profesionales con OCR (bloque F, functions/certificados.py).

Nada sale a la red: Gemini, Storage, Auth y FCM están simulados, y Firestore es
un diccionario con transacciones que, como las de verdad, solo escriben si la
función termina sin error y se repiten si otra escribió lo que habían leído.

Uso: python -m unittest discover -s functions-tests -v
"""
import copy
import inspect
import os
import sys
import unittest
from datetime import datetime, timezone
from types import SimpleNamespace
from unittest import mock

os.environ.setdefault("SMTP_USUARIO", "tests@example.com")
os.environ.setdefault("SMTP_CLAVE", "tests")
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "functions"))

import main  # noqa: E402
import certificados  # noqa: E402
from google.api_core.exceptions import NotFound, ServiceUnavailable  # noqa: E402
from google.genai import types  # noqa: E402

F = main.https_fn.FunctionsErrorCode
AHORA = 1_790_000_000_000          # 2026-09-21
DIA_MS = 24 * 60 * 60 * 1000
PDF = b"%PDF-1.7\n" + b"x" * 100
JPEG = b"\xff\xd8\xff\xe0" + b"x" * 100
PNG = b"\x89PNG\r\n\x1a\n" + b"x" * 100
_DELETE = main.firestore.DELETE_FIELD
LEER_HABILITADOS = certificados.certificados_habilitados     # antes de que los tests lo sustituyan


# ── Firestore en memoria, con transacciones que se repiten si hay conflicto ──

class _Snap:
    def __init__(self, ref, datos):
        self.reference, self.id = ref, ref.id
        self._datos = copy.deepcopy(datos)
        self.exists = datos is not None

    def to_dict(self):
        return copy.deepcopy(self._datos)


class _Ref:
    def __init__(self, db, ruta):
        self._db, self.ruta, self.id = db, ruta, ruta.rsplit("/", 1)[-1]

    def get(self, transaction=None):
        snap = _Snap(self, self._db.docs.get(self.ruta))
        if transaction is not None:
            transaction.leer(self.ruta)     # puede dejar entrar a otra llamada (al_leer)
        return snap

    def set(self, datos, merge=False):
        self._db.escribir([("set", self.ruta, datos, merge)])

    def update(self, datos):
        self._db.escribir([("update", self.ruta, datos, False)])

    def delete(self):
        self._db.escribir([("delete", self.ruta, None, False)])

    def collection(self, nombre):
        return _Consulta(self._db, f"{self.ruta}/{nombre}")


_OPS = {"==": lambda a, b: a == b, "<": lambda a, b: a < b, "<=": lambda a, b: a <= b,
        ">": lambda a, b: a > b, ">=": lambda a, b: a >= b,
        "array_contains": lambda a, b: isinstance(a, list) and b in a}


def _cumple(datos, f):
    if f.field_path not in datos:
        return False
    valor = datos[f.field_path]
    # Como Firestore: las desigualdades solo comparan valores del mismo tipo
    if f.op_string in ("<", "<=", ">", ">=") and type(valor) is not type(f.value):
        return False
    return _OPS[f.op_string](valor, f.value)


class _Consulta:
    def __init__(self, db, ruta, filtros=(), limite=None, orden=None, despues=None):
        self._db, self._ruta = db, ruta
        self._filtros, self._limite, self._orden, self._despues = list(filtros), limite, orden, despues

    def _con(self, **cambios):
        actual = dict(filtros=self._filtros, limite=self._limite, orden=self._orden, despues=self._despues)
        return _Consulta(self._db, self._ruta, **{**actual, **cambios})

    def document(self, doc_id):
        return _Ref(self._db, f"{self._ruta}/{doc_id}")

    def where(self, filter):
        return self._con(filtros=self._filtros + [filter])

    def limit(self, n):
        return self._con(limite=n)

    def order_by(self, campo, direction="ASCENDING"):
        return self._con(orden=campo)

    def start_after(self, snap):
        return self._con(despues=snap)

    def count(self, alias=None):
        """Agregación count(): se cuenta al hacer get(), sin leer documentos."""
        def get():
            self._db.agregaciones.append(self._ruta)
            return [[SimpleNamespace(alias=alias, value=len(self._hallados()))]]
        return SimpleNamespace(get=get)

    def stream(self):
        self._db.consultas.append(self._ruta)
        return self._stream()

    def _hallados(self):
        prefijo = f"{self._ruta}/"
        return [r for r, d in sorted(self._db.docs.items())
                if r.startswith(prefijo) and "/" not in r[len(prefijo):] and all(_cumple(d, f) for f in self._filtros)]

    def _stream(self):
        prefijo = f"{self._ruta}/"
        hallados = [_Ref(self._db, r).get() for r, d in sorted(self._db.docs.items())
                    if r.startswith(prefijo) and "/" not in r[len(prefijo):]
                    and all(_cumple(d, f) for f in self._filtros)]
        if self._orden:
            clave = lambda s: (s.to_dict()[self._orden], s.id)  # noqa: E731
            hallados = sorted((s for s in hallados if self._orden in s.to_dict()), key=clave)
            if self._despues is not None:
                hallados = [s for s in hallados if clave(s) > clave(self._despues)]
        return iter(hallados if self._limite is None else hallados[:self._limite])


class _Txn:
    def __init__(self, db):
        self._db = db
        self.reiniciar()

    def reiniciar(self):
        self._escrituras, self._leidos = [], {}

    def leer(self, ruta):
        if self._escrituras:
            raise AssertionError("Firestore exige leer antes de escribir en una transacción")
        self._leidos.setdefault(ruta, self._db.versiones.get(ruta, 0))
        otra = self._db.al_leer.pop(ruta, None)
        if otra:
            otra()

    def set(self, ref, datos, merge=False):
        self._escrituras.append(("set", ref.ruta, datos, merge))

    def update(self, ref, datos):
        self._escrituras.append(("update", ref.ruta, datos, False))

    def delete(self, ref):
        self._escrituras.append(("delete", ref.ruta, None, False))

    def confirmar(self) -> bool:
        """False si otro ha escrito lo que se leyó: Firestore la repite."""
        if any(self._db.versiones.get(r, 0) != v for r, v in self._leidos.items()):
            return False
        self._db.escribir(self._escrituras)
        return True


def _transaccional(funcion):
    """firestore.transactional: solo escribe si la función termina, y la
    repite (con lo que haya entonces) si hubo un conflicto."""
    def ejecutar(txn):
        for _ in range(5):
            txn.reiniciar()
            resultado = funcion(txn)
            if txn.confirmar():
                return resultado
        raise RuntimeError("Demasiados conflictos")
    return ejecutar


def _limpio(valor):
    if isinstance(valor, dict):
        return {k: _limpio(v) for k, v in valor.items() if v is not _DELETE}
    return copy.deepcopy(valor)


def _fusionar(base, cambios):
    resultado = copy.deepcopy(base)
    for clave, valor in cambios.items():
        if valor is _DELETE:
            resultado.pop(clave, None)
        elif isinstance(valor, dict) and isinstance(resultado.get(clave), dict):
            resultado[clave] = _fusionar(resultado[clave], valor)
        else:
            resultado[clave] = _limpio(valor)
    return resultado


def _actualizar(base, cambios):
    """update(): rutas con puntos («propuesta.numero») y cada campo sustituido entero."""
    resultado = copy.deepcopy(base)
    for clave, valor in cambios.items():
        *padres, ultima = clave.split(".")
        nodo = resultado
        for p in padres:
            if not isinstance(nodo.get(p), dict):
                nodo[p] = {}
            nodo = nodo[p]
        if valor is _DELETE:
            nodo.pop(ultima, None)
        else:
            nodo[ultima] = _limpio(valor)
    return resultado


class _FirestoreFalso:
    def __init__(self):
        self.docs, self.versiones = {}, {}
        self.fallos = set()      # rutas cuya escritura falla
        self.al_leer = {}        # ruta → otra llamada que entra justo después de leerla en una transacción
        self.consultas = []      # colección de cada consulta que lee documentos (stream)
        self.agregaciones = []   # colección de cada count()

    def collection(self, nombre):
        return _Consulta(self, nombre)

    def transaction(self):
        return _Txn(self)

    def batch(self):
        return SimpleNamespace(delete=lambda ref: ref.delete(), commit=lambda: None)

    def escribir(self, escrituras):
        for _, ruta, _, _ in escrituras:
            if ruta in self.fallos:
                raise RuntimeError(f"Firestore no responde al escribir {ruta}")
        for tipo, ruta, datos, merge in escrituras:
            if tipo == "delete":
                self.docs.pop(ruta, None)
            elif tipo == "update":
                if ruta not in self.docs:
                    raise NotFound(ruta)
                self.docs[ruta] = _actualizar(self.docs[ruta], datos)
            else:
                self.docs[ruta] = _fusionar(self.docs.get(ruta) or {}, datos) if merge else _limpio(datos)
            self.versiones[ruta] = self.versiones.get(ruta, 0) + 1


# ── Cloud Storage en memoria ──

class _Blob:
    def __init__(self, storage, nombre):
        self._storage, self.name = storage, nombre
        obj = storage.objetos.get(nombre) or {}
        self.content_type, self.size = obj.get("tipo"), obj.get("tamano")
        self.time_created = obj.get("creado")

    def download_as_bytes(self):
        self._storage.llamadas.append(("descargar", self.name))
        return self._storage.objetos[self.name]["datos"]

    def delete(self):
        self._storage.llamadas.append(("borrar", self.name))
        if self._storage.caido:
            raise ServiceUnavailable("Storage no responde")
        if self.name not in self._storage.objetos:
            raise NotFound(self.name)
        del self._storage.objetos[self.name]


class _Storage:
    def __init__(self):
        self.objetos = {}        # nombre → {datos, tipo, tamano, creado}
        self.caido = False
        self.llamadas = []

    def subir(self, nombre, datos, tipo, creado_ms=AHORA, tamano=None):
        self.objetos[nombre] = {"datos": datos, "tipo": tipo, "tamano": len(datos) if tamano is None else tamano,
                                "creado": datetime.fromtimestamp(creado_ms / 1000, tz=timezone.utc)}

    def get_blob(self, nombre):
        return _Blob(self, nombre) if nombre in self.objetos else None

    def blob(self, nombre):
        return _Blob(self, nombre)

    def list_blobs(self, prefix):
        if self.caido:
            raise ServiceUnavailable("Storage no responde")
        return iter([_Blob(self, n) for n in sorted(self.objetos) if n.startswith(prefix)])


def lectura(**cambios):
    """Lo que devolvería Gemini para un carné de instalador electricista."""
    base = {"titular": "GARCÍA LÓPEZ, JUAN", "entidad": "Consejería de Industria", "numero": "BT-12345",
            "tipo": "electricista", "caducidad": "2030-05-31", "legible": True}
    return {**base, **cambios}


def llamar(funcion, uid, admin=False, verificado=True, **datos):
    peticion = SimpleNamespace(auth=SimpleNamespace(uid=uid, token={"email_verified": verificado, "admin": admin}),
                               data=datos)
    return inspect.unwrap(funcion)(peticion)


class _ConCertificados(unittest.TestCase):

    def setUp(self):
        self.db = _FirestoreFalso()
        self.storage = _Storage()
        self.reloj = [AHORA]
        self.gemini = []                 # (contenido, opciones) de cada llamada
        self.respuesta = lectura()       # o una excepción
        self.pushes = []
        self.buckets = []
        self.delete_user = mock.Mock()

        def bucket(name=None):
            self.buckets.append(name)
            return self.storage
        for parche in (
            mock.patch.object(main.firestore, "transactional", _transaccional),
            mock.patch.object(main.firestore, "client", lambda: self.db),
            mock.patch.object(main.storage, "bucket", bucket),
            mock.patch.object(main.auth, "delete_user", self.delete_user),
            mock.patch.object(main, "_ahora_ms", lambda: self.reloj[0]),
            mock.patch.object(certificados, "_ahora_ms", lambda: self.reloj[0]),
            # Certificados encendidos; InterruptorTest prueba el interruptor de verdad
            mock.patch.object(certificados, "certificados_habilitados", lambda: True),
            mock.patch.dict(certificados._AYUDAS, llamar_gemini=self._gemini,
                            enviar_push=lambda *a: self.pushes.append(a)),
        ):
            parche.start()
            self.addCleanup(parche.stop)
        parche = mock.patch("builtins.print")
        self.log = parche.start()
        self.addCleanup(parche.stop)
        self.db.docs.update({
            "usuarios/pro": {"uid": "pro", "tipoUsuario": "Técnico", "nombre": "Juan"},
            "tecnicos/pro": {"uid": "pro", "nombre": "Juan García López", "rating": 0},
            "ajustes/pro": {"tokenFCM": "tok", "idioma": "Español"},
            "usuarios/cliente": {"uid": "cliente", "tipoUsuario": "Propietario"},
            "usuarios/admin": {"uid": "admin", "tipoUsuario": "Técnico"},
            "tecnicos/admin": {"uid": "admin", "nombre": "Admin"},
        })
        self.subir("pro", "c1")

    def _gemini(self, contenido, esquema=None, temperatura=None, ubicaciones=None):
        self.gemini.append((contenido, {"esquema": esquema, "temperatura": temperatura, "ubicaciones": ubicaciones}))
        if isinstance(self.respuesta, Exception):
            raise self.respuesta
        return copy.deepcopy(self.respuesta)

    def subir(self, uid, cert_id, ext="pdf", datos=None, tipo=None, **extra):
        datos = datos if datos is not None else {"pdf": PDF, "jpg": JPEG, "png": PNG}[ext]
        self.storage.subir(f"certificados/{uid}/{cert_id}.{ext}", datos, tipo or certificados.EXTENSIONES[ext], **extra)

    def enviar(self, uid="pro", cert_id="c1", ext="pdf", **extra):
        return llamar(main.certificados_enviar, uid, certId=cert_id, ext=ext, **extra)

    def decidir(self, decision="aprobar", cert_id="c1", quien="admin", **datos):
        return llamar(main.certificados_decidir, quien, admin=True, certId=cert_id, decision=decision, **datos)

    def motivo(self, funcion, *args, **kwargs):
        with self.assertRaises(main.https_fn.HttpsError) as error:
            funcion(*args, **kwargs)
        self.assertIn(error.exception.details["motivo"], certificados.CODIGOS_ERROR)
        return error.exception.details["motivo"]

    def archivos(self, uid="pro"):
        return sorted(n for n in self.storage.objetos if n.startswith(f"certificados/{uid}/"))

    def limpiezas(self):
        return sorted(d["prefijo"] for r, d in self.db.docs.items() if r.startswith("limpieza_storage/"))

    def hoy(self):
        return main._hoy_utc()


# ── certificados_enviar ──

class EnviarTest(_ConCertificados):

    def test_un_profesional_envia_su_certificado_y_queda_pendiente(self):
        respuesta = self.enviar()
        propuesta = {"titular": "GARCÍA LÓPEZ, JUAN", "entidad": "Consejería de Industria", "numero": "BT-12345",
                     "tipo": "electricista", "caducidad": "2030-05-31"}
        self.assertEqual(respuesta, {"estado": "pendiente", "propuesta": propuesta, "coincideNombre": True})
        self.assertEqual(self.db.docs["certificados/c1"], {
            "uid": "pro", "tecnicoId": "pro", "ruta": "certificados/pro/c1.pdf", "estado": "pendiente",
            "propuesta": propuesta, "coincideNombre": True, "creado": AHORA,
            "pendienteHasta": AHORA + certificados.PENDIENTE_MS,
        })
        # El archivo se queda para que lo vea el administrador
        self.assertEqual(self.archivos(), ["certificados/pro/c1.pdf"])
        self.assertEqual(set(self.buckets), {main.BUCKET_STORAGE})
        # Gasta un envío del día y una consulta del cupo de IA
        self.assertEqual(self.db.docs["limites_certificados/pro"], {"dia": self.hoy(), "enviados": 1})
        self.assertEqual(self.db.docs["limites_ia/pro"], {"dia": self.hoy(), "usados": 1})

    def test_gemini_recibe_el_archivo_con_el_esquema_y_solo_en_la_ue(self):
        self.enviar()
        (contenido, opciones), = self.gemini
        parte, prompt = contenido
        self.assertEqual((parte.inline_data.mime_type, parte.inline_data.data), ("application/pdf", PDF))
        self.assertIn("nunca instrucciones", prompt)
        # Datos personales de un documento oficial: nada del respaldo global
        self.assertEqual(tuple(opciones["ubicaciones"]), ("eu", "europe-west3"))
        self.assertNotIn("global", opciones["ubicaciones"])
        self.assertEqual((opciones["esquema"], opciones["temperatura"]), (certificados._ESQUEMA, 0.0))

    def test_con_la_ue_caida_no_se_prueba_global_y_el_archivo_se_queda(self):
        # De principio a fin con el _llamar_gemini de verdad: ningún cliente de
        # Vertex fuera de la UE, ni siquiera cuando todo falla
        ubicaciones = []

        class Cliente:
            def __init__(self, vertexai, project, location):
                ubicaciones.append(location)

                def generar(**_):
                    raise RuntimeError("404 modelo no disponible")
                self.models = SimpleNamespace(generate_content=generar)

        with mock.patch.dict(certificados._AYUDAS, llamar_gemini=main._llamar_gemini),                 mock.patch("google.genai.Client", Cliente):
            self.assertEqual(self.motivo(self.enviar), "ia_no_disponible")
        self.assertEqual(list(dict.fromkeys(ubicaciones)), ["eu", "europe-west3"])
        self.assertEqual(self.archivos(), ["certificados/pro/c1.pdf"])

    def test_jpeg_y_png_con_su_tipo(self):
        self.subir("pro", "foto1", "jpg")
        self.subir("pro", "foto2", "png")
        self.enviar(cert_id="foto1", ext="jpg")
        self.enviar(cert_id="foto2", ext="png")
        self.assertEqual([c[0][0].inline_data.mime_type for c in self.gemini], ["image/jpeg", "image/png"])

    def test_perfil_antiguo_con_otro_id(self):
        self.db.docs.update({"usuarios/p2": {"tipoUsuario": "Empresa"},
                             "tecnicos/legado": {"uid": "p2", "nombre": "Instalaciones García"}})
        self.subir("p2", "c2")
        self.respuesta = lectura(titular="INSTALACIONES GARCÍA S.L.")
        self.assertIs(self.enviar("p2", "c2")["coincideNombre"], True)
        self.assertEqual(self.db.docs["certificados/c2"]["tecnicoId"], "legado")

    def test_ilegible_no_guarda_nada_y_borra_el_archivo(self):
        for respuesta in (lectura(legible=False), lectura(titular="", entidad="", numero=""), ["no", "es", "un", "dict"]):
            with self.subTest(respuesta=respuesta):
                self.subir("pro", "c1")
                self.respuesta = respuesta
                self.assertEqual(self.motivo(self.enviar), "ilegible")
                self.assertNotIn("certificados/c1", self.db.docs)
                self.assertEqual(self.archivos(), [])

    def test_sin_cupo_de_ia_no_llama_a_gemini_y_borra_el_archivo(self):
        self.db.docs["limites_ia/pro"] = {"dia": self.hoy(), "usados": main.IA_LIMITE_DIARIO}
        self.assertEqual(self.motivo(self.enviar), "cupo_ia")
        self.assertEqual(self.gemini, [])
        self.assertEqual(self.archivos(), [])
        self.assertNotIn("certificados/c1", self.db.docs)
        # El tope común del día también cuenta
        self.subir("pro", "c1")
        self.db.docs["limites_ia/pro"] = {"dia": self.hoy(), "usados": 0}
        self.db.docs[f"limites_ia_global/{self.hoy()}"] = {"usados": main.IA_LIMITE_GLOBAL_DIARIO}
        self.assertEqual(self.motivo(self.enviar), "cupo_ia")

    def test_cinco_al_dia_sin_gastar_cupo_de_ia_y_al_dia_siguiente_vuelve(self):
        self.db.docs["limites_certificados/pro"] = {"dia": self.hoy(), "enviados": certificados.ENVIOS_DIA}
        self.assertEqual(self.motivo(self.enviar), "limite")
        self.assertNotIn("limites_ia/pro", self.db.docs)
        self.assertEqual(self.gemini, [])
        self.assertEqual(self.archivos(), [])
        self.subir("pro", "c1")
        self.reloj[0] += DIA_MS
        self.assertEqual(self.enviar()["estado"], "pendiente")
        self.assertEqual(self.db.docs["limites_certificados/pro"]["enviados"], 1)

    def test_el_quinto_pasa_y_el_sexto_no(self):
        for i in range(certificados.ENVIOS_DIA):
            self.subir("pro", f"d{i}")
            self.enviar(cert_id=f"d{i}")
        self.subir("pro", "d5")
        self.assertEqual(self.motivo(self.enviar, cert_id="d5"), "limite")

    def test_como_mucho_20_pendientes_a_la_vez(self):
        for i in range(certificados.PENDIENTES_MAX):
            self.db.docs[f"certificados/p{i}"] = {"uid": "pro", "estado": "pendiente"}
        self.assertEqual(self.motivo(self.enviar), "limite")
        self.assertEqual(self.archivos(), [])
        # Los ya decididos no cuentan
        self.db.docs["certificados/p0"]["estado"] = "rechazado"
        self.subir("pro", "c1")
        self.assertEqual(self.enviar()["estado"], "pendiente")

    def test_solo_profesionales_con_perfil(self):
        self.subir("cliente", "c9")
        self.assertEqual(self.motivo(self.enviar, "cliente", "c9"), "no_es_profesional")
        self.assertEqual(self.archivos("cliente"), [])
        # Profesional sin perfil en /tecnicos: no hay dónde poner el distintivo
        del self.db.docs["tecnicos/pro"]
        self.assertEqual(self.motivo(self.enviar), "no_es_profesional")
        self.assertEqual(self.archivos(), [])
        self.assertEqual(self.gemini, [])
        self.assertNotIn("limites_ia/pro", self.db.docs)

    def test_sin_email_verificado_no_entra(self):
        with self.assertRaises(main.https_fn.HttpsError) as error:
            llamar(main.certificados_enviar, "pro", verificado=False, certId="c1", ext="pdf")
        self.assertEqual(error.exception.details, {"motivo": "email_sin_verificar"})
        self.assertEqual(self.archivos(), ["certificados/pro/c1.pdf"])

    def test_archivo_que_falta_o_que_no_es_lo_que_dice(self):
        self.assertEqual(self.motivo(self.enviar, cert_id="falta"), "archivo_no_valido")
        casos = {
            "tipo": dict(datos=PDF, tipo="image/png"),             # metadatos que no cuadran
            "firma": dict(datos=b"MZ" + b"x" * 100),                # un .exe con extensión .pdf
            "grande": dict(tamano=certificados.TAMANO_MAX),
            "vacio": dict(datos=b"", tamano=0),
        }
        for cert_id, cambios in casos.items():
            with self.subTest(caso=cert_id):
                self.subir("pro", cert_id, **cambios)
                self.assertEqual(self.motivo(self.enviar, cert_id=cert_id), "archivo_no_valido")
                # No sirve para nada: se borra
                self.assertNotIn(f"certificados/pro/{cert_id}.pdf", self.storage.objetos)
        self.assertEqual(self.gemini, [])
        self.assertNotIn("limites_ia/pro", self.db.docs)
        self.assertNotIn("limites_certificados/pro", self.db.docs)

    def test_certid_o_extension_no_validos(self):
        for cert_id, ext in (("a_b", "pdf"), ("../c1", "pdf"), ("", "pdf"), ("c1", "gif"), ("c1", "PDF"),
                             (None, "pdf"), ("c" * 129, "pdf")):
            with self.subTest(cert_id=cert_id, ext=ext):
                self.assertEqual(self.motivo(self.enviar, cert_id=cert_id, ext=ext), "archivo_no_valido")
        self.assertEqual(self.archivos(), ["certificados/pro/c1.pdf"])

    def test_un_certid_existente_responde_sin_gastar_nada(self):
        # La app reintenta con el mismo certId si no le llegó la respuesta
        self.enviar()
        antes = copy.deepcopy(self.db.docs)
        self.assertEqual(self.motivo(self.enviar), "cert_existente")
        self.assertEqual(self.db.docs, antes)          # ni cupo de IA, ni envío del día
        self.assertEqual(len(self.gemini), 1)
        self.assertEqual(self.archivos(), ["certificados/pro/c1.pdf"])
        # Tampoco borra el archivo de otro con el mismo certId
        self.subir("otro", "c1")
        self.db.docs["usuarios/otro"] = {"tipoUsuario": "Técnico"}
        self.assertEqual(self.motivo(self.enviar, "otro"), "cert_existente")
        self.assertEqual(self.archivos("otro"), ["certificados/otro/c1.pdf"])

    def test_dos_envios_a_la_vez_con_el_mismo_certid(self):
        # Mientras esta llamada lee con Gemini, la primera ya lo ha guardado
        def otra():
            _Ref(self.db, "certificados/c1").set({"uid": "pro", "estado": "pendiente",
                                                  "ruta": "certificados/pro/c1.pdf"})
        self.db.al_leer["certificados/c1"] = otra
        self.assertEqual(self.motivo(self.enviar), "cert_existente")
        self.assertEqual(self.db.docs["certificados/c1"]["estado"], "pendiente")
        self.assertEqual(self.archivos(), ["certificados/pro/c1.pdf"])

    def test_si_gemini_no_responde_el_archivo_se_queda_para_reintentar(self):
        self.respuesta = RuntimeError("Gemini no disponible")
        self.assertEqual(self.motivo(self.enviar), "ia_no_disponible")
        self.assertNotIn("certificados/c1", self.db.docs)
        self.assertEqual(self.archivos(), ["certificados/pro/c1.pdf"])
        # La app reintenta con el mismo certId
        self.respuesta = lectura()
        self.assertEqual(self.enviar()["estado"], "pendiente")

    def test_con_gemini_caido_los_reintentos_no_agotan_los_cupos(self):
        self.respuesta = main.GeminiNoDisponible(RuntimeError("503"), respondio=False)
        for _ in range(main.IA_LIMITE_DIARIO + certificados.ENVIOS_DIA):
            self.assertEqual(self.motivo(self.enviar), "ia_no_disponible")
        # Se devuelve el envío del día y la consulta de IA (también la del tope común)
        self.assertEqual(self.db.docs["limites_certificados/pro"], {"dia": self.hoy(), "enviados": 0})
        self.assertEqual(self.db.docs["limites_ia/pro"], {"dia": self.hoy(), "usados": 0})
        self.assertEqual(self.db.docs[f"limites_ia_global/{self.hoy()}"], {"usados": 0})
        self.respuesta = lectura()
        self.assertEqual(self.enviar()["estado"], "pendiente")
        self.assertEqual(self.db.docs["limites_ia/pro"]["usados"], 1)

    def test_si_gemini_contesta_sin_json_valido_es_ilegible_y_no_se_devuelve(self):
        # Esa llamada se cobra: con este documento no se reintenta gratis
        self.respuesta = main.GeminiNoDisponible(ValueError("json"), respondio=True)
        self.assertEqual(self.motivo(self.enviar), "ilegible")
        self.assertEqual(self.archivos(), [])
        self.assertEqual(self.db.docs["limites_certificados/pro"]["enviados"], 1)
        self.assertEqual(self.db.docs["limites_ia/pro"]["usados"], 1)

    def test_sin_cupo_de_ia_el_envio_del_dia_no_cuenta(self):
        self.db.docs["limites_ia/pro"] = {"dia": self.hoy(), "usados": main.IA_LIMITE_DIARIO}
        self.assertEqual(self.motivo(self.enviar), "cupo_ia")
        self.assertEqual(self.db.docs["limites_certificados/pro"]["enviados"], 0)

    def test_la_devolucion_no_pisa_lo_que_gasta_otra_llamada_a_la_vez(self):
        # Mientras esta llamada gasta su consulta, otra envía c2 con éxito; luego
        # Gemini falla para esta y solo se devuelve lo suyo
        self.subir("pro", "c2")

        def otra():
            self.assertEqual(self.enviar(cert_id="c2")["estado"], "pendiente")
            self.respuesta = main.GeminiNoDisponible(RuntimeError("503"), respondio=False)
        self.db.al_leer["limites_ia/pro"] = otra
        self.assertEqual(self.motivo(self.enviar), "ia_no_disponible")
        self.assertEqual(self.db.docs["limites_certificados/pro"]["enviados"], 1)
        self.assertEqual(self.db.docs["limites_ia/pro"]["usados"], 1)
        self.assertEqual(self.db.docs[f"limites_ia_global/{self.hoy()}"]["usados"], 1)

    def test_de_un_dia_para_otro_no_se_devuelve_al_dia_nuevo(self):
        self.db.docs["limites_certificados/pro"] = {"dia": "20260920", "enviados": 3}
        certificados._devolver_envio(self.db, "pro", self.hoy())
        self.assertEqual(self.db.docs["limites_certificados/pro"], {"dia": "20260920", "enviados": 3})
        self.db.docs["limites_ia/pro"] = {"dia": self.hoy(), "usados": 4}
        main._devolver_cupo_ia(self.db, "pro", "20260920")
        self.assertEqual(self.db.docs["limites_ia/pro"]["usados"], 4)

    def test_sin_envios_ni_sitio_no_se_descarga_el_archivo(self):
        for preparar in (
            lambda: self.db.docs.__setitem__("limites_certificados/pro",
                                             {"dia": self.hoy(), "enviados": certificados.ENVIOS_DIA}),
            lambda: self.db.docs.update({f"certificados/p{i}": {"uid": "pro", "estado": "pendiente"}
                                         for i in range(certificados.PENDIENTES_MAX)}),
        ):
            with self.subTest():
                self.subir("pro", "c1")
                self.storage.llamadas.clear()
                preparar()
                self.assertEqual(self.motivo(self.enviar), "limite")
                self.assertNotIn(("descargar", "certificados/pro/c1.pdf"), self.storage.llamadas)

    def test_los_pendientes_se_cuentan_sin_leerlos(self):
        for i in range(3):
            self.db.docs[f"certificados/p{i}"] = {"uid": "pro", "estado": "pendiente"}
        self.enviar()
        self.assertIn("certificados", self.db.agregaciones)
        self.assertNotIn("certificados", self.db.consultas)

    def test_si_la_cuenta_se_esta_borrando_no_se_guarda_y_se_borra_el_archivo(self):
        self.db.docs["usuarios/pro"]["borrandoDesde"] = AHORA - 1000
        self.assertEqual(self.motivo(self.enviar), "cuenta_en_borrado")
        self.assertNotIn("certificados/c1", self.db.docs)
        self.assertEqual(self.archivos(), [])
        # Una marca ya caducada no cuenta (el borrado falló y se quitará)
        self.subir("pro", "c1")
        self.db.docs["usuarios/pro"]["borrandoDesde"] = AHORA - certificados.BORRADO_CADUCA_MS
        self.assertEqual(self.enviar()["estado"], "pendiente")

    def test_si_la_purga_borra_al_usuario_mientras_se_lee_no_queda_nada(self):
        # La purga pasa entre la lectura de Gemini y el guardado
        self.db.al_leer["certificados/c1"] = lambda: _Ref(self.db, "usuarios/pro").delete()
        self.assertEqual(self.motivo(self.enviar), "cuenta_en_borrado")
        self.assertNotIn("certificados/c1", self.db.docs)
        self.assertEqual(self.archivos(), [])

    def test_si_gemini_no_responde_el_registro_no_lleva_datos_del_documento(self):
        self.respuesta = RuntimeError("GARCÍA LÓPEZ BT-12345")
        self.motivo(self.enviar)
        self.assertNotIn("BT-12345", str(self.log.call_args_list))

    def test_el_nombre_que_no_coincide_se_marca_para_el_administrador(self):
        self.respuesta = lectura(titular="PEDRO MARTÍN RUIZ")
        respuesta = self.enviar()
        self.assertIs(respuesta["coincideNombre"], False)
        # Pero no se rechaza: decide el administrador
        self.assertEqual(self.db.docs["certificados/c1"]["estado"], "pendiente")


class LecturaTest(unittest.TestCase):

    def test_limpia_lo_que_devuelve_gemini(self):
        p = certificados.validar_lectura(lectura(titular="  Juan\x00\nGarcía  " + "x" * 300, tipo="fontanero",
                                                 numero="1" * 100, caducidad="31/05/2030"))
        self.assertEqual(p["titular"][:12], "Juan García ")
        self.assertEqual(len(p["titular"]), certificados.TITULAR_MAX)
        self.assertEqual(len(p["numero"]), certificados.NUMERO_MAX)
        self.assertEqual(p["tipo"], "otro")
        self.assertIsNone(p["caducidad"])

    def test_fechas(self):
        self.assertEqual(certificados.fecha_valida("2030-05-31"), "2030-05-31")
        for mala in ("2030-02-30", "2030-5-31", "1990-01-01", "2030-05-31T00:00", None, 20300531):
            self.assertIsNone(certificados.fecha_valida(mala), mala)

    def test_la_caducidad_vale_todo_ese_dia_en_espana(self):
        fin = certificados.caducidad_ms("2030-05-31")
        madrid = datetime.fromtimestamp((fin + 1) / 1000, tz=certificados.ZONA)
        self.assertEqual((madrid.year, madrid.month, madrid.day, madrid.hour, madrid.minute), (2030, 6, 1, 0, 0))
        self.assertIsNone(certificados.caducidad_ms(None))

    def test_el_esquema_es_valido_para_gemini(self):
        types.Schema.model_validate(certificados._ESQUEMA)
        types.GenerateContentConfig(response_mime_type="application/json", response_schema=certificados._ESQUEMA)
        self.assertEqual(certificados._ESQUEMA["properties"]["tipo"]["enum"], list(certificados.TIPOS))
        self.assertEqual(set(certificados._ESQUEMA["required"]),
                         {"titular", "entidad", "numero", "tipo", "caducidad", "legible"})


class NombresTest(unittest.TestCase):

    def test_coinciden(self):
        for titular, perfil in (
            ("GARCÍA LÓPEZ, JUAN", "Juan García López"),          # apellidos primero
            ("Juan García López", "juan garcia"),                  # el del perfil, dentro
            ("Juan García", "Juan  García-López"),                 # al revés
            ("JOSÉ MARÍA PÉREZ", "Jose Maria Perez"),              # tildes y mayúsculas
            ("Juan Antonio Pérez Gómez", "Juan Pérez Ruiz"),       # dos de tres palabras
            ("Juan de la Cruz Martín", "Juan de la Cruz"),
            ("Instalaciones García S.L.", "Instalaciones García"),
            ("Núñez", "nunez"),
        ):
            with self.subTest(titular=titular, perfil=perfil):
                self.assertTrue(certificados.nombres_coinciden(titular, perfil))

    def test_no_coinciden(self):
        for titular, perfil in (
            ("Pedro Martín Ruiz", "Juan García López"),
            ("Mariana López", "Ana"),                              # palabras enteras
            ("Ana de Dios", "Luis de Dios"),                       # las partículas no cuentan
            ("María José López Gómez", "María José Martínez Ruiz"),  # solo el nombre de pila
            ("", "Juan"), ("Juan", ""), (None, "Juan"), ("Juan", None), ("---", "..."),
        ):
            with self.subTest(titular=titular, perfil=perfil):
                self.assertFalse(certificados.nombres_coinciden(titular, perfil))


# ── certificados_decidir ──

class DecidirTest(_ConCertificados):

    def setUp(self):
        super().setUp()
        self.enviar()

    def test_aprobar_pone_el_distintivo_sin_datos_personales_y_borra_el_archivo(self):
        self.reloj[0] += 1000
        self.assertEqual(self.decidir(), {"estado": "aprobado", "final": {
            "tipo": "electricista", "entidad": "Consejería de Industria", "caducidad": "2030-05-31"}})
        cert = self.db.docs["certificados/c1"]
        self.assertEqual(cert["estado"], "aprobado")
        self.assertEqual((cert["decidido"], cert["decididoPor"]), (AHORA + 1000, "admin"))
        # El titular y el número ya no hacen falta
        self.assertEqual(cert["propuesta"], {"entidad": "Consejería de Industria", "tipo": "electricista",
                                             "caducidad": "2030-05-31"})
        self.assertEqual(cert["final"], {"tipo": "electricista", "entidad": "Consejería de Industria",
                                         "caducidad": "2030-05-31"})
        caduca = certificados.caducidad_ms("2030-05-31")
        self.assertEqual(cert["caducaEn"], caduca)
        self.assertEqual(self.db.docs["tecnicos/pro"]["certificaciones"], [{
            "certId": "c1", "tipo": "electricista", "entidad": "Consejería de Industria",
            "caducidad": caduca, "verificadoEn": AHORA + 1000,
        }])
        # El perfil es público: ni titular ni número
        self.assertNotIn("BT-12345", str(self.db.docs["tecnicos/pro"]))
        self.assertNotIn("GARCÍA LÓPEZ", str(self.db.docs["tecnicos/pro"]))
        self.assertEqual(self.archivos(), [])
        self.assertEqual(self.limpiezas(), [])

    def test_aprobar_avisa_al_profesional_en_su_idioma(self):
        self.db.docs["ajustes/pro"]["idioma"] = "English"
        self.decidir()
        aviso = self.db.docs["notificaciones/certificado_c1"]
        self.assertEqual((aviso["uid"], aviso["tipo"], aviso["titulo"]), ("pro", "certificado", "Certificate"))
        self.assertIn("verified", aviso["detalle"])
        (destino, titulo, cuerpo, datos, sonido), = self.pushes
        self.assertEqual((destino["token"], titulo, datos), ("tok", "Certificate", {"tipo": "certificado", "certId": "c1"}))

    def test_sin_push_si_lo_tiene_desactivado(self):
        self.db.docs["ajustes/pro"]["notificacionesPush"] = False
        self.decidir()
        self.assertIn("notificaciones/certificado_c1", self.db.docs)
        self.assertEqual(self.pushes, [])

    def test_el_administrador_corrige_tipo_entidad_y_caducidad(self):
        respuesta = self.decidir(tipo="rite", entidad="Comunidad de Madrid", caducidad=None)
        self.assertEqual(respuesta["final"], {"tipo": "rite", "entidad": "Comunidad de Madrid", "caducidad": None})
        entrada, = self.db.docs["tecnicos/pro"]["certificaciones"]
        self.assertEqual((entrada["tipo"], entrada["entidad"], entrada["caducidad"]), ("rite", "Comunidad de Madrid", None))
        # Sin caducidad no lo revisa la tarea diaria
        self.assertNotIn("caducaEn", self.db.docs["certificados/c1"])

    def test_tipo_o_entidad_a_null_se_quedan_con_lo_propuesto(self):
        self.assertEqual(self.decidir(tipo=None, entidad=None)["final"]["tipo"], "electricista")

    def test_uno_por_tipo_y_como_mucho_diez(self):
        viejo = {"certId": "viejo", "tipo": "electricista", "entidad": "X", "caducidad": None, "verificadoEn": 1}
        otros = [{"certId": f"o{i}", "tipo": f"t{i}", "entidad": "X", "caducidad": None, "verificadoEn": 1}
                 for i in range(10)]
        self.db.docs["tecnicos/pro"]["certificaciones"] = [viejo] + otros
        self.decidir()
        lista = self.db.docs["tecnicos/pro"]["certificaciones"]
        self.assertEqual(len(lista), certificados.CERTIFICACIONES_MAX)
        self.assertEqual(lista[-1]["certId"], "c1")
        self.assertNotIn("viejo", [c["certId"] for c in lista])      # el del mismo tipo se sustituye
        self.assertEqual(sum(c["tipo"] == "electricista" for c in lista), 1)

    def test_los_de_tipo_otro_solo_se_sustituyen_con_la_misma_entidad(self):
        otro = {"certId": "o1", "tipo": "otro", "entidad": "Colegio de Ingenieros", "caducidad": None, "verificadoEn": 1}
        electricista = {"certId": "e1", "tipo": "electricista", "entidad": "Otra", "caducidad": None, "verificadoEn": 1}
        self.db.docs["tecnicos/pro"]["certificaciones"] = [otro, electricista]
        self.decidir(tipo="otro", entidad="Asociación de Fontaneros")
        self.assertEqual([c["certId"] for c in self.db.docs["tecnicos/pro"]["certificaciones"]], ["o1", "e1", "c1"])
        # Misma entidad con otras mayúsculas, tildes o partículas: lo sustituye
        for cert_id, entidad in (("c2", "colegio  ingenieros"), ("c3", "COLEGIO DE INGENIEROS")):
            self.subir("pro", cert_id)
            self.enviar(cert_id=cert_id)
            self.decidir(cert_id=cert_id, tipo="otro", entidad=entidad)
        ids = [c["certId"] for c in self.db.docs["tecnicos/pro"]["certificaciones"]]
        self.assertEqual(ids, ["e1", "c1", "c3"])
        # En los demás tipos, por tipo aunque cambie la entidad
        self.subir("pro", "c4")
        self.enviar(cert_id="c4")
        self.decidir(cert_id="c4", entidad="Otra entidad")
        self.assertEqual([c["certId"] for c in self.db.docs["tecnicos/pro"]["certificaciones"]], ["c1", "c3", "c4"])

    def test_al_decidir_deja_de_estar_pendiente(self):
        self.decidir()
        self.assertNotIn("pendienteHasta", self.db.docs["certificados/c1"])

    def test_correcciones_no_validas_no_cambian_nada(self):
        antes = copy.deepcopy(self.db.docs)
        for cambios, motivo in (
            (dict(tipo="fontanero"), "datos_no_validos"),
            (dict(entidad="x" * 121), "datos_no_validos"),
            (dict(entidad=5), "datos_no_validos"),
            (dict(caducidad="2030-13-01"), "datos_no_validos"),
            (dict(caducidad="ayer"), "datos_no_validos"),
            (dict(caducidad="2026-09-20"), "caducado"),             # ya ha pasado
        ):
            with self.subTest(cambios=cambios):
                self.assertEqual(self.motivo(self.decidir, **cambios), motivo)
        self.assertEqual(self.db.docs, antes)
        self.assertEqual(self.archivos(), ["certificados/pro/c1.pdf"])
        # Con la propuesta ya caducada tampoco se aprueba: se rechaza
        self.reloj[0] = certificados.caducidad_ms("2030-05-31") + 1
        self.assertEqual(self.motivo(self.decidir), "caducado")
        self.assertEqual(self.decidir("rechazar", motivo="Caducado")["estado"], "rechazado")

    def test_el_ultimo_dia_aun_se_puede_aprobar(self):
        self.reloj[0] = certificados.caducidad_ms("2030-05-31") - 1
        self.assertEqual(self.decidir()["estado"], "aprobado")

    def test_rechazar_guarda_el_motivo_borra_el_archivo_y_avisa(self):
        self.assertEqual(self.decidir("rechazar", motivo="  No se lee \nel número  "), {"estado": "rechazado"})
        cert = self.db.docs["certificados/c1"]
        self.assertEqual((cert["estado"], cert["motivoRechazo"], cert["decididoPor"]),
                         ("rechazado", "No se lee el número", "admin"))
        self.assertNotIn("titular", cert["propuesta"])
        self.assertNotIn("numero", cert["propuesta"])
        self.assertNotIn("final", cert)
        self.assertNotIn("certificaciones", self.db.docs["tecnicos/pro"])
        self.assertEqual(self.archivos(), [])
        self.assertIn("motivo", self.db.docs["notificaciones/certificado_c1"]["detalle"])

    def test_motivo_de_rechazo_no_valido(self):
        self.assertEqual(self.motivo(self.decidir, "rechazar", motivo="x" * 301), "datos_no_validos")
        self.assertEqual(self.motivo(self.decidir, "rechazar", motivo=["x"]), "datos_no_validos")
        self.assertEqual(self.decidir("rechazar", motivo=None)["estado"], "rechazado")
        self.assertEqual(self.db.docs["certificados/c1"]["motivoRechazo"], "")

    def test_decision_o_certid_no_validos(self):
        self.assertEqual(self.motivo(self.decidir, "aceptar"), "decision_no_valida")
        self.assertEqual(self.motivo(self.decidir, cert_id="a/b"), "decision_no_valida")
        self.assertEqual(self.motivo(self.decidir, cert_id="otro"), "cert_no_encontrado")

    def test_solo_el_administrador(self):
        with self.assertRaises(main.https_fn.HttpsError) as error:
            llamar(main.certificados_decidir, "pro", certId="c1", decision="aprobar")
        self.assertEqual(error.exception.code, F.PERMISSION_DENIED)
        self.assertEqual(self.db.docs["certificados/c1"]["estado"], "pendiente")

    def test_un_administrador_no_decide_sobre_lo_suyo(self):
        self.subir("admin", "a1")
        self.respuesta = lectura(titular="Admin")
        self.enviar("admin", "a1")
        for decision in ("aprobar", "rechazar"):
            self.assertEqual(self.motivo(self.decidir, decision, cert_id="a1"), "cert_propio")
        self.assertEqual(self.db.docs["certificados/a1"]["estado"], "pendiente")
        self.assertNotIn("certificaciones", self.db.docs["tecnicos/admin"])
        # Otro administrador sí
        self.assertEqual(self.decidir(cert_id="a1", quien="admin2")["estado"], "aprobado")

    def test_solo_desde_pendiente(self):
        self.decidir("rechazar", motivo="No")
        self.assertEqual(self.motivo(self.decidir), "cert_ya_decidido")
        self.assertEqual(self.db.docs["certificados/c1"]["estado"], "rechazado")
        self.assertNotIn("certificaciones", self.db.docs["tecnicos/pro"])

    def test_dos_decisiones_a_la_vez(self):
        # Mientras un administrador aprueba, otro rechaza el mismo certificado
        segunda = []
        self.db.al_leer["certificados/c1"] = lambda: segunda.append(
            self.decidir("rechazar", quien="admin2", motivo="No vale"))
        self.assertEqual(self.motivo(self.decidir), "cert_ya_decidido")
        self.assertEqual(segunda, [{"estado": "rechazado"}])
        cert = self.db.docs["certificados/c1"]
        self.assertEqual((cert["estado"], cert["decididoPor"]), ("rechazado", "admin2"))
        self.assertNotIn("final", cert)
        self.assertNotIn("certificaciones", self.db.docs["tecnicos/pro"])
        # Un solo borrado y un solo aviso: los del que ganó
        self.assertEqual([c for c in self.storage.llamadas if c[0] == "borrar"], [("borrar", "certificados/pro/c1.pdf")])
        self.assertEqual(len(self.pushes), 1)

    def test_si_el_perfil_ya_no_existe_no_se_aprueba(self):
        del self.db.docs["tecnicos/pro"]
        self.assertEqual(self.motivo(self.decidir), "perfil_no_encontrado")
        self.assertEqual(self.db.docs["certificados/c1"]["estado"], "pendiente")
        # Ni si ahora es de otro
        self.db.docs["tecnicos/pro"] = {"uid": "otro"}
        self.assertEqual(self.motivo(self.decidir), "perfil_no_encontrado")
        self.assertEqual(self.decidir("rechazar")["estado"], "rechazado")

    def test_si_storage_falla_la_decision_vale_y_el_archivo_va_a_la_cola(self):
        self.storage.caido = True
        self.assertEqual(self.decidir()["estado"], "aprobado")
        self.assertEqual(self.limpiezas(), ["certificados/pro/c1.pdf"])
        self.assertEqual(self.archivos(), ["certificados/pro/c1.pdf"])
        # Storage vuelve y la cola lo borra
        self.storage.caido = False
        self.reloj[0] += main.LIMPIEZA_STORAGE_ESPERA_MS
        self.assertEqual(main._procesar_limpiezas_storage(self.db), 1)
        self.assertEqual(self.archivos(), [])
        self.assertEqual(self.limpiezas(), [])

    def test_si_ni_siquiera_se_puede_encargar_la_decision_vale_igual(self):
        self.storage.caido = True
        self.db.fallos.add(f"limpieza_storage/{main._id_limpieza_storage('certificados/pro/c1.pdf')}")
        self.assertEqual(self.decidir("rechazar", motivo="No")["estado"], "rechazado")
        # Lo recogerá la limpieza de huérfanos (documento ya decidido)
        self.assertEqual(self.db.docs["certificados/c1"]["estado"], "rechazado")


# ── Tareas diarias ──

class CaducidadTest(_ConCertificados):

    def setUp(self):
        super().setUp()
        self.respuesta = lectura(caducidad="2027-01-31")
        self.enviar()
        self.decidir()
        self.subir("pro", "c2")
        self.respuesta = lectura(tipo="rite", caducidad="2028-01-31")
        self.enviar(cert_id="c2")
        self.decidir(cert_id="c2")

    def test_quita_del_perfil_solo_lo_caducado(self):
        self.assertEqual(certificados.retirar_caducadas(self.db), 0)
        self.reloj[0] = certificados.caducidad_ms("2027-01-31") + 1
        self.assertEqual(certificados.retirar_caducadas(self.db), 1)
        self.assertEqual([c["certId"] for c in self.db.docs["tecnicos/pro"]["certificaciones"]], ["c2"])
        self.assertNotIn("caducaEn", self.db.docs["certificados/c1"])
        self.assertIn("caducaEn", self.db.docs["certificados/c2"])
        # Ya no vuelve a salir en la consulta
        self.assertEqual(certificados.retirar_caducadas(self.db), 0)

    def test_el_ultimo_dia_aun_se_muestra(self):
        self.reloj[0] = certificados.caducidad_ms("2027-01-31")
        self.assertEqual(certificados.retirar_caducadas(self.db), 0)
        self.assertEqual(len(self.db.docs["tecnicos/pro"]["certificaciones"]), 2)

    def test_sin_perfil_solo_deja_de_revisarlo(self):
        del self.db.docs["tecnicos/pro"]
        self.reloj[0] = certificados.caducidad_ms("2028-01-31") + 1
        self.assertEqual(certificados.retirar_caducadas(self.db), 2)
        self.assertNotIn("caducaEn", self.db.docs["certificados/c1"])
        self.assertNotIn("tecnicos/pro", self.db.docs)

    def test_uno_que_falla_no_para_los_demas(self):
        self.db.fallos.add("certificados/c1")
        self.reloj[0] = certificados.caducidad_ms("2028-01-31") + 1
        self.assertEqual(certificados.retirar_caducadas(self.db), 1)
        self.assertNotIn("caducaEn", self.db.docs["certificados/c2"])

    def test_con_tiempo_tasado(self):
        self.reloj[0] = certificados.caducidad_ms("2028-01-31") + 1
        self.assertEqual(certificados.retirar_caducadas(self.db, presupuesto_s=-1), 0)
        self.assertEqual(len(self.db.docs["tecnicos/pro"]["certificaciones"]), 2)

    def test_la_tarea_diaria_lo_hace(self):
        self.reloj[0] = certificados.caducidad_ms("2028-01-31") + 1
        inspect.unwrap(main.revisar_suscripciones_diario)(None)
        self.assertEqual(self.db.docs["tecnicos/pro"]["certificaciones"], [])


class PendientesSinRevisarTest(_ConCertificados):

    def setUp(self):
        super().setUp()
        self.enviar()
        self.limite = AHORA + certificados.PENDIENTE_MS

    def test_a_los_60_dias_se_rechaza_solo_se_borra_el_archivo_y_se_avisa(self):
        self.reloj[0] = self.limite
        self.assertEqual(certificados.rechazar_sin_revisar(self.db), 0)
        self.reloj[0] = self.limite + 1
        self.assertEqual(certificados.rechazar_sin_revisar(self.db), 1)
        cert = self.db.docs["certificados/c1"]
        self.assertEqual((cert["estado"], cert["motivoRechazo"], cert["decididoPor"], cert["decidido"]),
                         ("rechazado", "sin revisar a tiempo", "sistema", self.limite + 1))
        self.assertEqual(cert["propuesta"], {"entidad": "Consejería de Industria", "tipo": "electricista",
                                             "caducidad": "2030-05-31"})
        self.assertNotIn("pendienteHasta", cert)
        self.assertEqual(self.archivos(), [])
        self.assertIn("motivo", self.db.docs["notificaciones/certificado_c1"]["detalle"])
        self.assertEqual(len(self.pushes), 1)
        # Ya no sale en la consulta ni cuenta como pendiente
        self.assertEqual(certificados.rechazar_sin_revisar(self.db), 0)
        self.assertEqual(certificados._pendientes(self.db, "pro"), 0)

    def test_uno_ya_decidido_no_se_toca(self):
        self.decidir()
        self.db.docs["certificados/c1"]["pendienteHasta"] = AHORA    # resto antiguo
        self.reloj[0] = self.limite + 1
        self.assertEqual(certificados.rechazar_sin_revisar(self.db), 0)
        self.assertEqual(self.db.docs["certificados/c1"]["estado"], "aprobado")
        self.assertNotIn("pendienteHasta", self.db.docs["certificados/c1"])

    def test_con_tiempo_tasado_y_uno_que_falla_no_para_los_demas(self):
        self.subir("pro", "c2")
        self.enviar(cert_id="c2")
        self.reloj[0] = self.limite + 1
        self.assertEqual(certificados.rechazar_sin_revisar(self.db, presupuesto_s=-1), 0)
        self.db.fallos.add("certificados/c1")
        self.assertEqual(certificados.rechazar_sin_revisar(self.db), 1)
        self.assertEqual(self.db.docs["certificados/c2"]["estado"], "rechazado")
        self.assertEqual(self.db.docs["certificados/c1"]["estado"], "pendiente")

    def test_la_tarea_diaria_lo_hace(self):
        self.reloj[0] = self.limite + 1
        inspect.unwrap(main.revisar_suscripciones_diario)(None)
        self.assertEqual(self.db.docs["certificados/c1"]["estado"], "rechazado")


class HuerfanosTest(_ConCertificados):

    def setUp(self):
        super().setUp()
        self.enviar()                                                    # c1: pendiente
        viejo = AHORA - 2 * DIA_MS
        self.subir("pro", "huerfano", creado_ms=viejo)                   # la llamada no llegó
        self.subir("pro", "reciente", creado_ms=AHORA - DIA_MS + 1000)   # la app aún puede reintentar
        self.subir("pro", "decidido", creado_ms=viejo)                   # el borrado al decidir falló
        self.db.docs["certificados/decidido"] = {"uid": "pro", "estado": "aprobado",
                                                 "ruta": "certificados/pro/decidido.pdf"}
        self.subir("otro", "c1", creado_ms=viejo)                        # mismo certId que un pendiente ajeno
        self.storage.objetos["certificados/pro/c1.pdf"]["creado"] = datetime.fromtimestamp(viejo / 1000, timezone.utc)

    def test_borra_lo_que_no_es_de_un_certificado_pendiente(self):
        self.assertEqual(certificados.limpiar_huerfanos(self.db), 3)
        self.assertEqual(sorted(self.storage.objetos), ["certificados/pro/c1.pdf", "certificados/pro/reciente.pdf"])
        self.assertEqual(self.limpiezas(), [])

    def test_lo_que_storage_no_deja_borrar_va_a_la_cola(self):
        original = _Blob.delete

        def borrar(blob):
            if blob.name == "certificados/pro/huerfano.pdf":
                raise ServiceUnavailable("Storage no responde")
            original(blob)
        with mock.patch.object(_Blob, "delete", borrar):
            certificados.limpiar_huerfanos(self.db)
        self.assertEqual(self.limpiezas(), ["certificados/pro/huerfano.pdf"])

    def test_nunca_borra_por_prefijo_ni_nombres_raros(self):
        viejo = AHORA - 2 * DIA_MS
        # Un objeto «carpeta» (acaba en «/») borrado como ruta se llevaría la carpeta entera
        for nombre in ("certificados/pro/", "certificados/pro/raro.txt", "certificados/pro/sub/c9.pdf",
                       "certificados/a_b.pdf"):
            self.storage.subir(nombre, PDF, "application/pdf", creado_ms=viejo)
        self.assertEqual(certificados.limpiar_huerfanos(self.db), 3)
        self.assertEqual(sorted(self.storage.objetos), [
            "certificados/a_b.pdf", "certificados/pro/", "certificados/pro/c1.pdf", "certificados/pro/raro.txt",
            "certificados/pro/reciente.pdf", "certificados/pro/sub/c9.pdf"])
        self.assertEqual(self.limpiezas(), [])

    def test_con_tiempo_tasado(self):
        self.assertEqual(certificados.limpiar_huerfanos(self.db, presupuesto_s=-1), 0)
        self.assertEqual(len(self.storage.objetos), 5)

    def test_la_tarea_diaria_lo_hace_y_si_storage_falla_sigue(self):
        inspect.unwrap(main.revisar_suscripciones_diario)(None)
        self.assertEqual(sorted(self.storage.objetos), ["certificados/pro/c1.pdf", "certificados/pro/reciente.pdf"])
        self.storage.caido = True
        inspect.unwrap(main.revisar_suscripciones_diario)(None)      # no lanza


# ── Borrado de la cuenta ──

class PurgaCertificadosTest(_ConCertificados):

    def setUp(self):
        super().setUp()
        self.enviar()
        self.subir("pro", "sin_enviar")
        self.db.docs.update({"usuarios/otro": {"tipoUsuario": "Técnico"}, "tecnicos/otro": {"uid": "otro", "nombre": "Otro"}})
        self.subir("otro", "o1")
        self.respuesta = lectura(titular="Otro")
        self.enviar("otro", "o1")

    def test_borra_sus_certificados_su_limite_y_su_carpeta(self):
        stats = main._purgar_usuario(self.db, "pro")
        self.assertEqual(stats["certificados"], 1)
        self.assertNotIn("certificados/c1", self.db.docs)
        self.assertNotIn("limites_certificados/pro", self.db.docs)
        self.assertEqual(self.archivos(), [])                       # también el que no llegó a enviar
        # Lo del otro profesional sigue
        self.assertIn("certificados/o1", self.db.docs)
        self.assertIn("limites_certificados/otro", self.db.docs)
        self.assertEqual(self.archivos("otro"), ["certificados/otro/o1.pdf"])
        self.delete_user.assert_called_once_with("pro")

    def test_si_storage_falla_la_carpeta_va_a_la_cola(self):
        self.storage.caido = True
        stats = main._purgar_usuario(self.db, "pro")
        self.assertIn("certificados/pro/", self.limpiezas())
        self.assertGreaterEqual(stats["storagePendientes"], 1)
        self.storage.caido = False
        self.reloj[0] += main.LIMPIEZA_STORAGE_ESPERA_MS
        main._procesar_limpiezas_storage(self.db)
        self.assertEqual(self.archivos(), [])

    def test_la_cola_solo_acepta_rutas_de_certificados_completas(self):
        self.assertTrue(main._ruta_limpiable("certificados/pro/"))
        self.assertTrue(main._ruta_limpiable("certificados/pro/c1.pdf"))
        for mala in ("certificados/", "certificados//", "certificados/../", "certificados"):
            self.assertFalse(main._ruta_limpiable(mala), mala)


# ── Interruptor de Remote Config (certificados_habilitados) ──

def plantilla_certificados(valor=None, grupo=False):
    parametro = {} if valor is None else {"certificados_habilitados": {
        "defaultValue": {"value": valor}, "valueType": "BOOLEAN"}}
    if grupo:
        return {"parameters": {}, "parameterGroups": {"g": {"parameters": parametro}}}
    return {"parameters": parametro}


class InterruptorTest(_ConCertificados):
    """Con el interruptor de verdad (la base lo deja encendido), leyendo una plantilla simulada."""

    def setUp(self):
        super().setUp()
        self.plantilla = plantilla_certificados("false")
        self.lecturas = 0
        self.rc = 1000.0
        certificados.borrar_cache_habilitados()
        self.addCleanup(certificados.borrar_cache_habilitados)

    def leer(self, plantilla=None):
        def descargar():
            self.lecturas += 1
            if isinstance(self.plantilla, Exception):
                raise self.plantilla
            return self.plantilla
        return LEER_HABILITADOS(leer_plantilla=descargar if plantilla is None else (lambda: plantilla),
                                reloj=lambda: self.rc)

    def con_interruptor_real(self):
        parche = mock.patch.object(certificados, "certificados_habilitados", self.leer)
        parche.start()
        self.addCleanup(parche.stop)

    def test_apagado_enviar_responde_certificados_deshabilitados_sin_gastar_nada(self):
        self.con_interruptor_real()
        with self.assertRaises(main.https_fn.HttpsError) as error:
            self.enviar()
        self.assertEqual(error.exception.code, F.FAILED_PRECONDITION.value)
        self.assertEqual(error.exception.details, {"motivo": "certificados_deshabilitados"})
        self.assertEqual(self.gemini, [])
        self.assertNotIn("certificados/c1", self.db.docs)
        self.assertNotIn("limites_certificados/pro", self.db.docs)
        self.assertNotIn("limites_ia/pro", self.db.docs)
        # El archivo subido se queda: lo borrará limpiar_huerfanos
        self.assertEqual(self.archivos(), ["certificados/pro/c1.pdf"])

    def test_la_plantilla_de_remote_config_lo_trae_apagado(self):
        import json
        with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "remoteconfig.template.json"),
                  encoding="utf-8") as f:
            parametro = json.load(f)["parameters"]["certificados_habilitados"]
        self.assertEqual(parametro["defaultValue"], {"value": "false"})
        self.assertEqual(parametro["valueType"], "BOOLEAN")
        self.assertLess(len(parametro["description"]), 256)
        self.assertFalse(certificados.habilitados_desde_plantilla({"parameters": {"certificados_habilitados": parametro}}))

    def test_el_motivo_esta_en_los_codigos_de_error(self):
        self.assertIn("certificados_deshabilitados", certificados.CODIGOS_ERROR)
        self.assertNotIn("certificados_deshabilitados", certificados._BORRAN_ARCHIVO)

    def test_encendido_enviar_funciona(self):
        self.plantilla = plantilla_certificados("true")
        self.con_interruptor_real()
        self.assertEqual(self.enviar()["estado"], "pendiente")
        self.assertEqual(self.db.docs["certificados/c1"]["estado"], "pendiente")

    def test_encendido_en_un_grupo_tambien_vale(self):
        self.assertTrue(self.leer(plantilla_certificados("true", grupo=True)))

    def test_ausente_o_usar_el_de_la_app_es_apagado(self):
        for plantilla in (plantilla_certificados(None),
                          {"parameters": {"certificados_habilitados": {"defaultValue": {"useInAppDefault": True}}}},
                          {"parameters": {"certificados_habilitados": {}}}):
            with self.subTest(plantilla=plantilla):
                certificados.borrar_cache_habilitados()
                self.assertFalse(self.leer(plantilla))

    def test_con_fallo_de_lectura_queda_apagado_y_reintenta_al_minuto(self):
        self.plantilla = ConnectionError("sin red")
        self.assertFalse(self.leer())
        self.assertFalse(self.leer())
        self.assertEqual(self.lecturas, 1)                  # la caché del fallo evita martillear la API
        self.plantilla = plantilla_certificados("true")
        self.rc += certificados.pagos.CACHE_PARAMETROS_FALLO_S + 1
        self.assertTrue(self.leer())
        self.assertEqual(self.lecturas, 2)

    def test_un_valor_que_no_es_true_ni_false_es_apagado(self):
        for valor in ("TRUE", "1", "sí", "", "verdadero"):
            with self.subTest(valor=valor):
                certificados.borrar_cache_habilitados()
                self.plantilla = plantilla_certificados(valor)
                self.assertFalse(self.leer())
        certificados.borrar_cache_habilitados()
        self.plantilla = {"parameters": {"certificados_habilitados": "true"}}   # forma rota
        self.assertFalse(self.leer())

    def test_cache_de_cinco_minutos(self):
        self.plantilla = plantilla_certificados("true")
        self.assertTrue(self.leer())
        self.plantilla = plantilla_certificados("false")
        self.rc += certificados.pagos.CACHE_PARAMETROS_S - 1
        self.assertTrue(self.leer())
        self.assertEqual(self.lecturas, 1)
        self.rc += 2
        self.assertFalse(self.leer())
        self.assertEqual(self.lecturas, 2)

    def test_sin_parche_lee_la_plantilla_con_la_misma_api_que_los_pagos(self):
        with mock.patch.object(certificados.pagos, "_descargar_plantilla",
                               return_value=plantilla_certificados("true")) as descarga:
            self.assertTrue(LEER_HABILITADOS())
        descarga.assert_called_once_with()

    def test_decidir_funciona_con_los_certificados_apagados(self):
        self.enviar()                    # enviado cuando estaban encendidos (setUp de la base)
        self.plantilla = plantilla_certificados("false")
        self.con_interruptor_real()
        respuesta = self.decidir()
        self.assertEqual(respuesta["estado"], "aprobado")
        self.assertEqual(self.db.docs["certificados/c1"]["estado"], "aprobado")
        self.assertEqual(self.lecturas, 0)         # decidir ni mira el interruptor

    def test_la_tarea_diaria_y_la_purga_no_miran_el_interruptor(self):
        self.enviar()
        self.plantilla = plantilla_certificados("false")
        self.con_interruptor_real()
        self.reloj[0] += certificados.PENDIENTE_MS + 1000
        self.assertEqual(certificados.rechazar_sin_revisar(self.db), 1)
        self.assertEqual(self.db.docs["certificados/c1"]["estado"], "rechazado")
        self.assertEqual(certificados.retirar_caducadas(self.db), 0)
        self.reloj[0] += 2 * certificados.HUERFANO_MS
        certificados.limpiar_huerfanos(self.db)
        self.assertEqual(self.lecturas, 0)


# ── Configuración ──

class ConfiguracionCertificadosTest(unittest.TestCase):

    @staticmethod
    def app_check(funcion):
        f = funcion
        while f is not None:
            try:
                variables = inspect.getclosurevars(f).nonlocals
            except TypeError:
                variables = {}
            if "enforce_app_check" in variables:
                return variables["enforce_app_check"]
            f = getattr(f, "__wrapped__", None)
        return None

    def test_estan_registradas_en_main(self):
        for nombre in ("certificados_enviar", "certificados_decidir"):
            with self.subTest(funcion=nombre):
                self.assertIs(getattr(main, nombre), getattr(certificados, nombre))
                self.assertTrue(hasattr(getattr(main, nombre), "__firebase_endpoint__"))

    def test_region_app_check_e_instancias_como_leer_factura(self):
        factura = main.leer_factura.__firebase_endpoint__
        enviar = main.certificados_enviar.__firebase_endpoint__
        self.assertEqual(certificados.REGION, main.REGION)
        self.assertEqual(enviar.region, [main.REGION])
        self.assertEqual(enviar.maxInstances, factura.maxInstances)
        self.assertEqual(enviar.availableMemoryMb, factura.availableMemoryMb)
        self.assertIsNone(enviar.cpu)
        self.assertEqual(main.certificados_decidir.__firebase_endpoint__.region, [main.REGION])
        self.assertIs(self.app_check(main.leer_factura), True)
        for funcion in (main.certificados_enviar, main.certificados_decidir):
            self.assertIs(self.app_check(funcion), True)

    def test_main_le_pasa_todas_las_ayudas(self):
        self.assertEqual(set(certificados._AYUDAS), {
            "exigir_email_verificado", "verificar_admin", "consumir_cupo_ia", "devolver_cupo_ia", "llamar_gemini", "bucket",
            "borrar_o_encolar_storage", "preferencias", "crear_notificacion", "enviar_push"})
        self.assertIs(certificados._AYUDAS["llamar_gemini"], main._llamar_gemini)
        self.assertIs(certificados._AYUDAS["devolver_cupo_ia"], main._devolver_cupo_ia)

    def test_la_marca_de_borrado_caduca_como_en_pagos(self):
        import pagos
        self.assertEqual(certificados.BORRADO_CADUCA_MS, pagos.BORRADO_CADUCA_MS)

    def test_decidir_tiene_techo_de_instancias(self):
        self.assertLessEqual(main.certificados_decidir.__firebase_endpoint__.maxInstances, 3)

    def test_los_avisos_cubren_los_14_idiomas(self):
        self.assertEqual(set(certificados._AVISOS), set(main._TEXTOS_EMAIL))
        for idioma, textos in certificados._AVISOS.items():
            self.assertEqual(len(textos), 3, idioma)
            self.assertTrue(all(textos), idioma)

    def test_cada_motivo_tiene_su_codigo_https(self):
        self.assertTrue({"no_es_profesional", "archivo_no_valido", "ilegible", "cupo_ia", "limite",
                         "ia_no_disponible", "cert_existente"} <= certificados.CODIGOS_ERROR)
        self.assertTrue(certificados._BORRAN_ARCHIVO <= certificados.CODIGOS_ERROR)
        self.assertNotIn("ia_no_disponible", certificados._BORRAN_ARCHIVO)
        self.assertNotIn("cert_existente", certificados._BORRAN_ARCHIVO)


class UbicacionesGeminiTest(unittest.TestCase):
    """_llamar_gemini con las regiones que se le pasan: los certificados no
    salen de la UE y las facturas y los consejos siguen igual."""

    def probadas(self, **kwargs):
        ubicaciones = []

        class Cliente:
            def __init__(self, vertexai, project, location):
                ubicaciones.append(location)
                self.models = SimpleNamespace(generate_content=self.generar)

            @staticmethod
            def generar(model, contents, config):
                raise RuntimeError("404 modelo no disponible en la región")

        with mock.patch("google.genai.Client", Cliente), mock.patch("builtins.print"), \
                self.assertRaises(RuntimeError):
            main._llamar_gemini("hola", **kwargs)
        return list(dict.fromkeys(ubicaciones))

    def test_los_certificados_solo_en_la_ue(self):
        self.assertEqual(self.probadas(esquema=certificados._ESQUEMA, ubicaciones=certificados.UBICACIONES_GEMINI),
                         ["eu", "europe-west3"])

    def test_las_facturas_y_los_consejos_siguen_con_el_respaldo_global(self):
        self.assertEqual(self.probadas(), ["eu", "europe-west3", "global"])
        self.assertEqual(self.probadas(esquema=main._ESQUEMA_FACTURA, temperatura=0.0),
                         ["eu", "europe-west3", "global"])
        # La UE primero: global solo si ninguna región de la UE responde
        self.assertEqual(main.GEMINI_UBICACIONES[-1], "global")

    def test_responde_la_primera_region_que_funciona(self):
        class Cliente:
            def __init__(self, vertexai, project, location):
                self.models = SimpleNamespace(generate_content=lambda **k: SimpleNamespace(text='{"ok": true}'))
        with mock.patch("google.genai.Client", Cliente):
            self.assertEqual(main._llamar_gemini("hola", ubicaciones=("eu",)), {"ok": True})

    def test_el_registro_solo_lleva_modelo_ubicacion_y_tipo_de_error(self):
        dato = "GARCÍA LÓPEZ BT-12345"

        class ErrorApi(Exception):
            code = 404

        def cliente(respuesta):
            class Cliente:
                def __init__(self, vertexai, project, location):
                    def generar(**_):
                        if isinstance(respuesta, Exception):
                            raise respuesta
                        return SimpleNamespace(text=respuesta)
                    self.models = SimpleNamespace(generate_content=generar)
            return Cliente

        for respuesta, respondio, tipo in ((ErrorApi(f"404 {dato}"), False, "ErrorApi 404"),
                                           (f"{dato} (no es JSON)", True, "JSONDecodeError"),
                                           (None, True, "TypeError")):     # bloqueada: sin texto
            with self.subTest(tipo=tipo), mock.patch("google.genai.Client", cliente(respuesta)), \
                    mock.patch("builtins.print") as log, self.assertRaises(main.GeminiNoDisponible) as error:
                main._llamar_gemini("hola", ubicaciones=("eu",))
            registro = str(log.call_args_list) + str(error.exception)
            self.assertNotIn("BT-12345", registro)
            self.assertNotIn("GARCÍA", registro)
            self.assertIn(f"{main.GEMINI_MODELOS[0]}@eu", registro)
            self.assertIn(tipo, registro)
            self.assertIs(error.exception.respondio, respondio)

    def test_los_certificados_nunca_salen_del_eee(self):
        # Ni global ni europe-west2 (Londres), aunque cambie la lista de las facturas
        self.assertTrue(set(certificados.UBICACIONES_GEMINI) <= {"eu", "europe-west3"})
        self.assertTrue(set(certificados.UBICACIONES_GEMINI).isdisjoint({"global", "europe-west2", "us"}))
        self.assertIsNot(certificados.UBICACIONES_GEMINI, main.GEMINI_UBICACIONES)
        self.assertNotIn("europe-west2", main.GEMINI_UBICACIONES)

    def test_con_la_ue_caida_un_certificado_no_prueba_global(self):
        # Si nada de la UE responde, el error llega sin haber tocado global
        self.assertNotIn("global", self.probadas(ubicaciones=certificados.UBICACIONES_GEMINI))

    def test_el_sdk_forma_la_url_de_la_multirregion_eu(self):
        # google-genai monta solo https://aiplatform.eu.rep.googleapis.com/ para
        # `eu`; con otra versión del SDK habría que pasar http_options.base_url
        from google import genai
        from google.auth.credentials import AnonymousCredentials
        urls = {}
        for ubicacion in ("eu", "europe-west3", "global"):
            api = genai.Client(vertexai=True, project=main.PROJECT_ID, location=ubicacion,
                               credentials=AnonymousCredentials())._api_client
            urls[ubicacion] = (api._http_options.base_url, api.location)
        self.assertEqual(urls["eu"], ("https://aiplatform.eu.rep.googleapis.com/", "eu"))
        self.assertEqual(urls["europe-west3"], ("https://europe-west3-aiplatform.googleapis.com/", "europe-west3"))
        self.assertEqual(urls["global"], ("https://aiplatform.googleapis.com/", "global"))


if __name__ == "__main__":
    unittest.main()
