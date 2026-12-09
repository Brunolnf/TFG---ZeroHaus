# Ficha de Google Play — ZeroHaus 2.3

Copia cada bloque en su campo de Play Console (Presencia en Google Play → Ficha principal).

---

## Nombre de la app (máx. 30 caracteres)

```
ZeroHaus
```

## Descripción breve (máx. 80 caracteres)

```
Etiqueta energética de tu casa, cómo ahorrar y profesionales que te ayudan.
```

## Descripción completa (máx. 4000 caracteres)

```
ZeroHaus te ayuda a entender cuánta energía gasta tu vivienda, qué mejoras te ahorran más dinero y quién puede hacerlas. Gratis para propietarios.

🏠 TU INFORME ENERGÉTICO EN 2 MINUTOS
Describe tu vivienda (superficie, año, provincia, ventanas, aislamiento, calefacción, agua caliente, fotovoltaica, ocupantes…) y obtén:
  ▸ Etiqueta energética de la A a la G por kWh/m²·año
  ▸ Consumo, emisiones de CO₂ y coste anual estimados
  ▸ Las mejoras que más ahorran, con su ahorro en euros al año
El cálculo se basa en el Código Técnico de la Edificación (zonas climáticas del CTE DB-HE) y en los coeficientes oficiales del RITE, y la etiqueta se calcula, como la del certificado, con la energía primaria no renovable.

🧾 TU FACTURA DE LA LUZ CON IA
Haz una foto o sube el PDF de tu factura: ZeroHaus lee el consumo, el importe y la potencia contratada y calcula el coste y los ahorros con el precio que pagas de verdad. La factura no se guarda.

🔮 SIMULADOR «¿QUÉ PASA SI…?»
Marca varias mejoras (aerotermia, aislamiento, ventanas, placas solares…) y mira al instante tu nueva etiqueta, el ahorro anual, la inversión orientativa, la deducción del IRPF por obras de eficiencia energética y en cuántos años la recuperas.

🗺️ PLAN DE REFORMA POR ETAPAS
ZeroHaus ordena las mejoras empezando por la que antes se amortiza, con la etiqueta que alcanzas en cada paso. Compártelo en PDF.

✨ CONSEJOS PERSONALIZADOS CON IA
Recibe recomendaciones adaptadas a tu vivienda y a tu zona: qué hacer primero, trucos que no cuestan nada y ayudas públicas disponibles. Sin enviar tus datos personales.

📊 HISTORIAL Y GRÁFICAS
Guarda tus informes, compáralos y sigue la evolución de tu consumo. Exporta cualquier informe en PDF.

🔍 PROFESIONALES CERCA DE TI
Busca técnicos certificadores y empresas de reformas por especialidad, valoración y cercanía, también en el mapa.

💬 CONTACTO DIRECTO Y GRATIS
Chatea con el profesional (con fotos y archivos) o llámale, sin intermediarios. Envíale tu informe en un toque. Al tocar el aviso de un mensaje se abre la conversación.

⭐ VALORACIONES REALES
Solo puede valorar quien ha hablado de verdad con el profesional.

👷 PARA PROFESIONALES
Crea tu perfil, recibe clientes y consulta tus estadísticas: visitas, contactos y tu posición en el directorio de tu ciudad. Con los planes Verificado o Destacado ganas visibilidad y confianza.

🌍 14 IDIOMAS
Español, English, Català, Euskara, Galego, Português, Français, Deutsch, Italiano, العربية, 中文, Română, Nederlands y Polski.

🔒 PRIVACIDAD Y SEGURIDAD
  ▸ Verificación del correo con código
  ▸ Comunicaciones cifradas (solo HTTPS)
  ▸ Solo tú accedes a tus viviendas e informes
  ▸ Borra tu cuenta y todos tus datos desde la app
  ▸ No vendemos tus datos

⚙️ A TU MEDIDA
Modo claro y oscuro, unidades de energía (kWh, MJ, kcal) y moneda (EUR, USD, GBP), y notificaciones push o por email configurables.

Los informes son estimaciones orientativas y no sustituyen al certificado de eficiencia energética oficial.
```

## Categoría

**Casa y hogar** (House & Home)

## Etiquetas (hasta 5)

```
eficiencia energética
ahorro energético
hogar
reformas
sostenibilidad
```

## Datos de contacto

- **Email**: el de soporte de la app (se introduce en Play Console; no se versiona aquí)
- **Sitio web**: https://github.com/Brunolnf/TFG---ZeroHaus
- **Teléfono**: vacío (opcional)

## URL de la política de privacidad

```
https://zerohaus-2a865.web.app/privacidad
```

(Requiere desplegar Firebase Hosting: `firebase deploy --only hosting`.)

---

## PROPUESTA para la 2.4.0 (pendiente de tu OK; la ficha de arriba es la publicada con la 2.3)

No hay ninguna función de la ficha actual que haya desaparecido. Faltan las nuevas (denunciar y bloquear, certificados verificados, gráficas por vivienda). Los pagos con retención no se mencionan: están apagados. Cambios, bloque a bloque de la descripción completa:

**1. Sustituir «📊 HISTORIAL Y GRÁFICAS» por:**

```
📊 HISTORIAL Y GRÁFICAS POR VIVIENDA
Guarda tus informes, compáralos y sigue la evolución del consumo de cada vivienda. Exporta cualquier informe en PDF.
```

**2. Sustituir «⭐ VALORACIONES REALES» por:**

```
⭐ VALORACIONES REALES Y UN ENTORNO SEGURO
Solo puede valorar quien ha hablado de verdad con el profesional. Puedes denunciar o bloquear a cualquier usuario desde el chat o su perfil, y denunciar una reseña; el equipo de ZeroHaus revisa cada denuncia.
```

**3. Sustituir «👷 PARA PROFESIONALES» por:**

```
👷 PARA PROFESIONALES
Crea tu perfil, recibe clientes y consulta tus estadísticas: visitas, contactos y tu posición en el directorio de tu ciudad. Sube tus certificados: tras la revisión de ZeroHaus aparecerá en tu perfil un distintivo con el tipo, la entidad y la caducidad. Con los planes Verificado o Destacado ganas visibilidad y confianza.
```

**4. En «🔒 PRIVACIDAD Y SEGURIDAD», añadir una línea:**

```
  ▸ Denuncia y bloqueo de usuarios; los certificados se borran tras su revisión
```

**5. Nombre del archivo y título:** cambiar «ZeroHaus 2.3» por «ZeroHaus 2.4» al publicar. La descripción breve, la categoría y las etiquetas siguen igual.

**6. Capturas y gráfico de funciones:** añadir una captura del botón de denunciar/bloquear y otra del distintivo de certificado en un perfil, y sustituir la de gráficas por la del selector de vivienda (se hacen con la build final, en el móvil).
