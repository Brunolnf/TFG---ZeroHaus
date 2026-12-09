# Publicación de la 2.4.0 — estado real (T-H1)

Estado a 2026-12-09, según `docs/ESTADO.md` y `docs/pasos-manuales.md`.
☑ hecho · ☐ pendiente del usuario · ☐ pendiente de Claude.
Lo que tiene que hacer el usuario está, por orden de prioridad, en [`pasos-manuales.md`](pasos-manuales.md); aquí solo se enlaza.

## 1. Qué significa «app terminada» (plan §1)

| Criterio | Estado | Quién / enlace |
|----------|--------|----------------|
| Las 4 suites en verde en CI (`:app:testDebugUnitTest`, `rules-tests`, `functions-tests`, `i18n.py comprobar`) | ☑ en verde en cada PR fusionado (#47–#67); falta repetirlas sobre `release/2.4.0` | ☐ Claude, antes de fusionar la rama |
| `docs/auditoria.md`: 0 críticos, altos y medios abiertos; cada bajo cerrado o aceptado con motivo | ☑ bloques 0, A, B, C, D e I fusionados; B-07 aceptado con motivo (plan, T-A6) | ☐ Claude: repaso final de la tabla antes de publicar |
| Pago con retención en modo test: 6 escenarios con test y 1 prueba manual con tarjeta de prueba | ☐ los 6 escenarios con test, fusionados (#59); la prueba manual no está hecha porque el bloque E no está desplegado | ☐ usuario: [B1](pasos-manuales.md#b1--stripe-en-modo-test) y [pruebas en el móvil](pasos-manuales.md#k-pruebas-en-el-móvil-antes-de-publicar); después ☐ Claude despliega |
| Certificados: subida → OCR → decisión del administrador → distintivo, con tests de reglas y de functions | ☑ fusionado y desplegado (#66, 2026-12-09); falta probarlo en un móvil | ☐ usuario: [pruebas en el móvil](pasos-manuales.md#k-pruebas-en-el-móvil-antes-de-publicar) |
| Precio de la luz: la función diaria tiene test y un despliegue completo no pisa el valor publicado | ☑ (T-G2, #49 y #41) | — |
| Crashlytics recibe un fallo de prueba de la build release con la traza desofuscada; alertas de Crashlytics y de coste activas | ☐ alertas B2 y B3 sin confirmar; fallo de prueba de la release sin hacer | ☐ usuario: [B2 y B3](pasos-manuales.md#b2--alertas-de-coste); ☐ Claude: fallo de prueba con la release (T-H0) |
| `:app:bundleRelease` con R8 sin errores y arranque comprobado en un dispositivo | ☐ en curso (T-H0, `proguard-rules.pro`) | ☐ Claude (build) y usuario (arranque en el móvil) |
| Checklist de Play (§2 de este documento) completa | ☐ ver abajo | — |
| Versión, `CHANGELOG.md` y notas de la versión al día; páginas legales actualizadas y desplegadas | ☑ versión 2.4.0 (versionCode 8), CHANGELOG y notas de Play escritos (T-H2). ☐ páginas legales: faltan los datos del titular y la revisión de `docs/legal-borrador/` | ☐ usuario: [G](pasos-manuales.md#g-datos-legales-y-revisión-de-los-borradores) |

## 2. Checklist de publicación en Play (plan §5)

- [ ] **AAB firmado con la clave de producción, versión nueva y `mapping.txt` subido a Crashlytics.** ☐ Claude: genera y firma el AAB (versionCode 8) cuando T-H0 esté probado y sube el `mapping.txt`; ☐ usuario: sube el AAB a Play ([C3](pasos-manuales.md#c-play-console)).
- [ ] **Nivel de API objetivo y páginas de 16 KB.** `targetSdk = 36`. ☐ Claude: confirmar en la ayuda oficial de Play el requisito vigente y comprobar la alineación de 16 KB del AAB (plan §4).
- [ ] **Ficha: textos, capturas, icono y gráfico de funciones al día.** Hecha la propuesta en `playstore-assets/textos/1-store-listing.md` (sección «PROPUESTA para la 2.4.0») y las notas de versión en `3-release-notes.md`. ☐ usuario: aprobar y pegar los textos y subir capturas nuevas hechas con la build final ([C3](pasos-manuales.md#c-play-console)).
- [x] **Política de privacidad y página de borrado de cuenta accesibles por URL (200).** `/privacidad`, `/terminos` y `/datos` (gestión y borrado de datos) devuelven 200 (comprobado el 2026-12-09). La privacidad publicada es la de la 2.3 con el cambio de Crashlytics (B8); el titular legal sigue sin completar ([G](pasos-manuales.md#g-datos-legales-y-revisión-de-los-borradores)).
- [ ] **Seguridad de los datos.** Hecho: «IDs de usuario» guardado sin enviar a revisión (B8). ☐ usuario: decidir y declarar «Número de teléfono» y los datos de pago (Stripe, solo si se activan los pagos), y enviar a revisión con esta versión ([J](pasos-manuales.md#j-play-console-estado-de-operador-dsa-y-seguridad-de-los-datos)).
- [ ] **Clasificación de contenido y declaración de anuncios.** ☐ usuario ([C3](pasos-manuales.md#c-play-console)); la app tiene contenido generado por usuarios (chat y reseñas) y el plan «Destacado + Anuncios» ya no se vende.
- [x] **Contenido de usuarios: denunciar y bloquear.** ☑ implementado y desplegado (bloque D, #57). Falta solo probarlo en el móvil ([K](pasos-manuales.md#k-pruebas-en-el-móvil-antes-de-publicar)).
- [ ] **Suscripciones activas, enlace de gestión en la app y RTDN probado.** Hecho: permiso de la cuenta de servicio (B7) y enlace de gestión en la app (T-C4). ☐ usuario: confirmar los 4 productos y la prueba de notificación ([C1 y C2](pasos-manuales.md#c-play-console)).
- [ ] **Cuenta de prueba con email verificado e instrucciones para los revisores.** ☐ usuario: crear la cuenta y marcarla como verificada desde el panel de administrador; ☐ Claude: redactar las instrucciones de acceso.
- [ ] **Prueba cerrada con los testers exigidos, si aplica a la cuenta.** ☐ usuario: comprobar en Play Console si le aplica (12 testers durante 14 días) ([C3](pasos-manuales.md#c-play-console)).
- [ ] **Informe previo al lanzamiento sin fallos.** ☐ usuario: se genera al subir el AAB a una prueba; ☐ Claude: corregir lo que salga.
- [ ] **Orden de despliegue** (§3 de este documento). ☐ Claude: parte hecha (reglas, functions de bloques 0 a I y F, hosting con `/stripe/retorno`); falta lo marcado abajo.
- [x] **`pagos_habilitados` en `false` en la plantilla de producción.** ☑ `remoteconfig.template.json` lo lleva en `false` por defecto. Los 4 parámetros no existen aún en Remote Config y, mientras no existan, los pagos están apagados.

**Resumen:** 3 de 13 puntos hechos (URLs legales, contenido de usuarios y `pagos_habilitados`). Quedan **10 pendientes**: 2 solo de Claude (API y 16 KB, orden de despliegue), 5 solo del usuario (ficha, Seguridad de los datos, clasificación y anuncios, suscripciones y RTDN, prueba cerrada) y 3 compartidos (AAB, cuenta de prueba, informe previo).

## 3. Orden de despliegue y publicación

Los despliegues se hacen desde el worktree `C:\Users\bruli\zerohaus-deploy` (con su venv de Python 3.11). Antes de cada uno, Claude pide permiso expreso; nunca se tocan roles IAM.

1. ☑ Reglas de Firestore y Storage, functions de los bloques 0, A, D, I y F, e índice `mensajes (emisorUid, fecha)`. Desplegado entre el 2026-11-17 y el 2026-12-09.
2. ☐ **Cuando estén los secretos de Stripe reales** ([B1](pasos-manuales.md#b1--stripe-en-modo-test)): índices → reglas → functions de pagos → prueba manual con la tarjeta `4242 4242 4242 4242`. Los pagos siguen apagados en producción.
3. ☐ **Páginas legales:** tras la revisión y los datos del titular ([G](pasos-manuales.md#g-datos-legales-y-revisión-de-los-borradores)), copiar los borradores sobre `public/` y desplegar el hosting. Si no se revisan antes de publicar, se publica sin activar pagos ni certificados nuevos en los textos (los certificados ya están en la app).
4. ☐ **AAB 2.4.0** firmado, con `STRIPE_PUBLISHABLE_KEY` vacía, y `mapping.txt` a Crashlytics.
5. ☐ **Subir a Play:** prueba interna o cerrada, ficha, Seguridad de los datos, estado de operador (DSA), clasificación y cuenta de prueba; después producción.
6. ☐ **Tras publicar:** [B4](pasos-manuales.md#b4--app-check-con-play-integrity) (App Check con Play Integrity; aplicar con más del 95 % de solicitudes verificadas), tag `v2.4.0` y Release en GitHub con el AAB, y fecha en `CHANGELOG.md`.
7. Fuera del alcance (A3): pagos reales. `pagos_habilitados` queda en `false` en producción mientras Stripe esté en modo test.
