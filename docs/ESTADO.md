# Estado — 2026-12-09

## Hecho
- F1 y F2 cerrados. Plan aprobado (`docs/plan.md`). Auditoría en `docs/auditoria.md` (solo local).
- F3, bloques 0, A, B, C y G fusionados en `main` (#47–#53) y desplegados el 2026-11-17: reglas de Firestore y Storage, functions (`on_tecnico_creado` nueva) y hosting (privacidad).
- Pasos manuales B6 (ya estaba activo), B7 (cuenta de servicio en Play Console con datos financieros y gestión de pedidos y suscripciones) y B8 (texto web y «IDs de usuario» en Seguridad de los datos, guardado sin enviar a revisión).
- T-C4 fusionado en #55.
- Bloque D (denunciar y bloquear) fusionado en #57 y desplegado el 2026-11-18. Se desplegaron:
  - el índice `mensajes (emisorUid, fecha)`;
  - las reglas de Firestore y Storage;
  - las functions `on_denuncia_creada` (nueva), `on_message_created`, `eliminar_usuario_completo` y `eliminar_mi_cuenta`.

  Las reseñas no se bloquean: para eso está «Denunciar reseña». Al borrar una cuenta se borran también las denuncias que ha recibido. Los avisos de denuncias llegan al buzón de SMTP_USUARIO (como mucho 20 al día y 5 por autor).
- Bloque E (pago con retención, T-E1 a T-E8) fusionado en #59 el 2026-11-20, **sin desplegar**.
  - Stripe Connect con cuentas Express y «separate charges and transfers», solo en modo test.
  - El servidor rechaza las claves que no son de test.
  - Con `pagos_habilitados` apagado no se abre dinero nuevo, pero lo que está en curso se puede terminar.
  - El borrado de cuenta no depende de Stripe: si hay dinero retenido no se borra, y la limpieza en Stripe pasa por la cola `/limpieza_stripe`.
  - Los contracargos solo avisan al administrador; no se le revierte la transferencia al profesional.
- Bloque I (revisión externa de ChatGPT, verificada: 8 hallazgos confirmados y 1 plausible) fusionado en #61 el 2026-11-26 y desplegado el 2026-12-03. Se desplegaron:
  - `firestore:rules`;
  - las functions nuevas `on_mensaje_borrado`, `on_limpieza_storage_creada` y `on_denuncia_resuelta`;
  - las actualizadas `revisar_suscripciones_diario`, `eliminar_mi_cuenta` y `eliminar_usuario_completo`.

  El CLI de Firebase exige que existan los secretos de Stripe para desplegar cualquier function, así que se crearon `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET` y `STRIPE_WEBHOOK_SECRET_CONNECT` con el valor provisional `pendiente`. El servidor rechaza cualquier clave que no empiece por `sk_test_`. En el despliegue, el CLI concedió `roles/secretmanager.secretAccessor` sobre `SMTP_USUARIO` y `SMTP_CLAVE` a la cuenta de servicio de compute, que la tarea diaria necesita para avisar al administrador.
  - El borrado de cuenta ya no pierde archivos si falla Storage: cola `/limpieza_storage`, reintentada cada día.
  - El servidor borra el adjunto de un mensaje eliminado, y lo conserva 30 días si el chat tiene una denuncia pendiente.
  - En la app:
    - «Restaurar compras» funciona con dos cuentas de ZeroHaus.
    - Las gráficas van por vivienda.
    - La vivienda y el informe se guardan en un lote atómico.
    - El mensaje y el chat se escriben en un mismo lote.
    - Las respuestas de IA no se cruzan entre informes.
    - El historial distingue un error de «sin informes».
  - En las reglas:
    - `mediaUrl` tiene que llevar el id del propio mensaje.
    - Los no leídos propios solo se quedan igual o vuelven a 0.
    - Los del otro solo suben de 1 en 1.
- Bloque F (certificados con OCR) y T-E9 fusionados en #66 y desplegados el 2026-12-09. Se desplegaron:
  - las functions `certificados_enviar` y `certificados_decidir` (nuevas), y las actualizadas `revisar_suscripciones_diario`, `eliminar_mi_cuenta`, `eliminar_usuario_completo`, `generar_sugerencias_ia` y `leer_factura`;
  - las reglas de Firestore y Storage;
  - el hosting, solo con la página nueva `/stripe/retorno` (responde 200).

  Los certificados se publican **apagados**, tras el interruptor `certificados_habilitados` de Remote Config (`false` por defecto), igual que los pagos con `pagos_habilitados`. La ficha y las notas de Play no los anuncian.

  El OCR propone y siempre decide el administrador. El perfil público solo muestra el tipo, la entidad y la caducidad. El archivo se borra al decidir.

  Gemini: en `europe-west1` no hay ningún modelo. Los certificados usan solo `eu` y `europe-west3`; las facturas y los consejos prueban primero esas dos y después `global`.

  Los borradores legales de los pagos y los certificados están en `docs/legal-borrador/`, sin publicar, con 11 `[PENDIENTE]`.

- Limpieza (2026-12-09): quitados los worktrees `%TEMP%\wt-observabilidad`, `%TEMP%\wt-endurecer-app`, `%TEMP%\wt-deploy` y los tres `.claude/worktrees/agent-*`. Ninguno tenía trabajo sin guardar y sus ramas se conservan.
- Páginas legales: el PR #43 de octubre no llegó a fusionarse, así que `main` (y las páginas publicadas desde el 2026-11-17) tenían `soporte@zerohaus.es`, que no existe, y no nombraban al responsable. Corregido en #68 (fusionado); el #43 está cerrado. Hosting desplegado el 2026-12-09, junto con `certificados_enviar` (interruptor `certificados_habilitados`, #69).
- Bloque H preparado en `release/2.4.0` (versionCode 8):
  - R8 sin `-keep` de paquetes enteros; la release compila y arranca en el emulador sin sesión. Falta la prueba con sesión iniciada en un dispositivo.
  - CHANGELOG, notas de Play y propuesta de ficha.
  - `docs/publicacion.md`, la checklist con el estado de cada punto.
  - `docs/pasos-manuales.md`, la lista única de lo que tiene que hacer el usuario.

- 2026-12-10:
  - Alertas de Crashlytics completadas (B3) y presupuesto de coste comprobado (B2: 5 €/mes, ya existía).
  - Remote Config v13 con los 5 parámetros nuevos apagados o con sus valores por defecto.
  - AAB 2.4.0 firmado y mapping subido a Crashlytics (obsoleto: el #81 cambia la app; subir a Play el generado después).
  - Nivel de API 36 y páginas de 16 KB comprobados (#73).
  - Arreglada la compilación en Android Studio (#72).
  - Dependabot: #64 fusionado; #71 y #63 en espera hasta después de publicar.

## Pendiente del usuario
Lista completa y ordenada en `docs/pasos-manuales.md`.
- **Stripe (para desplegar el bloque E):**
  1. Cuenta en modo test con Connect activado.
  2. Dos endpoints de webhook que apunten a `https://europe-west1-zerohaus-2a865.cloudfunctions.net/stripe_webhook`, con la API `2026-10-28.endive`:
     - Plataforma: `payment_intent.succeeded`, `payment_intent.payment_failed`, `charge.dispute.created` y `charge.dispute.closed`.
     - Connect: `account.updated`.
  3. Sustituir los valores provisionales (`pendiente`) de los secretos con `firebase functions:secrets:set STRIPE_SECRET_KEY` (sk_test_…), `STRIPE_WEBHOOK_SECRET` y `STRIPE_WEBHOOK_SECRET_CONNECT` (whsec_… de cada endpoint).
  4. `STRIPE_PUBLISHABLE_KEY=pk_test_…` en `local.properties` (vacía para el AAB de Play).
  5. Los 4 parámetros de pago y `certificados_habilitados` en Remote Config, con los valores de `remoteconfig.template.json`. Mientras no existan, los pagos y los certificados están apagados.
- **Revisión legal** de `docs/legal-borrador/` (los 11 `[PENDIENTE]` de `LEEME.md`). La 2.4.0 se publica con los pagos y los certificados apagados; activarlos (Remote Config) exige antes esta revisión y desplegar las páginas revisadas.
- **Datos legales, a confirmar:** responsable y email ya están (#68); confirmar si la LSSI (art. 10) exige además NIF y domicilio.
- **Prueba de Gemini en la UE:** pedir unos consejos de IA en la app, para comprobar en los logs que responde `eu` o `europe-west3` y no `global`.
- **Decisiones legales:**
  - Plazo de conservación de los pagos cerrados, que se guardan seudonimizados (§4 del plan).
  - Si se le revierte la transferencia al profesional cuando hay un contracargo después de liberar.
- Play Console: declarar el estado de operador (DSA) y enviar a revisión los cambios de Seguridad de los datos con la próxima versión.
- Revisar en Seguridad de los datos si declarar «Número de teléfono» (los perfiles de profesional lo guardan) y añadir «datos de pago (Stripe)».
- Decisión A5 (revisor del código de Opus). Se usa Sonnet en esfuerzo alto.

## Siguiente paso
1. Cuando estén los secretos de Stripe, desplegar los pagos:
   1. Índices.
   2. Reglas.
   3. Functions de pagos.

   Después, una prueba con una tarjeta de prueba.
2. Publicar la 2.4.0:
   1. El usuario genera y firma el AAB (versionCode 8), porque tiene la clave de firma.
   2. Prueba en un dispositivo con sesión iniciada: leer y escribir cada modelo de Firestore con R8 (chat, informe e historial, reseña, notificaciones, ajustes, suscripción, perfil de profesional y vivienda), denunciar y bloquear y gráficas por vivienda; pagos y certificados solo con su interruptor en `true` durante la prueba.
   3. Subida a prueba interna o cerrada.
   4. Tras publicar, App Check (B4).
