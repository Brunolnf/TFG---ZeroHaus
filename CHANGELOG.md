# Changelog

Todos los cambios relevantes de ZeroHaus. El formato sigue [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y el proyecto usa [versionado semántico](https://semver.org/lang/es/).

## [Sin publicar]

## [2.4.0] — (sin fecha) · versionCode 8

El versionCode es el 8 y no el 7 porque en octubre se generó un AAB 2.3.1 con el 7 que puede estar subido a Play.

### Añadido
- **Denunciar y bloquear**: desde el chat y el perfil del profesional se puede denunciar o bloquear a otro usuario, y desde la reseña, denunciarla. Quien está bloqueado no puede escribir a quien lo bloquea. El administrador ve y resuelve las denuncias en su panel y recibe un aviso por correo. Las reseñas no se bloquean: para eso está «Denunciar reseña». Al borrar una cuenta se borran también las denuncias que ha recibido.
- **Certificados profesionales verificados (desactivados por defecto)**: quedan ocultos mientras el interruptor `certificados_habilitados` de Remote Config esté apagado, que es su valor por defecto, igual que los pagos; se activarán tras la revisión legal de los textos. El profesional sube un certificado (PDF o imagen, hasta 10 MB), la IA lo lee y propone, y siempre decide el administrador. El perfil público muestra solo el tipo, la entidad y la caducidad, con un distintivo. El archivo se borra en cuanto se decide. La lectura usa Gemini solo en servidores de la UE (`eu` y `europe-west3`).
- **Pago con retención con Stripe Connect (modo test y desactivado por defecto)**: el cliente paga a la plataforma, el dinero queda retenido y se libera al profesional al confirmar el trabajo o al vencer el plazo, con disputa y reembolso si hay problema. Solo funciona en modo test (el servidor rechaza las claves que no lo son) y queda oculto mientras el interruptor `pagos_habilitados` de Remote Config esté apagado, que es su valor por defecto. Comisión, plazo de liberación e importe máximo se configuran en Remote Config y los aplica el servidor. Con el interruptor apagado no se abre dinero nuevo, pero lo que está en curso se puede terminar. Contracargos: solo avisan al administrador.
- **Gráficas por vivienda**, con selector: con un solo informe de la vivienda no hay evolución, solo su consumo.
- **Restaurar compras** funciona con dos cuentas de ZeroHaus en el mismo móvil: cuenta solo las compras de la cuenta actual y, si ninguna lo es, avisa en vez de quedarse cargando.
- Borradores de textos legales para los pagos y los certificados en `docs/legal-borrador/` (sin publicar, pendientes de revisión legal) y página `/stripe/retorno` en el hosting.

### Corregido
- **Contacto y responsable**: las páginas legales y el botón «Contactar» escribían a `soporte@zerohaus.es`, que no existe, y no nombraban al responsable. Ahora son Bruno Linares y `brulinf9@gmail.com` (el cambio del PR #43 no había llegado a `main`).
- **Borrado de cuenta más robusto**: cancela antes la renovación en Google Play; si Play no responde no se borra y se puede reintentar, y si hay que cancelarla a mano la app lo avisa con el enlace de gestión. Si Storage falla, los archivos pendientes pasan a una cola con reintento diario y aviso al administrador, y ya no quedan perfiles vacíos ni antiguos. Si hay dinero retenido, la cuenta no se borra.
- Al borrar un mensaje con adjunto, el servidor borra también el archivo (lo conserva 30 días si el chat tiene una denuncia pendiente).
- Vivienda e informe se guardan en un lote atómico: reintentar el preestudio ya no deja una vivienda de más. El mensaje y el chat también se escriben en un mismo lote.
- Las respuestas de la IA ya no se cruzan entre informes ni idiomas, y el historial distingue «sin informes» de «no se ha podido cargar». El último informe se pide con `orderBy` y `limit(1)`.
- El aviso de borrar la cuenta con un plan vigente explica que la suscripción se cancela y se pierde el periodo pagado.

### Seguridad
- **Auditoría de seguridad**: ningún hallazgo crítico, alto ni medio abierto.
- **Reglas de Firestore y Storage**: reseñas, chats, mensajes y usuarios con campos y tamaños acotados y sin autovaloración; imágenes de tipos cerrados y ruta de perfil acotada; `mediaUrl` con el id del propio mensaje; los contadores de no leídos no se pueden manipular.
- **Functions**: límites de instancias, tarea diaria sin recorridos completos, límites de uso del correo y de la IA, código de verificación ligado al email, alta de perfiles profesionales controlada, prompt de IA recortado con idiomas de lista cerrada, eventos reentregados que no cuentan doble, y el nombre de la reseña fijado por el servidor.
- **App**: carpeta compartida propia, factura borrada tras leerla, adjuntos solo `https` del bucket de ZeroHaus y acciones de CI fijadas por SHA.
- **Revisión externa** (ChatGPT, verificada: 8 hallazgos confirmados y 1 plausible), cerrada en esta versión: lo descrito arriba sobre la cola de limpieza, los adjuntos, Restaurar compras, las gráficas por vivienda, los lotes atómicos y las respuestas de IA.

### Mejorado
- La hora y la batería se ven sobre el fondo claro en Android 15 y posteriores.
- **Estimación, no certificado**: el aviso se ve en el informe, en lo que se comparte (informe y plan) y en la ficha de Play; los consejos de IA ya no dan por abiertas las ayudas y la versión de «Sobre la app» es la real.
- **Tema**: tarjetas, diálogos y menús sin el tono lila de Material, y texto con un interlineado proporcional al tamaño.
- **Observabilidad**: Crashlytics recibe un identificador seudónimo (SHA-256 del uid, sin datos personales) y la versión en cada fallo; un despliegue completo ya no pisa `precio_electricidad` de Remote Config.
- Las facturas y los consejos de IA prueban primero los servidores de la UE y después `global`.

## [2.3.0] — 2026-10-09 · versionCode 6

### Corregido (diagnóstico de octubre de 2026)
- **Teléfono y email de contacto del profesional**: desde la 2.2 no se guardaban (el botón «Llamar» no salía nunca). «Perfil guardado» solo si se guarda de verdad.
- **Cierre de sesión**: el cierre automático tras 5 min dejaba la app dentro sin usuario; al cerrar sesión seguían llegando los avisos de esa cuenta y la siguiente cuenta veía su último informe.
- **Suscripciones**: cambiar de plan creaba una segunda suscripción y se cobraban las dos (ahora Google Play la sustituye); «Suscripción activada» salía en cada visita.
- **Copias de seguridad**: la función diaria fallaba con 403 y no había ninguna copia; ahora son copias gestionadas de Firestore (diaria 7 días y semanal 4 semanas).
- Preestudio con una vivienda guardada: los cambios no se guardaban en la vivienda (simulador e IA con datos viejos).
- Errores de Firebase en inglés y textos fijos en español, ahora en los 14 idiomas; los avisos del servidor, en el idioma de cada usuario.
- Chat: los errores de envío no se mostraban y el texto se perdía; posibles cierres al llamar desde una tablet o abrir un adjunto sin app.
- Notificaciones: sin límite, «marcar todas como leídas» fallaba con más de 500 y un reintento del servidor las duplicaba.
- Ciudades de los profesionales reconocidas por palabras completas («Villaviciosa de Odón» acababa en Vic), «Mis clientes» sin chats vacíos y zonas climáticas de 8 provincias según la tabla del CTE.
- Ajustes: un cambio sin pulsar «Guardar» se perdía al volver a entrar (la moneda, por ejemplo, volvía a euros), y sin ajustes en el servidor se ponían los de por defecto; ahora cada cambio se guarda en el momento. Al volver de Ajustes o del perfil la app se queda en la pestaña en la que estaba.
- Profesionales: «1 opiniones» (ahora en singular en los 14 idiomas), especialidades repetidas en los perfiles escritos a mano («Calefacción · Biomasa · Calefacción») y la nota sin formato del idioma en el panel y en el mapa («4.67» en vez de «4,7»).

### Seguridad
- Reglas del chat: los adjuntos solo pueden apuntar al Storage de ese chat, los mensajes solo llevan los campos de la app y nadie puede cambiar el nombre con el que le ve el otro; la app ya no crea notificaciones.
- Los avisos de mensajes y valoraciones usan el nombre del perfil, no el que escribe el móvil (se podía firmar como «ZeroHaus Soporte»).
- Fuera el certificate pinning incompleto (podía dejar la app sin conexión) y las comprobaciones de root que lanzaban procesos en el arranque.
- Al borrar la cuenta se avisa al profesional de que Google Play seguirá cobrando su suscripción.
- Auditoría del 14/10/2026: un chat creado con un id como `x|.*` permitía enviar como «foto» o «archivo» un enlace a cualquier web; ahora el id tiene que ser como los de la app.
- Bloquear a un usuario desde el panel lo desactiva en Firebase Auth y cierra sus sesiones (función `bloquear_usuario`); antes solo lo comprobaba el login de la app, y el usuario podía borrar su perfil para quitarse el bloqueo.
- El perfil profesional, que descargan todos los clientes, no admite campos inventados ni enormes (ciudad, especialidades, coordenadas).
- Los consejos con IA, la lectura de facturas y la activación de suscripciones exigen el email verificado, como el resto de datos.
- **Reseñas**: solo se puede valorar a un profesional que te haya contestado por el chat (antes bastaba con abrir un chat con él). Quién ha escrito lo anota el servidor; los chats antiguos se rellenan solos.
- **Adjuntos del chat**: solo fotos y PDF (antes cualquier archivo, también una APK).
- Envío de códigos de verificación con App Check y tope diario de correos de toda la app (300), para que nadie pueda usar la cuenta de correo de ZeroHaus para mandar códigos en masa.
- Las cuentas bloqueadas antes de este cambio se desactivan en Firebase Auth en la revisión diaria.

### Mejorado
- Tocar el aviso de un mensaje abre ese chat; no se avisa del chat abierto y hay un aviso por chat, no uno por mensaje.
- Fotos del chat y de perfil comprimidas antes de subirlas (y con su orientación); el directorio ya no descarga todas las reseñas; el perfil público carga sus datos a la vez.
- Directorio con ubicación aproximada y sin pedir el permiso cada vez.
- La app arranca con una sola pantalla de bienvenida (la del sistema) y el mapa ya no vuelve a descargar los profesionales cada vez que se abre.
- El plan «Destacado + Anuncios» deja de venderse: prometía una campaña de Google Ads que nada gestionaba (quien lo tenga lo conserva).
- FCM pasa al ID de instalación (FID) con el token antiguo de respaldo; preferencias locales sin `EncryptedSharedPreferences` (obsoleto), migradas sin perder ajustes; versiones fijas en el backend.

### Añadido
- **Precio de la luz automático**: la función programada `actualizar_precio_luz_diario` calcula cada mañana el precio medio de la luz con el PVPC oficial de Red Eléctrica (últimos 28 días, con impuesto especial sobre la electricidad e IVA) y lo publica en Remote Config (`precio_electricidad`) si cambia más de medio céntimo. Si la API de Red Eléctrica falla o faltan datos, se mantiene el precio anterior. Con 7 tests nuevos en `functions-tests/`.
- **Factura de la luz con IA**: en el preestudio se puede hacer una foto o subir el PDF de la factura; Gemini lee consumo, días, importe y potencia contratada (función `leer_factura`). El informe calcula el coste y los ahorros con el precio real que paga el usuario y muestra el consumo real frente al estimado, también en el PDF y el texto compartidos y en los consejos de la IA. El archivo no se guarda; cuenta dentro del límite diario de IA.
- **Precios de la energía con Firebase Remote Config** (`precio_electricidad`, `precio_gas`, `precio_biomasa`): se cambian desde la consola sin publicar versión; los valores fuera de rango se ignoran.
- **Deducción del IRPF en el simulador**: al marcar mejoras, estima si darían derecho a la deducción por obras de eficiencia energética en la vivienda habitual (20 % si la demanda de calefacción y refrigeración baja un 7 %; 40 % si la energía primaria no renovable baja un 30 % o la vivienda mejora hasta A o B), su importe con la base máxima (5.000 € o 7.500 €), la inversión neta y la amortización con la deducción. Se muestra hasta el último día de obras con deducción (31/12/2026), que se puede ampliar desde Remote Config (`deduccion_irpf_hasta`) si se vuelve a prorrogar.
- **Plan de reforma por etapas** (en la línea del pasaporte de renovación de la directiva europea de edificios): ordena las mejoras empezando por la que antes se amortiza, cada una sobre cómo queda la vivienda tras la anterior, con la etiqueta que se alcanza en cada paso y desde cuál habría deducción del IRPF. Se comparte en PDF y, para las apps de mensajería, también en texto.
- La lista de viviendas indica cuáles tienen factura de la luz y su precio.
- Tests del backend (`functions-tests/`, 11 con `unittest`): validación de la factura, que el prompt de la IA no lleve datos personales, limpieza de la respuesta de Gemini y que ningún modelo por defecto esté retirado. Se ejecutan en el CI.
- `herramientas/distribuir.ps1`: compila la versión release y la envía a probadores con Firebase App Distribution.
- **Del informe al profesional**: cada mejora que hace un profesional tiene un botón que abre el directorio filtrado por su especialidad.
- **Catálogo único de especialidades**: el profesional las elige de una lista en su perfil y se muestran traducidas en todas las pantallas; el buscador encuentra también por el nombre traducido.
- **Distancias sin GPS**: si el usuario no da permiso de ubicación, el directorio mide desde la capital de la provincia de su vivienda, lo indica y marca las distancias como aproximadas; con un toque se puede usar el GPS.
- **Crashlytics más útil**: cada informe lleva el idioma y el tipo de usuario (sin datos personales) y los fallos del servidor en las Cloud Functions se registran como errores no fatales; las compilaciones de depuración ya no envían fallos.
- **Aviso sin conexión** en toda la app: explica que se ven los datos guardados y que los cambios se enviarán al reconectar.
- El PDF del informe muestra el consumo por m² (kWh/m²·año), que es lo que decide la etiqueta.
- Icono temático de Android 13+ (capa monocroma del icono adaptativo).
- El administrador puede marcar un email como verificado (para la cuenta de prueba de los revisores de Google Play).
- Integración continua con GitHub Actions: tests de la app, compilación, tests de reglas y validación del backend y los textos.
- Dependabot: como mucho un PR mensual por ecosistema (Gradle, Python, npm y GitHub Actions) con todas sus actualizaciones.
- `herramientas/i18n.py` para añadir, cambiar, limpiar y comprobar textos en los 14 idiomas.
- Tests de reglas: 45 con los emuladores de Firestore y Storage (17 nuevos de la auditoría).
- Tests de traducciones (14 idiomas completos, sin textos vacíos, todas las opciones traducidas), especialidades, estadísticas, ubicaciones y formato de números: 46 tests en total.
- Material de la ficha de Google Play versionado (gráficos, logos originales y textos de la 2.2).

### Cambiado
- **Algoritmo energético por usos**: calefacción, ACS, refrigeración y usos eléctricos se calculan por separado y cada factor afecta solo al suyo (la envolvente y el clima a la calefacción, el equipo de ACS al agua caliente, la iluminación y los electrodomésticos a la luz). Los sistemas usan su rendimiento real (caldera de gas 0,92, aerotermia SCOP 3, etc.) y el ACS depende de las personas. La **etiqueta** pasa a calcularse, como el certificado del RD 390/2021, con la energía primaria no renovable de calefacción, refrigeración y ACS por m² (coeficientes RITE), con una ocupación estándar para que no dependa del tamaño; el informe la muestra. Solo afecta a los informes nuevos.
- **La app va más rápida**: el cambio entre pantallas dura 0,2 s en vez de 0,7 s, los números del último informe ya no se animan desde 0 cada vez que se vuelve al inicio y el directorio de profesionales solo se vuelve a filtrar cuando cambian los datos.
- Consejos con IA: `gemini-3.5-flash` (servidor en la UE) con `gemini-3.8-flash` de respaldo; `gemini-2.0-flash` se apagó en junio de 2026 y `gemini-2.5-flash` se apaga el 20/10/2026.
- Las compilaciones de depuración usan App Check con token de depuración (hay que registrarlo en la consola); antes no llevaban App Check y las funciones protegidas las rechazaban.
- **Herramientas de compilación**: AGP 9 (con Kotlin integrado), Kotlin 2.4, Gradle 9.8 y compileSdk 37 (el targetSdk sigue en 36, sin cambios de comportamiento). Librerías al día: Firebase BOM 34.19, Compose BOM 2026.09, Navigation 2.10, Play Billing 9.1, Maps Compose 8.6, core 1.19, security-crypto 1.1.0 estable.
- Las compilaciones de depuración permiten capturas de pantalla; la versión publicada las sigue bloqueando.
- Los números siguen el idioma elegido en la app (no el del sistema) y llevan separador de miles: «12.345,6 kWh» en español, «12,345.6 kWh» en inglés. Las fechas también: los meses salen en el idioma de la app («05 Oct» en inglés aunque el móvil esté en español) y siempre con cifras latinas.
- `AppCadenas` pasa de una `data class` con ~580 parámetros a mapas por idioma: la JVM no admite más de 255 parámetros, por lo que la clase no se podía cargar en tests ni en las vistas previas de Compose. Si a un idioma le falta un texto, se muestra en español.

### Corregido
- El cálculo inflaba la luz y algunos ahorros porque cada factor se multiplicaba sobre todo el consumo: un piso de gas salía con ~8.500 kWh/año de electricidad (la media española ronda los 3.500) y la solar térmica para el ACS «ahorraba» un 45 % de la factura (ahora un 3–15 %, según el sistema que sustituye). Lo destapó la comparación con la factura real.
- La foto de la factura podía cerrar la app por falta de memoria en móviles con poca RAM.
- Borrar usuarios desde el panel de administración, los consejos con IA y el resto de funciones protegidas con App Check fallaban en las compilaciones de depuración («Unauthenticated»).
- El filtro por especialidad dejaba fuera a los profesionales que la habían escrito a mano de otra forma («placas solares» en vez de «Fotovoltaica»).
- El directorio mostraba distancias calculadas desde Madrid cuando no había ubicación real del usuario.
- Ordenar por proximidad sin ninguna ubicación dejaba la lista en un orden arbitrario; ahora se ordena por valoración.
- Los canales de notificación aparecían en español en los ajustes de Android fuera cual fuera el idioma de la app.
- «Usar mi ubicación» no hacía nada si el permiso se había denegado dos veces; ahora abre los ajustes de la app.
- Los nombres largos de vivienda o de mejora se salían de la página en el PDF.
- La verificación del email decía «Sin conexión» ante cualquier error del servidor (por ejemplo, con la función aún sin desplegar); ahora distingue la falta de red de un servicio no disponible, igual que los consejos de IA.
- `gradlew` no tenía permiso de ejecución en el repositorio (fallaba en Linux y macOS).

### Seguridad
- Auditoría de las reglas de Firestore con la skill oficial de Firebase (*security rules auditor*), con un test de emulador por cada ataque:
  - un profesional podía crear su perfil ya con un plan de pago que no caducaba nunca;
  - quien enviaba un mensaje podía editarlo para atribuírselo al otro participante;
  - el dueño de una notificación podía cambiarle el destinatario y colarla en la lista de otro usuario;
  - una reseña editada podía recibir campos arbitrarios y los ajustes no tenían tamaño máximo;
  - en Storage, un participante del chat podía sobrescribir o borrar los archivos que había enviado el otro.

## [2.2.0] — 2026-09-28 · versionCode 5

Incluye también las versiones internas 2.0 y 2.1, que no llegaron a publicarse por separado.

### Añadido
- **Modelo de negocio por suscripción de profesionales** (Verificado / Destacado) con Google Play Billing 8. Para el cliente todo es gratuito.
- **Simulador «¿qué pasa si…?»** en el informe: nueva etiqueta, ahorro anual, inversión orientativa y amortización al combinar mejoras.
- **Consejos personalizados con IA** (Gemini en Vertex AI) desde el servidor, sin enviar datos personales; caché por idioma y límite diario.
- **Estadísticas del profesional**: visitas, chats y llamadas de 30 días, conversión, gráfica de 14 días, posición en el directorio de su ciudad y checklist del perfil.
- **Verificación del email con código de 6 dígitos** (aleatorio, irrepetible, de un solo uso), obligatoria para usar la app.
- **Avisos por email** de mensajes y valoraciones, y notificaciones que respetan los ajustes del usuario en el servidor (tipo, sonido, canal silencioso).
- Suscripciones completas: verificación con la API v2 de Play, confirmación desde el servidor, notificaciones en tiempo real (RTDN), revisión diaria, restaurar compras y enlace para cancelar.
- **Internacionalización completa a 14 idiomas**, incluido árabe (RTL).
- Ajustes ampliados: notificaciones por tipo, seguridad de la cuenta, cambio de contraseña, borrado de cuenta, privacidad y ayuda.
- Chat paginado (50 mensajes y «cargar anteriores»).
- Páginas de privacidad, términos y gestión de datos (Firebase Hosting).
- Tests de las reglas de Firestore con el emulador.

### Cambiado
- **Algoritmo energético rehecho**: etiqueta por kWh/m²·año (ya no depende del tamaño), desglose por fuente de energía con precios reales y factores de emisión oficiales (RITE), y ahorro de cada recomendación recalculado.
- Dependencias: Kotlin 2.2, compileSdk 36, Firebase BOM 34, Compose BOM 2026.03, Navigation 2.9, Lifecycle 2.10, Maps Compose 8.
- El borrado de usuarios del panel de admin lo ejecuta el servidor (Auth, Firestore y Storage completos).
- Solo se puede valorar a un profesional tras haber hablado con él por chat.

### Corregido
- Cambiar cualquier ajuste borraba el token de notificaciones y dejaban de llegar los push.
- La pantalla de suscripción nunca mostraba los precios reales de Google Play y tomaba la fase de prueba gratuita como precio.
- El mapa colocaba a profesionales sin ubicación en puntos inventados; el directorio calculaba distancias desde Madrid sin GPS.
- El panel de admin borraba automáticamente usuarios con nombres «genéricos».
- Una compra de suscripción podía reutilizarse desde otra cuenta.

### Eliminado
- Modo «demo» de compras, flujo antiguo de presupuestos, proyectos y pagos, certificados y el modelo de pago por contacto.

### Seguridad
- Reglas: email verificado obligatorio, reseñas respaldadas por un chat real, reclamar perfiles solo con email verificado, límites de tamaño en los perfiles.
- Rol de administrador por *custom claim*, App Check en las funciones sensibles, *certificate pinning*, preferencias cifradas, `FLAG_SECURE` y detección de manipulación.

## [1.0.0] — 2026-06-06 · versionCode 2

Primera versión en pruebas internas de Google Play.

### Añadido
- Preestudio energético e informe con etiqueta, consumo, emisiones y recomendaciones.
- Directorio de técnicos con mapa, perfiles y valoraciones.
- Chat en tiempo real con imágenes y archivos.
- Flujo de presupuestos y proyectos entre propietario y técnico.
- Panel de administración, Cloud Functions y App Check.
- Modo oscuro, 9 idiomas y unidades configurables.

[Sin publicar]: https://github.com/Brunolnf/TFG---ZeroHaus/compare/v2.3.0...HEAD
[2.3.0]: https://github.com/Brunolnf/TFG---ZeroHaus/compare/v2.2.0...v2.3.0
[2.2.0]: https://github.com/Brunolnf/TFG---ZeroHaus/compare/v1.0.0...v2.2.0
[1.0.0]: https://github.com/Brunolnf/TFG---ZeroHaus/releases/tag/v1.0.0
