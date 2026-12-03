// Tests de storage.rules (con reglas cruzadas contra Firestore). Ejecutar desde
// esta carpeta: npm install && npm test
import { readFileSync } from "node:fs";
import { after, before, beforeEach, describe, it } from "node:test";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import { deleteDoc, doc, setDoc } from "firebase/firestore";
import { deleteObject, getMetadata, ref, updateMetadata, uploadBytes } from "firebase/storage";

let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-zerohaus",
    firestore: { rules: readFileSync("../firestore.rules", "utf8") },
    storage: { rules: readFileSync("../storage.rules", "utf8") },
  });
});

after(async () => env?.cleanup());

const verificado = (uid) =>
  env.authenticatedContext(uid, { email: `${uid}@x.es`, email_verified: true }).storage();
const sinVerificar = (uid) =>
  env.authenticatedContext(uid, { email: `${uid}@x.es`, email_verified: false }).storage();

const imagen = new Uint8Array([0xff, 0xd8, 0xff, 0xe0]);
const jpeg = { contentType: "image/jpeg" };

beforeEach(async () => {
  await env.clearFirestore();
  await env.clearStorage();
  await env.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), "chats/c1"), { participantes: ["cliente", "pro"] });
    // Foto que el profesional ya envió por el chat
    await uploadBytes(ref(ctx.storage(), "chats/c1/m1.jpg"), imagen, jpeg);
  });
});

describe("archivos del chat", () => {
  it("un participante envía un archivo nuevo", async () => {
    await assertSucceeds(uploadBytes(ref(verificado("cliente"), "chats/c1/m2.jpg"), imagen, jpeg));
  });

  it("un participante no puede sobrescribir lo que envió el otro", async () => {
    await assertFails(uploadBytes(ref(verificado("cliente"), "chats/c1/m1.jpg"), imagen, jpeg));
  });

  it("un participante no puede borrar lo que envió el otro", async () => {
    await assertFails(deleteObject(ref(verificado("cliente"), "chats/c1/m1.jpg")));
  });

  it("solo los participantes ven los archivos", async () => {
    await assertSucceeds(getMetadata(ref(verificado("pro"), "chats/c1/m1.jpg")));
    await assertFails(getMetadata(ref(verificado("otro"), "chats/c1/m1.jpg")));
  });

  it("alguien ajeno al chat no puede subir archivos", async () => {
    await assertFails(uploadBytes(ref(verificado("otro"), "chats/c1/m3.jpg"), imagen, jpeg));
  });

  it("sin el email verificado no se sube nada", async () => {
    await assertFails(uploadBytes(ref(sinVerificar("cliente"), "chats/c1/m4.jpg"), imagen, jpeg));
  });

  it("se envían PDF, pero no otros archivos como una APK", async () => {
    const st = verificado("cliente");
    const pdf = new Uint8Array([0x25, 0x50, 0x44, 0x46]);
    await assertSucceeds(uploadBytes(ref(st, "chats/c1/m5_presupuesto.pdf"), pdf, { contentType: "application/pdf" }));
    await assertFails(uploadBytes(ref(st, "chats/c1/m6_app.apk"), pdf,
      { contentType: "application/vnd.android.package-archive" }));
    // Un PDF de mentira con otra extensión tampoco
    await assertFails(uploadBytes(ref(st, "chats/c1/m7_app.apk"), pdf, { contentType: "application/pdf" }));
  });
});

