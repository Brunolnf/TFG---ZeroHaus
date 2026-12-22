# Pasos manuales (lista única del usuario)

Esta es la única lista de lo que tiene que hacer el usuario. Los secretos nunca se pegan en el chat: van a la variable o archivo indicado.
Estado: ☐ pendiente · ☑ hecho. Actualizada el 2026-12-09.

## Lo que tienes que hacer, por orden de prioridad

El orden es el del camino más corto a publicar la 2.4.0 (estado de cada punto de la publicación en [`publicacion.md`](publicacion.md)).

1. ☑ **Desplegar el hosting del #68** (hecho el 2026-12-09) (páginas legales con Bruno Linares y `brulinf9@gmail.com`, y la privacidad con la región de Gemini corregida). Lo despliega Claude; solo tienes que darle el permiso → [D](#d-despliegues-los-hace-claude-con-tu-permiso-expreso).
2. ☐ **Datos legales, a confirmar:** responsable y email ya están; confirma si la LSSI (art. 10) exige además NIF y domicilio en tu caso → [G](#g-datos-legales-y-revisión-de-los-borradores).
3. ☐ **Pruebas en el móvil** de lo nuevo con la build release que firmes tú → [K](#k-pruebas-en-el-móvil-antes-de-publicar).
4. ☑ **Alertas de coste y de Crashlytics** (2026-12-10) → [B2](#b2--alertas-de-coste) y [B3](#b3--alertas-de-crashlytics).
5. ☐ **Play Console:** estado de operador (DSA) y Seguridad de los datos → [J](#j-play-console-estado-de-operador-dsa-y-seguridad-de-los-datos).
6. ☐ **Play Console:** suscripciones, notificaciones, testers de licencia, ficha, cuenta de prueba, clasificación y subida del AAB firmado (el del 2026-12-10 no vale: no lleva los retoques del #81; usar el generado después, en `app/build/outputs/bundle/release/app-release.aab` del checkout principal, versionCode 8) → [C](#c-play-console).
7. ☐ **Revisión legal** de `docs/legal-borrador/` (11 `[PENDIENTE]`) y las decisiones legales → [G](#g-datos-legales-y-revisión-de-los-borradores). La 2.4.0 se publica con los pagos y los certificados apagados; activarlos (Remote Config) exige antes esta revisión y desplegar las páginas revisadas. Para publicar apagados puede ir después.
8. ☐ **Stripe en modo test** (cuenta, 2 webhooks, 3 secretos y clave publicable; los parámetros de Remote Config ya existen, apagados) → [B1](#b1--stripe-en-modo-test). Hace falta para probar los pagos; no para publicar con los pagos apagados.
9. ☐ **Decisión sobre el permiso `secretAccessor` de SMTP** → [H](#h-decisiones-técnicas-y-prueba-de-gemini).
10. ☐ **Prueba de Gemini en la UE** → [H](#h-decisiones-técnicas-y-prueba-de-gemini).
11. ☐ **App Check con Play Integrity**, solo después de publicar → [B4](#b4--app-check-con-play-integrity).
12. ☐ **Decisión A5** (revisor del código de Opus) → [A](#a-decisiones).

## A. Decisiones

| ID | Decisión | Estado |
|----|----------|--------|
| A1 | Los PR los fusiona el usuario; los de Dependabot, Claude con el CI en verde. | ☑ 2026-11-12, **superada**: desde el 2026-11-17 Claude fusiona todos los PR con el CI en verde y hace los pasos manuales que puede |
| A2 | Pago con retención: comisión, plazo de liberación e importe máximo configurables en Remote Config; valores propuestos en `docs/plan.md` §2. | ☑ a falta del OK del plan |
| A3 | Pagos solo en modo test; los pagos reales quedan fuera del alcance. | ☑ 2026-11-12 |
| A4 | `docs/auditoria.md` no se sube al repo hasta desplegar los arreglos altos. | ☑ 2026-11-12 |
| A5 | Quién revisa el código de `critical-implementer` (Opus): la tabla pone al revisor en Opus y a la vez pide que no revise el modelo que escribió. En el PR #48 revisó Fable. | ☐ «Fable» u «Opus» |

## B. Cuentas y claves

### B1 · Stripe en modo test
(F3, bloque de pagos; bloque E fusionado en #59, sin desplegar)
- **Cuenta:** dashboard.stripe.com → crear cuenta (sin activar pagos reales) → interruptor «Modo de prueba» activado → menú **Connect** → *Empezar* → tipo *Plataforma o marketplace*. Después **Desarrolladores → Claves de API**.
- **Dos webhooks** (Desarrolladores → Webhooks → Añadir endpoint), los dos con la URL `https://europe-west1-zerohaus-2a865.cloudfunctions.net/stripe_webhook` y la versión de API `2026-10-28.endive`:
  1. *Plataforma* («Eventos de tu cuenta»): `payment_intent.succeeded`, `payment_intent.payment_failed`, `charge.dispute.created` y `charge.dispute.closed`.
  2. *Connect* («Eventos de cuentas conectadas»): `account.updated`.
- **Secretos:** hoy `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET` y `STRIPE_WEBHOOK_SECRET_CONNECT` valen el provisional `pendiente` (el CLI de Firebase exige que existan para desplegar cualquier function; el servidor rechaza todo lo que no empiece por `sk_test_`). Sustitúyelos con `firebase functions:secrets:set <NOMBRE>` (lo pide el terminal): `STRIPE_SECRET_KEY` = `sk_test_…`; `STRIPE_WEBHOOK_SECRET` = `whsec_…` del endpoint de plataforma; `STRIPE_WEBHOOK_SECRET_CONNECT` = `whsec_…` del endpoint de Connect.
- **Clave publicable:** `STRIPE_PUBLISHABLE_KEY=pk_test_…` en `local.properties` del checkout principal. Para el AAB de Play va **vacía**.
- **Remote Config:** ☑ 2026-12-10, versión 13: `pagos_habilitados` (`false`), `pago_comision_pct` (`10`), `pago_liberacion_dias` (`7`), `pago_importe_max_eur` (`3000`) y `certificados_habilitados` (`false`). Para activar, cambiar el interruptor y publicar.
- Comprobar: `firebase functions:secrets:get STRIPE_SECRET_KEY` lista una versión activa distinta de `pendiente`; los dos endpoints muestran «Activo».
- Después Claude despliega índices → reglas → functions de pagos, y haces la prueba con la tarjeta `4242 4242 4242 4242` ([K](#k-pruebas-en-el-móvil-antes-de-publicar)).
- Respóndeme: «hecho B1».

### B2 · Alertas de coste ☑ 2026-12-10 (ya existía el presupuesto «ZeroHaus»: 5 €/mes, avisos al 50, 90 y 100 % a los administradores de facturación)
(F3, bloque de observabilidad)
- Cómo: console.cloud.google.com → proyecto `zerohaus-2a865` → **Facturación → Presupuestos y alertas → Crear presupuesto** → ámbito: este proyecto → importe mensual → umbrales 50 %, 90 % y 100 % → avisos por correo a los administradores de facturación.
- Comprobar: el presupuesto aparece en la lista con sus tres umbrales.
- Respóndeme: «hecho B2» y el importe elegido.

### B3 · Alertas de Crashlytics ☑ 2026-12-10 (correo en problemas irrecuperables nuevos y ANR nuevos, activado por Claude; ya estaban regresiones, problemas frecuentes y alertas de velocidad)
(F3)
- Cómo: console.firebase.google.com → proyecto → ⚙ **Configuración del proyecto → Alertas** → Crashlytics → activar correo para *problemas fatales nuevos*, *regresiones* y *alertas de velocidad*.
- Comprobar: los tres interruptores quedan activados.
- Respóndeme: «hecho B3».

### B4 · App Check con Play Integrity
(F4, después de publicar)
- Cómo: Play Console → app → **Integridad de la app → Firma de apps** → copiar la huella SHA-256 de la clave de firma de la app. Firebase → **App Check → Apps** → `es.zerohaus.app` → Play Integrity → pegar la huella. Con las métricas de solicitudes verificadas por encima del 95 %: **App Check → APIs** → Firestore y Storage → *Aplicar*.
- Comprobar: en APIs aparece «Aplicado» y la app sigue leyendo datos.
- Respóndeme: «hecho B4».

### B5 · API de OCR ☑ no hace falta
(Solo si se eligiera Cloud Vision en vez de Gemini en Vertex, que ya está activo. Se eligió Gemini para los certificados y las facturas.)
- Cómo: Cloud Console → **APIs y servicios → Biblioteca** → *Cloud Vision API* → Habilitar.
- Respóndeme: «hecho B5».

### B6 · Cambio de email solo con verificación ☑ 2026-11-17 (ya estaba activo)
- Cómo: console.firebase.google.com → proyecto → **Authentication → Configuración → Acciones de los usuarios** → marcar *Protección de enumeración de correos electrónicos (recomendado)* → Guardar. Con ella, Auth no deja cambiar el email de una cuenta sin verificar el nuevo.
- Comprobar: la casilla queda marcada tras recargar la página.
- Respóndeme: «hecho B6» y si estaba ya marcada.

### B7 · Permiso de la cuenta de servicio para cancelar suscripciones ☑ 2026-11-17 (`140712303137-compute@…`, solo ZeroHaus: ver datos financieros y gestionar pedidos y suscripciones; cubre también el acceso a la API de C1)
- Por qué: al borrar una cuenta, el servidor cancela antes la renovación en Google Play. Sin este permiso, quien tenga una suscripción activa no podrá borrar su cuenta.
- Cómo: Play Console → **Usuarios y permisos** → la cuenta de servicio de Functions (`…-compute@developer.gserviceaccount.com`) → **Permisos de la aplicación** → ZeroHaus → marcar *Gestionar pedidos y suscripciones* → Aplicar.
- Comprobar: el permiso aparece marcado al volver a abrir la cuenta.
- Respóndeme: «hecho B7».

### B8 · Privacidad: identificador anónimo de Crashlytics ☑ 2026-11-17 (web en #53 y desplegada; Play guardado, pendiente de enviar a revisión con la próxima versión)
- Qué: Crashlytics recibe ahora un identificador de usuario (SHA-256 del uid). Es un seudónimo y sigue siendo dato personal.
- Cómo: en `public/privacidad.html`, apartado de Crashlytics, añadir «un identificador seudónimo de la cuenta, para agrupar los fallos de un mismo usuario». En Play Console → **Contenido de la app → Seguridad de los datos**, marcar *Identificadores de usuario* recogido para *Analíticas* / *Diagnóstico*, no compartido. Te puedo redactar el texto de la web si me lo pides.
- Respóndeme: «hecho B8».

## C. Play Console

**C1 · Suscripciones y API** — **Monetizar → Suscripciones**: activos `verificado_trimestral`, `verificado_anual`, `destacado_mensual`, `destacado_anuncios_mensual`. **Configuración → Acceso a API**: cuenta de servicio de Functions con permiso de datos financieros. Comprobar: una compra de prueba activa el plan en la app.

**C2 · Notificaciones en tiempo real** — Cloud Console → Pub/Sub → tema `play-rtdn` → Permisos → añadir `google-play-developer-notifications@system.gserviceaccount.com` como *Publicador de Pub/Sub*. Play Console → **Monetizar → Configuración de monetización** → nombre del tema → *Enviar notificación de prueba*. Comprobar: la prueba aparece en el log de `on_play_rtdn`.

**C3 · Publicación** — subir el AAB firmado a prueba interna o cerrada, ficha, seguridad de los datos, clasificación de contenido y cuenta de prueba con email verificado para los revisores. Si la cuenta personal de desarrollador es posterior al 13-11-2023, Google exige prueba cerrada con 12 testers durante 14 días (**confirmar en la ayuda oficial de Play Console**).

**C4 · Testers de licencia** — Play Console → **Configuración → Pruebas de licencias** → añadir tu cuenta de Google, para comprar sin cargo.

## D. Despliegues (los hace Claude con tu permiso expreso)

**Hosting del #68** (páginas legales corregidas): ☑ desplegado el 2026-12-09. Orden general: índices → reglas → functions → hosting, siempre desde `C:\Users\bruli\zerohaus-deploy` ([L](#l-limpieza-y-entorno-de-despliegue)). Hecho hasta el 2026-12-09: bloques 0, A, B, C, D, I y F. Falta el de las functions de pagos, que espera a B1. Nunca se tocan roles IAM.

## F. Entorno local (solo si fallan las suites)

La ruta del worktree es muy larga. Si Gradle o el venv de Python fallan por longitud de ruta: activar rutas largas de Windows (PowerShell como administrador: `New-ItemProperty -Path HKLM:\SYSTEM\CurrentControlSet\Control\FileSystem -Name LongPathsEnabled -Value 1 -PropertyType DWORD -Force`) y `git config --global core.longpaths true`.

## G. Datos legales y revisión de los borradores

1. ☐ **Datos del titular, a confirmar.** Responsable (Bruno Linares) y email (`brulinf9@gmail.com`) ya están en las páginas legales (#68, desplegado el 2026-12-09; ver [D](#d-despliegues-los-hace-claude-con-tu-permiso-expreso)). A confirmar: si, según el artículo 10 de la LSSI, hace falta publicar además NIF y domicilio en tu caso. Si hace falta, dáselos a Claude para colocarlos en `public/` y desplegar.
2. ☐ **Revisión legal de `docs/legal-borrador/`**: copias de `terminos.html` y `privacidad.html` con pagos entre usuarios (Stripe) y certificados, sin publicar, con 11 `[PENDIENTE]` listados en su `LEEME.md` (PSD2, IVA de la comisión, desistimiento, DAC7, bases jurídicas, transferencias fuera del EEE…), con los datos de `docs/plan.md` §4. Cuando estén resueltos, Claude copia los borradores sobre `public/` y despliega. Hasta entonces, no se activan los pagos ni los certificados (`pagos_habilitados` y `certificados_habilitados` en `false`). Para activarlos: revisión resuelta → desplegar las páginas revisadas → poner los interruptores en `true` en Remote Config.
3. ☐ **Decisiones legales:**
   - Plazo de conservación de los pagos cerrados, que se guardan seudonimizados (plan §4).
   - Si, ante un contracargo después de liberar, se le revierte la transferencia al profesional (hoy solo se avisa al administrador).

## H. Decisiones técnicas y prueba de Gemini

1. ☐ **Permiso `secretAccessor` de SMTP.** En el despliegue del 2026-12-03 el CLI de Firebase concedió `roles/secretmanager.secretAccessor` sobre `SMTP_USUARIO` y `SMTP_CLAVE` a la cuenta de servicio de compute, porque la tarea diaria los necesita para avisar al administrador. Decide: *dejarlo* (sin él la tarea diaria no puede avisar) o *quitarlo* (y dárselo a una cuenta de servicio propia de la function). Claude no toca roles IAM: si quitas o cambias el permiso, lo haces tú en la consola.
2. ☐ **Prueba de Gemini en la UE.** Pide unos consejos de IA y una factura en la app y comprueba en los logs de Cloud (`generar_sugerencias_ia`, `leer_factura`) que la región es `eu` o `europe-west3` y no `global`. En `europe-west1` no hay ningún modelo; los certificados solo usan `eu` y `europe-west3`.

## J. Play Console: estado de operador (DSA) y Seguridad de los datos

1. ☐ **Estado de operador (DSA):** Play Console → **Contenido de la app** → *Ley de Servicios Digitales* → declarar si eres comerciante (la app tiene suscripciones de profesionales) y completar los datos que pide.
2. ☐ **Seguridad de los datos:** ya está guardado «IDs de usuario» (B8). Falta decidir y declarar *Número de teléfono* (los perfiles de profesional lo guardan) y *datos de pago (Stripe)* (solo si se activan los pagos), y revisar *Fotos y archivos* por los certificados (se borran al decidir). Después, **enviar a revisión con esta versión** (2.4.0).

## K. Pruebas en el móvil antes de publicar

Con la build release que firmes tú (sin la clave de Stripe, salvo la prueba de pagos):

1. ☐ **Release con R8 y sesión iniciada** (ya probada en el emulador sin sesión): sin cierres y, para cada modelo de Firestore, leer y escribir: abrir y enviar en un chat, generar un informe y abrir el historial, publicar una reseña, ver las notificaciones, cambiar un ajuste, ver la suscripción, editar el perfil de profesional y crear o editar una vivienda. Y un fallo de prueba que llegue a Crashlytics con la traza legible.
2. ☐ **Denunciar y bloquear:** denunciar a un usuario desde el chat y desde su perfil, denunciar una reseña, bloquear y comprobar que el bloqueado no puede escribirte; ver y resolver la denuncia en el panel de administrador y comprobar que llega el aviso al correo.
3. ☐ **Certificados** (con `certificados_habilitados` en `true` solo para la prueba; después, otra vez en `false`): subir uno desde un perfil profesional, ver su estado, revisarlo desde el panel de administrador (aprobar y rechazar), comprobar el distintivo en el perfil público y que el archivo se borra.
4. ☐ **Gráficas por vivienda:** dos viviendas, con dos informes del piso y uno del chalet. El piso muestra su evolución; el chalet, solo su consumo. Un reintento del preestudio deja una sola vivienda y un solo informe nuevo.
5. ☐ **Restaurar compras** con dos cuentas de ZeroHaus en el mismo móvil.
6. ☐ **Borrado de cuenta** con una suscripción vigente (avisa de que se cancela) y sin ella.
7. ☐ **Suscripción** con tester de licencia ([C4](#c-play-console)) y recepción de un push.
8. ☐ **Pagos** (solo tras B1, con `pagos_habilitados` en `true` solo para la prueba): solicitar, pagar con `4242 4242 4242 4242`, terminar y confirmar; probar también una disputa. Después, `pagos_habilitados` otra vez en `false`.

## L. Limpieza y entorno de despliegue

**Worktree de despliegue:** `C:\Users\bruli\zerohaus-deploy`, creado el 2026-12-09 con su venv (Python 3.11). Los despliegues se hacen desde ahí; no lo borres. Limpieza hecha (2026-12-09): #43 cerrado, worktrees antiguos y `%TEMP%\wt-deploy` borrados.