// Bloque D: con un bloqueo, el mensaje se deniega en Firestore; sin esto el
// adjunto (hasta 15 MB) quedaría subido y huérfano
describe("archivos del chat con un bloqueo", () => {
  const bloquear = (autor, bloqueado) =>
    env.withSecurityRulesDisabled((ctx) =>
      setDoc(doc(ctx.firestore(), `bloqueos/${autor}_${bloqueado}`), { autor, bloqueado, fecha: 1 }));

  for (const [autor, bloqueado] of [["pro", "cliente"], ["cliente", "pro"]]) {
    it(`si ${autor} bloquea a ${bloqueado}, ${bloqueado} no sube nada al chat`, async () => {
      await bloquear(autor, bloqueado);
      await assertFails(uploadBytes(ref(verificado(bloqueado), "chats/c1/b1.jpg"), imagen, jpeg));
      const pdf = new Uint8Array([0x25, 0x50, 0x44, 0x46]);
      await assertFails(uploadBytes(ref(verificado(bloqueado), "chats/c1/b2_doc.pdf"), pdf,
        { contentType: "application/pdf" }));
    });
  }

  it("un bloqueo con otra persona no afecta a este chat", async () => {
    await bloquear("otro", "cliente");
    await bloquear("cliente", "otro");
    await assertSucceeds(uploadBytes(ref(verificado("cliente"), "chats/c1/b3.jpg"), imagen, jpeg));
  });

  it("al desbloquear se vuelve a poder enviar archivos", async () => {
    await bloquear("pro", "cliente");
    await assertFails(uploadBytes(ref(verificado("cliente"), "chats/c1/b4.jpg"), imagen, jpeg));
    await env.withSecurityRulesDisabled((ctx) => deleteDoc(doc(ctx.firestore(), "bloqueos/pro_cliente")));
    await assertSucceeds(uploadBytes(ref(verificado("cliente"), "chats/c1/b4.jpg"), imagen, jpeg));
  });
});

describe("fotos de perfil", () => {
  it("cada uno sube y cambia su propia foto", async () => {
    const st = verificado("cliente");
    await assertSucceeds(uploadBytes(ref(st, "perfiles/cliente/foto_perfil"), imagen, jpeg));
    await assertSucceeds(uploadBytes(ref(st, "perfiles/cliente/foto_perfil"), imagen, jpeg));
  });

  it("no se puede cambiar la foto de otro", async () => {
    await assertFails(uploadBytes(ref(verificado("cliente"), "perfiles/pro/foto_perfil"), imagen, jpeg));
  });

  it("la foto de perfil tiene que ser una imagen", async () => {
    await assertFails(uploadBytes(ref(verificado("cliente"), "perfiles/cliente/foto_perfil"),
      imagen, { contentType: "application/x-msdownload" }));
  });
});

// Quinta auditoría (2026-11): tipos de imagen, borrado y nombre de la foto de perfil
describe("imágenes: tipos permitidos, borrado y ruta de la foto de perfil", () => {
  const svg = { contentType: "image/svg+xml" };

  it("se aceptan fotos jpeg, png y webp en el chat y en el perfil", async () => {
    const st = verificado("cliente");
    for (const [i, tipo] of ["image/jpeg", "image/png", "image/webp"].entries()) {
      await assertSucceeds(uploadBytes(ref(st, `chats/c1/f${i}.jpg`), imagen, { contentType: tipo }));
      await assertSucceeds(uploadBytes(ref(st, "perfiles/cliente/foto_perfil"), imagen, { contentType: tipo }));
    }
  });

  it("no se aceptan SVG ni otros tipos de imagen", async () => {
    const st = verificado("cliente");
    await assertFails(uploadBytes(ref(st, "chats/c1/m8.svg"), imagen, svg));
    await assertFails(uploadBytes(ref(st, "chats/c1/m9.jpg"), imagen, { contentType: "image/x-icon" }));
    await assertFails(uploadBytes(ref(st, "perfiles/cliente/foto_perfil"), imagen, svg));
    // Tampoco cambiando el tipo de una foto ya subida
    await uploadBytes(ref(st, "perfiles/cliente/foto_perfil"), imagen, jpeg);
    await assertFails(updateMetadata(ref(st, "perfiles/cliente/foto_perfil"), svg));
  });

  it("el dueño puede borrar su foto de perfil, pero no la de otro", async () => {
    await uploadBytes(ref(verificado("cliente"), "perfiles/cliente/foto_perfil"), imagen, jpeg);
    await assertFails(deleteObject(ref(verificado("pro"), "perfiles/cliente/foto_perfil")));
    await assertFails(deleteObject(ref(sinVerificar("cliente"), "perfiles/cliente/foto_perfil")));
    await assertSucceeds(deleteObject(ref(verificado("cliente"), "perfiles/cliente/foto_perfil")));
  });

  it("la foto de perfil solo se guarda con el nombre que usa la app", async () => {
    const st = verificado("cliente");
    await assertFails(uploadBytes(ref(st, "perfiles/cliente/otra.jpg"), imagen, jpeg));
    await assertFails(uploadBytes(ref(st, "perfiles/cliente/copias/1.jpg"), imagen, jpeg));
    await assertSucceeds(uploadBytes(ref(st, "perfiles/cliente/foto_perfil"), imagen, jpeg));
  });
});

// Bloque F: documentos de los certificados profesionales. Los lee Gemini
// (certificados_enviar) y los borra el servidor al decidir: llevan datos
// personales de un documento oficial
describe("certificados profesionales", () => {
  const pdf = new Uint8Array([0x25, 0x50, 0x44, 0x46]);
  const png = new Uint8Array([0x89, 0x50, 0x4e, 0x47]);
  const tipoPdf = { contentType: "application/pdf" };
  const admin = () =>
    env.authenticatedContext("admin", { email: "admin@x.es", email_verified: true, admin: true }).storage();

  beforeEach(async () => {
    await env.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, "usuarios/pro"), { uid: "pro", tipoUsuario: "Técnico" });
      await setDoc(doc(db, "usuarios/empresa"), { uid: "empresa", tipoUsuario: "Empresa" });
      await setDoc(doc(db, "usuarios/cliente"), { uid: "cliente", tipoUsuario: "Propietario" });
      // Certificado ya subido por el profesional
      await uploadBytes(ref(ctx.storage(), "certificados/pro/cert1.pdf"), pdf, tipoPdf);
    });
  });

  it("el profesional sube su certificado en PDF, JPEG o PNG", async () => {
    const st = verificado("pro");
    await assertSucceeds(uploadBytes(ref(st, "certificados/pro/AbC123.pdf"), pdf, tipoPdf));
    await assertSucceeds(uploadBytes(ref(st, "certificados/pro/foto1.jpg"), imagen, jpeg));
    await assertSucceeds(uploadBytes(ref(st, "certificados/pro/foto2.png"), png, { contentType: "image/png" }));
    await assertSucceeds(uploadBytes(ref(verificado("empresa"), "certificados/empresa/e1.pdf"), pdf, tipoPdf));
  });

  it("nadie sube en la carpeta de otro", async () => {
    await assertFails(uploadBytes(ref(verificado("empresa"), "certificados/pro/ajeno.pdf"), pdf, tipoPdf));
    await assertFails(uploadBytes(ref(admin(), "certificados/pro/admin.pdf"), pdf, tipoPdf));
  });

  it("sin el email verificado o sin ser profesional no se sube nada", async () => {
    await assertFails(uploadBytes(ref(sinVerificar("pro"), "certificados/pro/c2.pdf"), pdf, tipoPdf));
    // Un cliente no tiene perfil profesional al que añadir el distintivo
    await assertFails(uploadBytes(ref(verificado("cliente"), "certificados/cliente/c3.pdf"), pdf, tipoPdf));
    await assertFails(uploadBytes(ref(verificado("sin_perfil"), "certificados/sin_perfil/c4.pdf"), pdf, tipoPdf));
  });

  it("como mucho 10 MB", async () => {
    const st = verificado("pro");
    const grande = new Uint8Array(10 * 1024 * 1024);
    await assertFails(uploadBytes(ref(st, "certificados/pro/grande.pdf"), grande, tipoPdf));
    await assertSucceeds(uploadBytes(ref(st, "certificados/pro/justo.pdf"), grande.subarray(1), tipoPdf));
  });

  it("solo PDF, JPEG y PNG, y la extensión tiene que cuadrar con el tipo", async () => {
    const st = verificado("pro");
    await assertFails(uploadBytes(ref(st, "certificados/pro/w1.webp"), imagen, { contentType: "image/webp" }));
    await assertFails(uploadBytes(ref(st, "certificados/pro/s1.svg"), imagen, { contentType: "image/svg+xml" }));
    await assertFails(uploadBytes(ref(st, "certificados/pro/a1.apk"), pdf,
      { contentType: "application/vnd.android.package-archive" }));
    await assertFails(uploadBytes(ref(st, "certificados/pro/x1.jpg"), pdf, tipoPdf));
    await assertFails(uploadBytes(ref(st, "certificados/pro/x2.pdf"), imagen, jpeg));
    await assertFails(uploadBytes(ref(st, "certificados/pro/x3.png"), imagen, jpeg));
    await assertFails(uploadBytes(ref(st, "certificados/pro/x4.jpeg"), imagen, jpeg));
    await assertFails(uploadBytes(ref(st, "certificados/pro/x5.PDF"), pdf, tipoPdf));
    await assertFails(uploadBytes(ref(st, "certificados/pro/x6"), pdf, tipoPdf));
  });

  it("el id del certificado solo lleva letras y números, de 1 a 128", async () => {
    const st = verificado("pro");
    await assertFails(uploadBytes(ref(st, "certificados/pro/a_b.pdf"), pdf, tipoPdf));
    await assertFails(uploadBytes(ref(st, "certificados/pro/a.b.pdf"), pdf, tipoPdf));
    await assertFails(uploadBytes(ref(st, "certificados/pro/.pdf"), pdf, tipoPdf));
    await assertFails(uploadBytes(ref(st, "certificados/pro/sub/c1.pdf"), pdf, tipoPdf));
    await assertFails(uploadBytes(ref(st, `certificados/pro/${"a".repeat(129)}.pdf`), pdf, tipoPdf));
    await assertSucceeds(uploadBytes(ref(st, `certificados/pro/${"a".repeat(128)}.pdf`), pdf, tipoPdf));
  });

  it("no se sobrescribe, ni se cambia ni se borra lo subido (lo borra el servidor)", async () => {
    const st = verificado("pro");
    await assertFails(uploadBytes(ref(st, "certificados/pro/cert1.pdf"), pdf, tipoPdf));
    await assertFails(updateMetadata(ref(st, "certificados/pro/cert1.pdf"), { contentType: "image/png" }));
    await assertFails(deleteObject(ref(st, "certificados/pro/cert1.pdf")));
    await assertFails(deleteObject(ref(admin(), "certificados/pro/cert1.pdf")));
  });

  it("lo leen su dueño y el administrador, nadie más", async () => {
    await assertSucceeds(getMetadata(ref(verificado("pro"), "certificados/pro/cert1.pdf")));
    await assertSucceeds(getMetadata(ref(admin(), "certificados/pro/cert1.pdf")));
    await assertFails(getMetadata(ref(verificado("empresa"), "certificados/pro/cert1.pdf")));
    await assertFails(getMetadata(ref(verificado("cliente"), "certificados/pro/cert1.pdf")));
    await assertFails(getMetadata(ref(sinVerificar("pro"), "certificados/pro/cert1.pdf")));
    // Un administrador sin el email verificado tampoco
    const adminSinVerificar = env.authenticatedContext("admin2",
      { email: "admin2@x.es", email_verified: false, admin: true }).storage();
    await assertFails(getMetadata(ref(adminSinVerificar, "certificados/pro/cert1.pdf")));
  });
});
