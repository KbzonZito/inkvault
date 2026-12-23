# Inkvault — Hoja de ruta

> Estado: **v1.0.0-rc.2**, Fases 0–15, 17, 21 y 22–30 listas (salvo lo marcado ⏳) · Creado: 2026-12-15 · Siguiente: dos semanas de uso con la rc.2 y luego la **1.0.0** (ver "Criterios")
> Pizarra infinita nativa para Android con S Pen, estilo "a mano", que guarda directo en la bóveda de Obsidian como `.excalidraw.md` y abre los dibujos hechos en escritorio.

Niveles de pensamiento (esfuerzo sugerido para Claude):
🟢 mecánico (bajo) · 🟡 decisiones locales (medio) · 🟠 diseño con consecuencias (alto) · 🔴 difícil de revertir (máximo + modo plan)

## Decisiones tomadas

| Tema | Decisión |
| --- | --- |
| Plataforma | Android nativo: Kotlin 2.5 + Jetpack Compose (BOM 2026.12) + Material 3, Navigation 3, DataStore, AGP 9.5 / Gradle 9.6. Sin WebView. |
| Dispositivos objetivo | Galaxy Tab S9 (horizontal) y S24 Ultra, ambos con S Pen. minSdk 29 (lo pide el render de baja latencia), target 36, compile 37.1 (lo exige Material 3 1.5). |
| Formato | `.excalidraw.md` compatible con el plugin Excalidraw de Obsidian. Se **abren y editan** los dibujos de escritorio. Lo que la app no sabe editar se conserva intacto. |
| Bóveda | Obsidian Sync guarda la bóveda en una carpeta local del teléfono. La app pide esa carpeta una vez (Storage Access Framework) y lee/escribe ahí. |
| Modelo | Repo público GPL-3.0, APK firmado en GitHub Releases por tags. **Decidido el 2026-12-18: completamente gratis, solo en GitHub, con donaciones voluntarias.** Sin versión Pro, sin Play, sin funciones bloqueadas. |
| Firma | La misma clave de Bookloft: `~/.config/biblioteca/release.p12`, alias `biblioteca`. Se reutiliza `setup-signing.sh` con el repo nuevo como argumento (la clave ya existe, solo sube los secretos). |
| Nombre | **Inkvault** (2026-12-15). appId `dev.martinvergara.pizarra`, fijo aunque cambie el nombre. La versión de desarrollo es `…pizarra.debug` ("Inkvault Dev") y convive con la instalada. |
| Idiomas | Inglés (por defecto) y español. Idioma por app (Android 13+) y selector dentro de Ajustes. |
| Tema | Claro, oscuro y "seguir al sistema"; tinta y papel a elección, o la tinta del fondo de pantalla (rediseño Tinta, 2026-12-23). |
| Pruebas | Primero en los emuladores del Mac ("Telefono" y "Tablet", ya creados para Bookloft), luego APK local en tus equipos. Commits locales → tú confirmas → push/release. |

## Cómo está verificado el formato `.excalidraw.md`

Leído del código del plugin (`zsviczian/obsidian-excalidraw-plugin`, diciembre 2026):

```
---

excalidraw-plugin: parsed
tags: [excalidraw]

---
==⚠  Switch to EXCALIDRAW VIEW in the MORE OPTIONS menu of this document. ⚠== …

# Excalidraw Data

## Text Elements
Hola mundo ^aB3dE5gH

## Embedded Files
f1a2b3c4: [[imagen.png]]

%%
## Drawing
```compressed-json
N4KAkARALgngDgUwgLgAQQQwM…   (LZString.compressToBase64, trozos de 256 caracteres separados por línea en blanco)
```
%%
```

- El plugin lee tanto ` ```compressed-json ` como ` ```json ` (sin comprimir). Escribiremos comprimido por defecto, como el plugin, con opción "JSON legible" en Ajustes.
- Los textos de `## Text Elements` **mandan sobre el JSON**: si cambiamos un texto hay que actualizar también su bloque ` ^id` (ids de 8 caracteres), o vuelve el texto viejo.
- Los elementos borrados (`isDeleted: true`), `## Element Links`, `## Embedded Files`, el resto del frontmatter y cualquier texto de la nota se conservan tal cual.
- 🔬 Falta verificar contra archivos reales: los campos por elemento (`seed`, `versionNonce`, `roundness`, `pressures`, `boundElements`, bindings de flechas, `fontFamily`). Se resuelve en la Fase 2 con dibujos tuyos de escritorio y el código de `restoreElements` de Excalidraw.

## Arquitectura

```
app/
  ui/          Compose: galería, editor, ajustes, tema, i18n
  canvas/      entrada (MotionEvent), cámara (pan/zoom), herramientas, selección, deshacer
  render/      dibujo "a mano": port de rough.js (formas) y perfect-freehand (trazos), texto, caché
  scene/       modelo de elementos + JSON original conservado
  excalidraw/  lector/escritor .excalidraw.md, LZString, SVG/PNG
  vault/       carpeta de Obsidian (SAF), índice Room, miniaturas, conflictos
```

Claves técnicas:

1. **Trazo en vivo con Jetpack Ink** (`androidx.ink` 1.0 estable): `InProgressStrokesView` ya usa front-buffered rendering de `androidx.graphics` por debajo, así que el trazo sale pegado a la punta del lápiz. Presión, inclinación y orientación vienen del `MotionEvent`.
2. **Trazo terminado igual que en Obsidian**: Excalidraw dibuja los `freedraw` con perfect-freehand y las formas con rough.js usando el `seed` de cada elemento. Portamos ambos a Kotlin para que el dibujo se vea **idéntico** en la app y en Obsidian. Riesgo: que el trazo de Ink (en vivo) y el definitivo se vean distintos al soltar el lápiz; se prueba en la Fase 1 (plan B: dibujar también los trazos terminados con Ink y aceptar una diferencia leve en Obsidian).
3. **Nada se pierde**: cada elemento guarda su `JsonObject` original; al guardar solo se sobrescriben los campos que tocamos. Los tipos que no soportemos (frames, embeds, iframes, etc.) se dibujan como marcador y no se pueden editar, pero se mueven y se guardan sin cambios. Las imágenes de `## Embedded Files` se buscan en la bóveda y se muestran.
4. **Entrada**: lápiz dibuja, dedos mueven/hacen zoom (rechazo de palma = ignorar dedos mientras el lápiz está cerca o tocando, y `ACTION_CANCEL` con `FLAG_CANCELED`). Opción "solo el lápiz dibuja" activa por defecto. Botón del S Pen (`BUTTON_STYLUS_PRIMARY`): mantener = borrador o lazo (configurable). Hover: cursor con vista previa del grosor y color.
5. **Guardado**: autoguardado con retardo y al salir. Antes de escribir se compara la fecha de modificación: si Obsidian Sync cambió el archivo mientras tanto, se ofrece recargar o guardar una copia.
6. **Rendimiento**: rutas precalculadas por elemento (cacheadas por `version`), y si hace falta, mosaicos en caché para lienzos grandes.

## Diseño (tus preferencias)

- **Una mano**: en el teléfono todo abajo. Barra de herramientas flotante abajo, deshacer/rehacer al lado, propiedades en una hoja inferior. Nada importante arriba.
- **Tablet en horizontal**: barra vertical en el borde de la mano que **no** sostiene el lápiz (Ajustes → "Escribo con la mano derecha/izquierda").
- **Galería**: cuadrícula de miniaturas de la carpeta de la bóveda, búsqueda abajo, botón "Nuevo" grande abajo a la derecha (o izquierda para zurdos).
- **Limpia**: el lienzo ocupa toda la pantalla; la interfaz se atenúa mientras dibujas y vuelve al levantar el lápiz.
- **Animaciones**: transición compartida miniatura → editor, la barra se transforma al cambiar de herramienta, resortes en paneles, "atrás predictivo", vibración sutil al cambiar de herramienta.
- **Personalizable**: tema y color, posición y orden de la barra, lápices favoritos (color + grosor + estilo), paleta propia, grosor y "nivel de mano alzada" (roughness) por defecto, fuente por defecto, cuadrícula, lienzo oscuro.

## Probar en el Mac

```bash
scripts/dev.sh          # versión de desarrollo en el emulador "Telefono" (o el equipo conectado)
scripts/dev.sh Tablet   # en el emulador "Tablet"
scripts/build-apk.sh    # APK firmado de prueba en builds/, se instala encima de la app
scripts/release.sh X.Y.Z
```

## Fases

| Fase | Contenido | Nivel | Estado |
| --- | --- | --- | --- |
| 0 | **Base**: proyecto Gradle (Kotlin, Compose, M3, catálogo de versiones), tema claro/oscuro/sistema + color dinámico, i18n EN/ES, navegación galería ↔ editor ↔ ajustes (vacíos), firma con la clave de Bookloft, repo en GitHub, CI (tests + APK firmado + release por tags), scripts `apk` / `release`, CHANGELOG ES/EN, licencia | 🟡 | ✅ |
| 1 | **Lienzo y lápiz (prueba técnica)**: entrada lápiz/dedo/palma, Ink en vivo con transformación de cámara, pan/zoom infinito, port de perfect-freehand, comparar trazo en vivo vs. definitivo, medir latencia en tu S24/Tab S9, botón del S Pen | 🔴 | ✅ Rechazo de palma por proximidad del lápiz y FLAG_CANCELED. ⏳ Medir latencia en tu S24/Tab S9 |
| 2 | **Formato Excalidraw**: modelo de escena con JSON original, LZString, lector/escritor `.excalidraw.md` (comprimido y legible, Text Elements, Embedded Files), tests de ida y vuelta con tus dibujos reales | 🔴 | ✅ Tests de ida y vuelta con un dibujo de muestra generado con las librerías reales. ⏳ Probar con tus dibujos de escritorio |
| 3 | **Dibujo "a mano"**: port de rough.js con `seed` (rectángulo, elipse, rombo, línea, flecha con puntas, rellenos, trazo discontinuo/punteado, esquinas redondeadas), texto con Excalifont/Virgil, imágenes de la bóveda, tests de paridad contra rough.js en Node. Meta: abrir un dibujo de escritorio y que se vea igual | 🟠 | ✅ Paridad exacta con rough.js y perfect-freehand (tests) |
| 4 | **Herramientas de edición**: seleccionar, mover, escalar, rotar, lazo, borrador, formas, flechas (unidas a formas), texto, propiedades, deshacer/rehacer, duplicar, copiar/pegar, orden adelante/atrás | 🟠 | ✅ Copiar/pegar en formato de Excalidraw |
| 5 | **Bóveda y galería**: elegir carpeta, galería con miniaturas, crear/renombrar/mover/borrar (a la papelera de Obsidian `.trash`), autoguardado, conflictos con Obsidian Sync, recientes, abrir desde "compartir" | 🟠 | ✅ Abrir `.excalidraw.md` desde otras apps. ⏳ Mover entre carpetas, recientes |
| 6 | **Pulido y personalización**: diseño para una mano y para tablet, mano dominante, lápices favoritos, animaciones, atrás predictivo, vibración, primera apertura guiada | 🟡 | ✅ Lápices favoritos |
| 7 | **Exportar y extras**: SVG/PNG, compartir, exportar automático junto al `.md` (como el plugin), reconocer formas al dejar el lápiz quieto, cuadrícula con imán, borrador parcial | 🟡 | ✅ SVG/PNG, compartir, SVG automático al guardar, reconocer formas, imán a la cuadrícula, borrador parcial |
| 8 | ~~**Pro y propinas**~~ | — | Descartada el 2026-12-18: la app es gratis y todo queda incluido. Las donaciones pasan a la Fase 21 |
| 9 | ~~**Publicación en Play**~~ | — | Descartada el 2026-12-18: solo GitHub (y quizás IzzyOnDroid, que toma el APK de GitHub) |

Cada fase termina con un APK de prueba instalable y una entrada en el CHANGELOG. Fases 1 y 2 se hacen en modo plan.

## Camino a la 1.0

Decidido el 2026-12-18: la app queda **solo en GitHub, completamente gratis y con donaciones voluntarias**. Esto cambia el plan así:

- **Sin Pro ni Play**: las Fases 8 y 9 se descartan. Nada se bloquea, y no hace falta Play Billing ni la ficha de Play.
- **Sin permisos**: hoy la app no pide ninguno, ni siquiera internet. Es su mejor argumento de privacidad y se mantiene en la 1.0: nada de analíticas, de buscar actualizaciones desde la app ni de enviar informes de errores por red. Las actualizaciones llegan por Obtainium y los errores se reportan a mano en GitHub (ver Fase 21).
- **La 1.0 es una promesa de estabilidad**: tus dibujos no se pierden ni se dañan, y el formato sigue compatible con el plugin. Por eso la seguridad de los datos (Fase 17) entra antes de la 1.0, y las funciones grandes que no son del flujo principal quedan para la 1.1 en adelante.

### Ruta recomendada

| Versión | Fase | Por qué antes de la 1.0 |
| --- | --- | --- |
| v0.5 | 14 · Captura rápida e integración con Obsidian | Abrir rápido un lienzo y llevar el dibujo a una nota es el uso diario |
| v0.6 | 15 · Herramientas de edición que faltan | Agrupar, bloquear, imágenes y enlaces a notas aparecen en dibujos del plugin; hoy se respetan pero no se pueden crear |
| v0.7 | 17 · Rendimiento y seguridad de los datos | Historial, recuperación tras un cierre y modo seguro: lo mínimo para llamarla 1.0 |
| v0.8 | 21 · Preparar la 1.0 | Documentación, licencias, donaciones, errores, accesibilidad, pruebas en tus equipos |
| 1.0.0-rc.1, rc.2… | — | Versiones candidatas: dos semanas de uso diario en tu Tab S9 y S24 sin cierres ni pérdidas |
| **1.0.0** | — | Cuando se cumplan los criterios de abajo |

Después de la 1.0, cada fase es una versión 1.x y los arreglos van en 1.0.x:

| Versión | Fase |
| --- | --- |
| 1.2 | 18 · Tablet con teclado y ratón (los atajos básicos que ya existen siguen en la 1.0) |
| 1.3 | 19 · Biblioteca, plantillas y fondos |
| 1.4 | 20 · Presentar y exportar |
| 1.x | 28–30 · Mejoras tras el rediseño (ver "Mejoras posibles") |
| Por decidir | 16 · Escritura a mano → texto. ML Kit necesita internet para bajar el modelo y es software cerrado de Google. Rompe "sin permisos" y no lo acepta IzzyOnDroid. Ver "Pendiente de decidir" |

Si prefieres llegar antes a la 1.0, la Fase 15 puede bajar a la 1.1, salvo las imágenes. Si prefieres una 1.0 más completa, la Fase 18 puede subir antes de la 21.

### Criterios para publicar la 1.0

- [ ] Ningún error conocido que pierda o dañe dibujos.
- [ ] Los dibujos del plugin abren, se editan y se guardan sin perder nada: tests con archivos del plugin, de excalidraw.com y de tu bóveda.
- [x] Historial de versiones y recuperación tras un cierre funcionando (Fase 17).
- [ ] Todo lo marcado ⏳ está resuelto o movido a propósito a una 1.x.
- [ ] Probado en tu Tab S9 y tu S24 Ultra: latencia, rechazo de palma, botón del S Pen, sin línea recta al levantar el lápiz, arranque en menos de 500 ms.
- [ ] | 1.0.0-rc.2 | 22–30 | Rediseño Tinta y sus mejoras. Las dos semanas de prueba empiezan de nuevo aquí |
| 1.0.0-rc.1, rc.2… | — | Versiones candidatas: dos con las versiones candidatas sin cierres.
- [ ] Una actualización desde la v0.1.0 hasta la 1.0 conserva ajustes, favoritos y dibujos.
- [x] README, guía de uso, privacidad, licencias dentro de la app y donaciones listas (Fase 21).
- [ ] Accesibilidad revisada: TalkBack, contraste en claro, oscuro y lienzo oscuro, letra al 200 %.

## Siguientes fases (v0.3 en adelante)

Planeado el 2026-12-16, después de la v0.2.0. Orden recomendado: 10 → 11 → 12 → 13 → 14 → … → 20. El 2026-12-17 se añadieron las fases 11–13 con tus mejoras y las anteriores 11–17 pasaron a ser 14–20. Cada fase es una versión menor (0.3, 0.4…) y se puede reordenar.

| Fase | Contenido | Nivel | Estado |
| --- | --- | --- | --- |
| 10 | **Pendientes y pulido**: lo marcado ⏳ arriba, galería más útil, detalles visuales | 🟡 | ✅ v0.3.0. ⏳ Latencia en tus equipos, contraste del lienzo oscuro, tus dibujos |
| 11 | **Tus dibujos de Obsidian y arreglos de uso**: archivos `.md` del plugin, herramientas que se recuerdan, ventanas que se cierran solas, puntos de las formas siempre usables, selección con el dedo y por contacto, imán al redimensionar, trazo sin destello | 🟠 | ✅ v0.4.0. ⏳ Confirmar en tu S Pen que ya no aparece la línea recta al levantar el lápiz; probar con los `.md` de tu bóveda |
| 12 | **Diagramas**: texto en formas fácil de usar, etiquetas en flechas, uniones de flechas más claras, crear la forma siguiente con un toque, flechas en codo, guías para alinear | 🔴 | ✅ v0.4.0, con alinear y repartir y reconocimiento de polígonos |
| 13 | **Rendimiento y comodidad**: arranque y galería más rápidos, lienzo más fluido, detalles para el S Pen | 🟡 | ✅ v0.4.0. ⏳ Medir el arranque en tu Tab S9 |
| 14 | **Captura rápida con el S Pen**: abrir Inkvault desde la pantalla bloqueada, mosaico y accesos directos, compartir hacia la app, insertar en una nota | 🟠 | ✅ 1.0.0-rc.1: mosaico, widget, accesos directos, nota desde la pantalla de bloqueo (`CREATE_NOTE`), compartir imágenes y texto, insertar imagen o foto, copiar `![[…]]` y abrir en Obsidian, nombre desde el primer texto. ⏳ Probar la nota de bloqueo en tu S24 |
| 15 | **Más herramientas de edición**: agrupar, bloquear, voltear, líneas de varios puntos, colores libres, imágenes, enlaces a notas | 🟠 | ✅ 1.0.0-rc.1: agrupar, bloquear, voltear, selector de color libre con recientes, imágenes, enlaces a notas y webs, curva de presión. Líneas de varios puntos pasan a la 1.1 |
| 16 | **Escritura a mano → texto**: convertir trazos en texto y buscar dentro de los dibujos | 🟠 | |
| 17 | **Rendimiento y seguridad de los datos**: dibujos grandes fluidos, historial de versiones, recuperación tras un cierre inesperado | 🔴 | ✅ 1.0.0-rc.1: historial local (al abrir y cada 10 min, 30 copias, 200 MB), diario de cambios sin guardar con recuperación (también dibujos nuevos), deshacer al reabrir, modo solo lectura para formatos nuevos, aviso de acceso perdido a la bóveda |
| 18 | **Tablet con teclado y ratón**: atajos, trackpad, DeX y ventanas, minimapa y zoom | 🟡 | |
| 19 | **Biblioteca, plantillas y fondos** compatibles con el plugin | 🟡 | |
| 20 | **Presentar y exportar**: marcos, modo presentación, puntero láser, PDF | 🟡 | |
| 21 | **Preparar la 1.0**: estabilidad, documentación, licencias, donaciones, distribución, accesibilidad, pruebas en tus equipos | 🟠 | ✅ 1.0.0-rc.1: informe local de cierres con aviso en GitHub, licencias, ayuda de gestos, tarjeta de apoyo, exportar ajustes, README, PRIVACY, CONTRIBUTING, plantillas de issues, FUNDING, metadatos fastlane, `mapping.txt` y pre-releases en CI. ⏳ Revisión de accesibilidad y pruebas en tus equipos |

### Fase 10 — Pendientes y pulido (🟡)

- ✅ **Galería**: mover dibujos entre carpetas (selector con carpeta nueva), filtros por carpeta abajo, fijar favoritos, ordenar por recientes, nombre o antiguos. "Recientes arriba" queda cubierto por el orden por defecto (editados hace poco).
- ✅ **Transición compartida** miniatura → editor y de vuelta.
- ✅ **Borrador parcial**: los trozos conservan la punta afinada.
- ✅ **Arreglos visuales**: tarjeta de bienvenida sobre el estado vacío; panel de propiedades al cambiar de herramienta.
- 🟡 **Accesibilidad**: ✅ herramientas y colores con nombre y estado para TalkBack, ✅ descripción del lienzo por número de elementos, ✅ texto grande revisado en galería y Ajustes; ⏳ contraste del lienzo oscuro.
- ⏳ **Medir la latencia**: la versión de desarrollo muestra arriba del lienzo, y en Logcat (`InkvaultLatency`), cuánto tardan las muestras del lápiz en llegar a la app (promedio y p95). Falta medir en tu S24 Ultra y tu Tab S9 y ajustar si hace falta.
- ⏳ **Probar con tus dibujos de escritorio** (necesito 2–3 archivos `.excalidraw.md`).

### Fase 11 — Tus dibujos de Obsidian y arreglos de uso (🟠)

Decidido el 2026-12-17: buscar dibujos en toda la bóveda, crear los nuevos igual que el plugin, el dedo selecciona con un toque y esto va antes que los diagramas.

- **Dibujos `.md` del plugin** (hoy la app solo ve `.excalidraw.md`, y tus dibujos de Obsidian no aparecen):
  - un `.md` es un dibujo si su encabezado (frontmatter) tiene `excalidraw-plugin`. Se lee solo el comienzo de cada archivo;
  - se revisa toda la bóveda, saltando `.obsidian`, `.trash` y las carpetas que empiezan con punto;
  - el resultado se guarda en caché por fecha de modificación, para no volver a leer lo que no cambió. La primera revisión de una bóveda grande muestra el avance;
  - los dibujos nuevos siguen la configuración del plugin en `.obsidian/plugins/obsidian-excalidraw-plugin/data.json`: carpeta, prefijo y formato de fecha del nombre, terminación `.md` o `.excalidraw.md`, y compresión. Si no hay configuración, se usa `.md` en la carpeta elegida en Ajustes;
  - renombrar, duplicar y mover conservan la terminación de cada archivo;
  - los filtros de carpeta de la galería pasan a mostrar las carpetas de la bóveda que tienen dibujos;
  - tests con archivos reales del plugin: frontmatter con etiquetas y alias, texto antes del dibujo, `.md` normales que no son dibujos.
- **Herramientas que se recuerdan**: la herramienta activa y las opciones de cada una (color, grosor y tipo del lápiz, modo del borrador, forma elegida, puntas de flecha, fuente) se guardan para todos los dibujos y siguen igual al abrir otro dibujo o la app.
- **Ventanas de herramientas**: tocar fuera las cierra, con el dedo o el lápiz, y ese toque no dibuja nada.
- **Colores dentro del panel**: los círculos de color no deben salirse del borde interno. Que se repartan en filas según el ancho.
- **Puntos de una forma siempre usables**: al crear una forma quedan sus puntos de tamaño y rotación. Tocarlos con cualquier herramienta (lápiz, formas, flecha) cambia la forma en vez de crear otra. Tocar fuera la deselecciona y sigue la herramienta activa.
- **Imán al cambiar el tamaño**: con el imán activo, las esquinas y los extremos de líneas y flechas también se ajustan a la cuadrícula, y la rotación salta de 15 en 15 grados.
- **Seleccionar con el dedo sin la herramienta de selección**: un toque selecciona; arrastrar algo seleccionado lo mueve y sus puntos se pueden usar; arrastrar en vacío mueve el lienzo y dos dedos hacen zoom. Con la herramienta de selección activa, solo el lápiz selecciona y el dedo mueve el lienzo.
- **Selección por contacto**: en las opciones de la herramienta de selección, elegir entre
  - lazo que encierra por completo (como ahora);
  - lazo que toma todo lo que toca;
  - pincel: se selecciona lo que el lápiz va tocando.
- **Trazo a mano**:
  - quitar la línea recta que aparece un instante entre el comienzo y el final del trazo al soltar el lápiz;
  - revisar que el trazo en vivo y el guardado coincidan en grosor y afinado de las puntas;
  - ajustar el suavizado y la presión con trazos reales en tu Tab S9.

### Fase 12 — Diagramas (🔴, modo plan)

- **Texto en formas, fácil de encontrar** (hoy solo funciona tocando la forma con la herramienta de texto):
  - doble toque en una forma, con el dedo o el lápiz y con cualquier herramienta, para escribir dentro;
  - botón "Texto" en la barra de la selección;
  - con teclado físico, empezar a escribir con una forma seleccionada escribe dentro de ella;
  - el texto se centra y se ajusta al ancho, y la forma crece si no cabe.
- **Etiquetas en flechas**: doble toque en una flecha para escribir sobre ella (`containerId` en flechas, como Excalidraw).
- **Uniones más claras**:
  - al acercar el extremo de una flecha a una forma, la forma se resalta y se ve dónde se va a unir;
  - unir al borde o apuntar al centro, como Excalidraw;
  - las flechas unidas siguen a la forma al moverla, cambiarle el tamaño o rotarla;
  - soltar una flecha unida la despega.
- **Crear la forma siguiente con un toque**: al seleccionar una forma aparecen flechitas en sus cuatro lados. Tocar una crea una copia de la forma a ese lado, unida con una flecha, lista para escribir. Así un diagrama de flujo se arma rápido.
- **Flechas**:
  - flechas en codo (`elbowed`) que se reacomodan solas al mover las formas;
  - flechas con puntos intermedios y curvas;
  - cambiar las puntas rápido desde la barra de la selección.
- **Guías al mover**: líneas que aparecen al alinear con los bordes y centros de otras formas, y al dejar el mismo espacio entre ellas.
- **Alinear y distribuir** la selección (izquierda, centro, derecha, arriba, medio, abajo; repartir en horizontal o vertical). Viene de la antigua Fase 12.
- **Reconocer más formas**: un polígono cerrado dibujado a mano (por ejemplo, un triángulo) se convierte en una línea cerrada limpia.

### Fase 13 — Rendimiento y comodidad (🟡)

Propuestas para elegir:

- **Arranque más rápido**: Baseline Profiles y R8 en modo completo. Meta: abrir en menos de 500 ms en la Tab S9.
- **Galería**: miniaturas generadas en segundo plano y guardadas en disco, y revisión de la bóveda en paralelo.
- **Lienzo**: guardar en una imagen lo que no cambia y redibujar solo lo que cambió, para que mover y hacer zoom sea fluido con muchos elementos (prepara la Fase 17).
- **S Pen**:
  - doble pulsación del botón para deshacer, configurable;
  - el borrador muestra su tamaño al pasar el lápiz por encima.
- **Borrador con lazo**: rodear trazos para borrarlos.
- **Indicador de guardado**: un punto discreto que muestra que el dibujo está guardado en la bóveda.
- **Recientes de verdad**: lista de los últimos dibujos abiertos, no solo editados.

### Fase 14 — Captura rápida con el S Pen (🟠)

- **App de notas del sistema (Android 14+)**: declarar el rol de notas (`android.app.role.NOTES`, `ACTION_CREATE_NOTE`). Así, al sacar el lápiz o al pulsar su botón con la pantalla bloqueada, se abre un lienzo nuevo encima del bloqueo, y lo dibujado se guarda en la bóveda. Por privacidad, desde la pantalla bloqueada no se muestra la galería.
  - ⚠️ En Samsung, sacar el S Pen abre Air Command y no este rol. Hay que probar qué se puede asignar en tus equipos. Plan B: acceso directo en Air Command a "Nuevo dibujo".
- **Mosaico de Ajustes rápidos** "Nuevo dibujo" y **accesos directos** de la app (mantener el ícono): nuevo dibujo, último dibujo, dibujos fijados.
- **Widget** con los últimos dibujos y un botón "Nuevo" (Glance, Material 3).
- **Recibir desde otras apps**:
  - compartir una imagen o captura crea un dibujo con la imagen para anotarla encima;
  - compartir texto crea un elemento de texto.
- **Insertar en una nota**: botón "Copiar enlace" que pone `![[Dibujo.excalidraw]]` en el portapapeles para pegarlo en Obsidian, y "Abrir en Obsidian" (`obsidian://open?vault=…&file=…`).
- **Nombre del dibujo**: al primer guardado, sugerir uno a partir del primer texto escrito, en vez de solo la fecha.

### Fase 15 — Más herramientas de edición (🟠)

- **Agrupar / desagrupar**: `groupIds`, igual que Excalidraw. Un toque selecciona el grupo y un doble toque entra en él.
- **Bloquear elementos**: `locked`; el elemento no se mueve ni se borra hasta desbloquearlo.
- **Voltear** en horizontal o vertical. (Alinear y distribuir pasaron a la Fase 12.)
- **Líneas de varios puntos**: tocar para añadir puntos y doble toque para terminar, curvas suaves (`roundness` en líneas). (Las flechas de varios puntos y en codo pasaron a la Fase 12.)
- **Colores**:
  - selector libre (rueda HSV + hexadecimal);
  - cuentagotas para tomar un color del dibujo;
  - paleta propia guardada en Ajustes;
  - colores recientes.
- **Insertar imagen** desde la galería o la cámara. Se guarda en la carpeta de adjuntos de la bóveda y se enlaza en `## Embedded Files`, como hace el plugin.
- **Enlaces en elementos** (campo `link`):
  - ver el ícono de enlace en el lienzo;
  - tocarlo abre la nota en Obsidian o la URL;
  - añadir un enlace a una nota de la bóveda con un buscador.
- **Texto**:
  - ajustar el texto a un ancho fijo;
  - redimensionar texto cambiando el tamaño de letra.
- **Presión**: curva de presión configurable (suave, normal, firme) y grosor mínimo, porque el S Pen tiene 4096 niveles.

### Fase 16 — Escritura a mano → texto (🟠)

- **Reconocimiento en el teléfono**, sin enviar nada a internet, con ML Kit Digital Ink Recognition en inglés y español:
  - seleccionas trazos y eliges "Convertir en texto";
  - el texto queda en el mismo lugar, color y tamaño aproximado;
  - se puede deshacer.
- **Escritura directa en cajas de texto**: Android 14+ convierte la escritura a mano en texto en los campos de texto, con `handwritingDelegate` en el editor de texto.
- **Buscar dentro de los dibujos** desde la galería: indexar los `## Text Elements` de cada archivo (Room) y, si se activa, el texto reconocido de los trazos.
- ⚠️ ML Kit descarga el modelo de cada idioma una vez (unos 20 MB) desde los servidores de Google. El reconocimiento funciona sin conexión, pero la descarga inicial sí la necesita. Va desactivado por defecto y se explica en Ajustes.

### Fase 17 — Rendimiento y seguridad de los datos (🔴, modo plan)

- **Dibujos grandes**:
  - prueba de carga con 5.000 elementos y 200 imágenes;
  - mosaicos en caché por nivel de zoom;
  - dibujo simplificado mientras se mueve el lienzo;
  - ignorar lo que está fuera de la pantalla, con un índice espacial.
  - Meta: 60 fps al mover y hacer zoom en la Tab S9.
- **Historial de versiones local**: copias automáticas en la app (no en la bóveda) cada cierto tiempo y al cerrar, con una lista para ver y restaurar una versión. Complementa el historial de Obsidian Sync.
- **Recuperación tras un cierre inesperado**: diario de cambios local que se reaplica al volver a abrir el dibujo.
- **Deshacer que sobrevive** a cerrar y abrir el dibujo, durante la misma sesión.
- **Compatibilidad**:
  - tests contra los archivos de ejemplo del plugin y de excalidraw.com;
  - aviso si un archivo viene de una versión del formato más nueva que la conocida, abriéndolo en modo seguro.
- **Archivos pesados**: guardado incremental en segundo plano y aviso si la carpeta de la bóveda dejó de tener permiso (SAF revocado).

### Fase 18 — Tablet con teclado y ratón (🟡)

- **Atajos de teclado** (Book Cover Keyboard de la Tab S9), los mismos de Excalidraw:
  - V, P, R, O, D, A, L, T, E para las herramientas;
  - Ctrl+Z, Ctrl+Y, Ctrl+C, Ctrl+V, Ctrl+D, Supr, Ctrl+A;
  - Ctrl+G para agrupar;
  - flechas para mover, Shift para mover más;
  - hoja de atajos con Ctrl+/.
- **Ratón y trackpad**:
  - la rueda desplaza y Ctrl+rueda hace zoom;
  - pellizco en el trackpad;
  - clic derecho abre un menú contextual;
  - cursor según la herramienta.
- **DeX, ventanas libres, pantalla dividida y plegables**: que el diseño se adapte a cualquier tamaño, mantener el dibujo al cambiar de tamaño, y arrastrar y soltar imágenes y texto desde otras apps.
- **Navegación**:
  - indicador de zoom con toque para volver al 100%;
  - minimapa opcional en una esquina;
  - doble toque con dos dedos para ajustar el dibujo a la pantalla;
  - rotar el lienzo con dos dedos (opcional).

### Fase 19 — Biblioteca, plantillas y fondos (🟡)

- **Biblioteca de Excalidraw** (`.excalidrawlib`):
  - importar archivos y abrir enlaces de libraries.excalidraw.com;
  - usar la misma librería que el plugin si está en la bóveda;
  - panel con búsqueda para arrastrar formas;
  - guardar la selección como elemento de biblioteca.
- **Plantillas de dibujo**: usar la carpeta de plantillas del plugin (`Excalidraw/Template.excalidraw`) y algunas incluidas (mapa mental, Kanban, diagrama de flujo, línea de tiempo).
- **Fondos del lienzo**: puntos, cuadrícula, líneas de cuaderno, lisa; y color de fondo por dibujo (`viewBackgroundColor`, que el plugin respeta).
- **Estilos guardados**: guardar el estilo de un elemento (colores, trazo, relleno, fuente) y aplicarlo a otros, como "copiar estilo / pegar estilo".

### Fase 20 — Presentar y exportar (🟡)

- **Marcos (frames)**: crearlos, nombrarlos y mover su contenido con ellos. Hoy se muestran como marcador.
- **Modo presentación**: los marcos son diapositivas, a pantalla completa. Se avanza con un deslizamiento o con el botón del S Pen (el gesto Air Actions "siguiente" llega como tecla multimedia).
- **Puntero láser** que se desvanece, para presentar o para explicar en una videollamada.
- **Exportar**:
  - PDF con una página por marco o del dibujo completo;
  - PNG con fondo transparente, escala 1×/2×/3× y solo la selección;
  - copiar como imagen al portapapeles.
- **Anotar PDFs**: importar páginas de un PDF como imágenes, como hace el plugin con `![[archivo.pdf#page=3]]`, para escribir encima con el lápiz. Es grande; quizás va en una fase propia.

### Fase 21 — Preparar la 1.0 (🟠)

Lo que hace falta para publicar una 1.0 gratis en GitHub, aparte de las funciones.

**1. Errores y estabilidad, sin internet**
- **Registro de cierres local**: si la app se cierra por un error, guarda el detalle en un archivo de la app. Contiene la versión, el modelo del equipo, la versión de Android y el error; nunca el contenido de los dibujos ni rutas de la bóveda.
- Al volver a abrir, un aviso discreto ofrece "Reportar en GitHub". Copia el informe al portapapeles y abre en el navegador la página de nuevo issue, con una plantilla. Tú ves todo antes de enviarlo. No necesita el permiso de internet porque lo abre el navegador.
- En Ajustes → Acerca de: "Copiar información de diagnóstico", para pegarla en un issue.
- El archivo `mapping.txt` de R8 se sube junto al APK en cada release, para poder leer los errores ofuscados.
- Solo en la versión de desarrollo: StrictMode y LeakCanary para encontrar fugas de memoria y trabajo en el hilo principal.
- **Tests**:
  - tests de interfaz (Compose) de los flujos críticos: crear, dibujar, guardar, volver a abrir, renombrar, mover, borrar y el conflicto con Obsidian Sync. Se corren en el emulador con `scripts/release.sh` antes de publicar;
  - prueba de actualización: instalar la v0.1.0, crear datos y actualizar hasta la versión nueva;
  - cero avisos de lint.
- **Metas de rendimiento** medidas en la Tab S9: arranque en frío bajo 500 ms, 60 fps al mover y hacer zoom con 5.000 elementos, guardado típico bajo 100 ms.

**2. Validación en tus equipos** (todo lo ⏳ de fases anteriores)
- Latencia del lápiz (la versión de desarrollo la muestra).
- Que no aparezca la línea recta al levantar el lápiz.
- Tus dibujos de escritorio en `.md`.
- Contraste del lienzo oscuro.
- Rechazo de palma y botón del S Pen, incluida la doble pulsación para deshacer.
- Captura rápida de la Fase 14: rol de notas o Air Command.

**3. Documentación**
- **README** renovado, en inglés con resumen en español:
  - capturas en tablet y teléfono, claro y oscuro, y un GIF corto dibujando;
  - funciones y compatibilidad con el plugin (qué se puede editar y qué solo se conserva);
  - instalar con Obtainium (botón que abre Obtainium con el repo ya puesto) o descargando el APK;
  - huella SHA-256 del certificado de firma, para verificar el APK con Obtainium o AppVerifier;
  - preguntas frecuentes, privacidad, cómo apoyar y créditos.
- **Guía de uso en la app**: Ajustes → "Gestos y atajos", con lo que hace cada gesto del dedo y del lápiz, el botón del S Pen y los atajos de teclado. La tarjeta de bienvenida enlaza ahí.
- **PRIVACY.md**: la app no recoge datos, no tiene permiso de internet y solo lee y escribe la carpeta que eliges.
- **CONTRIBUTING.md**: cómo compilar, estilo del código, cómo traducir. Plantillas de issue para errores (con el informe de diagnóstico) y para ideas.

**4. Licencias y créditos dentro de la app**
- Pantalla "Licencias de código abierto" en Acerca de. Las licencias MIT exigen incluir su aviso en la app que se distribuye, no solo en el README:
  - rough.js, perfect-freehand y lz-string (MIT), con su aviso de copyright;
  - fuentes Virgil y Excalifont (OFL-1.1), con el texto de la licencia;
  - AndroidX, Kotlin y Material Kolor (Apache 2.0).
- Cabecera con el origen y la licencia en los archivos portados (`Rough.kt`, `Freehand.kt`, LZString).
- Aviso "No afiliado a Obsidian ni a Excalidraw" en Acerca de, como ya dice el README.
- Revisar rápido que "Inkvault" no choque con otra app conocida de Android. Ya no hace falta revisar Play ni INAPI.

**5. Donaciones, sin presionar**
- Ko-fi ya está en Ajustes → Acerca de. Se añade:
  - `.github/FUNDING.yml`, para que el repo muestre el botón "Sponsor" con Ko-fi y, si los activas, GitHub Sponsors o Liberapay;
  - una línea al final de cada release con el enlace;
  - sección "Apoyar" en el README.
- **Un solo aviso en la app**: después de 30 días de uso y al menos 20 dibujos, una tarjeta en la galería que dice que la app es gratis y que puedes apoyarla. Tiene "Apoyar" y "No mostrar más", y no vuelve a salir nunca. Nunca aparece en el editor ni interrumpe al dibujar.
- Ninguna función depende de donar.

**6. Distribución**
- **GitHub Releases** sigue siendo la fuente única. Las versiones candidatas (`1.0.0-rc.1`) se publican como pre-release. En Obtainium, activa "incluir pre-releases" solo si quieres probarlas.
- `scripts/release.sh` y el CI aceptan versiones `-rc.N`. El CI marca como pre-release los tags con guion. El `versionCode` mantiene el orden: rc.1 < rc.2 < 1.0.0.
- **IzzyOnDroid** (opcional): repositorio de F-Droid que toma el APK directo de las releases de GitHub. Da visibilidad en F-Droid y Droid-ify sin otra tienda. Requiere:
  - descripciones y capturas en `fastlane/metadata/android/` (en inglés y español);
  - no usar librerías cerradas (hoy no hay ninguna).
- Ícono final: adaptativo, con versión monocromática para los íconos temáticos de Android 13+.

**7. Accesibilidad e idiomas**
- Revisión completa con TalkBack de galería, editor, paneles y Ajustes.
- Contraste AA en claro, oscuro y lienzo oscuro.
- Zonas táctiles de 48 dp y letra al 200 %.
- Revisar que todo el texto esté en inglés y español, sin cadenas sueltas, y que se lea bien en ambos.

**8. Pulido final**
- **Estados de error claros**:
  - la carpeta de la bóveda perdió el permiso;
  - un archivo no se puede leer;
  - no queda espacio;
  - un dibujo viene de una versión más nueva del plugin.
- **Respaldo de ajustes**: exportar e importar los ajustes, favoritos y paleta a un archivo en la bóveda, para tenerlos iguales en la tablet y el teléfono.
- Revisión de consistencia visual y de animaciones en todas las pantallas.

### Ideas para más adelante (sin fase)

- **Mermaid → diagrama**: pegar código Mermaid y convertirlo en formas y flechas editables, como "Text to diagram" de Excalidraw.
- **Pinceles extra solo para dibujar libre** (lápiz grafito con inclinación, acuarela). En Obsidian se verían como trazo normal, porque el formato no los admite, así que habría que decidir si vale la pena.
- **Modo de una mano en teléfono**: deslizar desde el borde inferior para cambiar de herramienta sin mirar la barra.
- **Copias de seguridad** de los ajustes (favoritos, paleta, biblioteca) en la bóveda, para tenerlos en ambos dispositivos.
- **Wear OS**: botón en el reloj para crear un dibujo nuevo en el teléfono. Poco valor; solo si sobra tiempo.

### Modelo: gratis con donaciones

Decidido el 2026-12-18: no hay versión Pro. Todas las fases, presentes y futuras, quedan gratis en GitHub. Las donaciones (Ko-fi y, si los activas, GitHub Sponsors o Liberapay) se explican en la Fase 21.

## Rediseño: Tinta (Fases 22–27)

Planeado el 2026-12-23. Las apps habían quedado con el mismo estilo, así que Inkvault pasa a tener uno propio, pensado para escribir y hacer diagramas. Dirección elegida: **Tinta**, con los lápices que asoman de la propuesta "Estuche" y el papel cianotipo de "Plano". La referencia visual son las maquetas "Tinta pulida".

**La idea**: casi todo es papel y un solo color, la tinta que elijas. La barra de abajo es la pieza central: navega en el inicio y, al abrir un dibujo, se convierte en las herramientas.

### Reglas que no cambian

- **El rediseño no toca tus archivos.** La tinta, el papel y la trama son solo de la app. No se escriben en el `.md`, y en Obsidian el dibujo se ve como siempre.
- **No se pierde ninguna función** de la 1.0.0-rc.1. La tabla "Dónde queda cada cosa" es la lista de control.
- Sin permisos nuevos, en inglés y español, con claro, oscuro y sistema, y con lo principal al alcance del pulgar.
- Material 3 sigue debajo (diálogos, hojas, campos, accesibilidad), con los colores, formas y letras de Tinta.

### Lo que cambia respecto a la maqueta

Al comparar la maqueta con el código aparecieron estos ajustes:

| Tema | En la maqueta | En la app |
| --- | --- | --- |
| Botón de volver en el teléfono | Junto a la barra | En la fila de encima, con deshacer, rehacer, centrar y menú. Con volver al lado, los botones quedarían en 36–44 dp. Así miden al menos 44 dp los lápices y 48 dp las herramientas: 349 dp de barra en los 360 disponibles de una pantalla de 384 dp |
| Pantallas de menos de 384 dp | No estaba | 2 lápices en vez de 3 |
| Centrar vista y menú (pegar, imagen, exportar, historial…) | No estaban | Se mantienen, en esa misma fila |
| Flechas | Dentro de Formas | Igual, pero Formas recuerda la última usada y muestra su icono. Se conservan puntas, codo y etiquetas |
| Tipo "Lápiz" | Un tercer tipo | Trazo de grosor uniforme, sin presión. Se guarda como un trazo normal con presión constante, así que en Obsidian se ve igual. No imita grafito |
| Colores de los lápices | Las 6 tintas | La paleta de Excalidraw, los recientes y el selector libre de hoy. La tinta de la interfaz no cambia el color de lo que dibujas |
| Títulos a mano | Patrick Hand | Excalifont, que ya viene en la app y es la letra de tus dibujos |
| Barra en la tablet | Abajo | Abajo por defecto, con la opción "Al costado", que es la vertical de hoy |

### Dónde queda cada cosa

| Hoy | En Tinta |
| --- | --- |
| Botón de ajustes | Pestaña Estilo; al final, "Ajustes" abre bóveda, lápiz, idioma, datos y acerca de |
| Botón de buscar | Pestaña Buscar, con el campo abajo y los resultados encima |
| Botón de ordenar | Tocar otra vez la pestaña Dibujos: orden y vista (destacada, cuadrícula o lista). También en Estilo → Galería |
| Filtros por carpeta | Pestaña Carpetas; tocar una muestra sus dibujos |
| Fijados | Siguen arriba en Dibujos; el primero es el destacado |
| Avisos (cierre, recuperación, bóveda sin acceso, apoyo) y bienvenida | Encima de los dibujos, con el estilo nuevo |
| Mantener pulsado un dibujo | Igual |
| Lápices favoritos | Son los lápices de la barra: los primeros 3 en teléfono y 5 en tablet; el resto, en las opciones. El que está en uso siempre se ve |
| Tocar otra vez la herramienta activa | Igual: abre sus opciones. La misma regla vale ahora para las pestañas |
| Cuadrícula sí/no | Trama: liso, puntos, cuadros o rayas. El imán sigue aparte |
| Colores del fondo de pantalla | Una tinta más: "Del sistema" |

### Fases

| Fase | Contenido | Nivel | Estado |
| --- | --- | --- | --- |
| 22 | **Base**: tintas, papeles, letras y esquinas en el tema; ajustes nuevos y paso desde los actuales | 🟠 | ✅ |
| 23 | **Papel en el lienzo**: papeles y tramas en el editor y en las miniaturas, sin tocar los archivos | 🔴, modo plan | ✅ La latencia frente a la rc.1 se mide en tus equipos ⏳ |
| 24 | **Barra e inicio**: barra flotante, Dibujos, Carpetas y Buscar | 🟠 | ✅ Probado con 0, 1, 4 y 504 dibujos y letra al 160 %. TalkBack ⏳ |
| 25 | **Editor**: lápices en la barra, herramientas, opciones y el paso de una barra a la otra | 🔴, modo plan | ✅ Dibujar durante la animación de entrada, con lápiz real ⏳ |
| 26 | **Estilo**: pantalla de personalización con conjuntos y vista previa | 🟡 | ✅ Exportar en un equipo e importar en otro ⏳ |
| 27 | **Fluidez y cierre**: rendimiento, accesibilidad, arranque, widget y documentación | 🟠 | ✅ salvo mediciones en la Tab S9 y el S24, letra al 200 %, TalkBack y capturas del README ⏳ |

### Fase 22 — Base (🟠)

- `ui/theme/Ink.kt` y `Paper.kt`: 6 tintas y 6 papeles (Blanco, Hueso y Niebla de día; Noche, Cianotipo y Pizarra de noche), cada tinta con su tono claro y oscuro.
- `Theme.kt`: el esquema de Material se arma con la tinta y el papel en vez de MaterialKolor. "Del sistema" toma el color principal del fondo de pantalla. Se conserva el fundido al cambiar.
- Letras: Hanken Grotesk para la interfaz y Excalifont para los títulos a mano. Hay que **descargar Hanken Grotesk** (OFL-1.1) y sumarla a la pantalla de licencias.
- Esquinas: rectas, suaves o redondas, para hojas, tarjetas y botones. La barra siempre es redonda.
- Ajustes nuevos: tinta, papel de día, papel de noche, trama, títulos, esquinas, vista de la galería, nombres en la barra y posición en tablet.
- Paso desde la rc.1: el acento elegido pasa a la tinta más cercana, "sin cuadrícula" pasa a Liso y se respetan tema, mano y tema del lienzo. Quien usaba colores del fondo de pantalla empieza en Azul noche.
- **Listo cuando**: un test confirma 4.5:1 en textos y tintas en las 36 combinaciones, y otro, que los ajustes de la rc.1 pasan bien. Los valores de la maqueta ya cumplen: el más bajo es 4.8:1, violeta sobre cianotipo.

### Fase 23 — Papel en el lienzo (🔴, modo plan)

- El papel se ve solo si el dibujo tiene el fondo blanco de fábrica. Si le pusiste otro color en Obsidian, se respeta.
- El color sale de un solo lugar (`SceneRenderer.background`), para que lienzo, etiquetas de flechas, puntas huecas y borrador parcial coincidan.
- En los papeles de noche se mantiene la inversión de colores de Excalidraw. El naranja sobre cianotipo queda en 2.8:1, así que se aclara un poco solo en pantalla los colores que bajen de 3:1.
- Tramas dibujadas con el zoom, en el mismo paso de 20 que usa el imán. Cuadros y rayas se dibujan con líneas, no punto por punto.
- Miniaturas con fondo transparente (salvo los dibujos con fondo propio): el papel lo pone la tarjeta, y cambiar de papel no obliga a rehacerlas. Solo se rehacen entre día y noche.
- Exportar PNG y SVG sigue igual, con el fondo del archivo.
- **Listo cuando**: un test abre, cambia de papel, guarda y comprueba que el archivo no cambió; la latencia del lápiz es la misma que en la rc.1.

### Fase 24 — Barra e inicio (🟠)

- `ui/dock/InkDock.kt`: barra flotante con 4 pestañas y "+" aparte. La activa crece hasta mostrar su nombre y la gota de tinta se estira de una a otra. Se invierte para zurdos.
- La gota se dibuja en la fase de dibujo, sin volver a medir la pantalla en cada cuadro.
- `HomeScreen` reúne las pestañas y recuerda el desplazamiento de cada una. Atrás vuelve a Dibujos antes de salir.
- Dibujos en tres vistas. Carpetas con hojas apiladas; las carpetas anidadas muestran de cuál vienen. Buscar por nombre y carpeta, con los recientes antes de escribir.
- `GalleryScreen.kt` se divide: sus 606 líneas mezclan lista, avisos y diálogos.
- **Listo cuando**: está todo lo de "Dónde queda cada cosa", y funciona con 0, 1 y 500 dibujos, letra al 200 % y TalkBack.

### Fase 25 — Editor (🔴, modo plan)

- **Primero una prueba corta** del paso de barra a barra: `sharedBounds`, que ya se usa de la miniatura al editor. Cada pantalla conserva su barra y el gesto de atrás la acompaña. Plan B si no queda fluido: una sola barra por encima de la navegación.
- Lápices que asoman y suben al elegirlos, con su color. Mantener pulsado uno lo cambia o lo reordena.
- `PenPreset` suma el tipo Lápiz sin perder los favoritos guardados. `ToolMemory` sigue recordando la última herramienta.
- `PropertiesPanel` con la muestra del trazo, colores, grosor y tipo primero; el resto (relleno, trazo, rugosidad, letra, puntas), debajo.
- Barra de selección, texto, menú, historial y diálogos con el estilo nuevo.
- La nota rápida abre directo con la barra de herramientas, sin inicio detrás.
- Se mantiene que la interfaz se atenúe al dibujar.
- **Listo cuando**: cada opción de la rc.1 se alcanza con los mismos toques o menos, y dibujar durante la animación de entrada no pierde trazos.

### Fase 26 — Estilo (🟡)

- Conjuntos: Clásico, Cuaderno, Cianotipo y Pizarra, más **"Guardar el mío"** para conservar tus combinaciones.
- Tinta, papel de día y de noche, tema, trama, títulos, esquinas, galería, barra y mano. Todo se aplica al instante; la propia pantalla es la vista previa.
- En tablet, dos columnas.
- Exportar e importar ajustes incluye el estilo, para tener lo mismo en la Tab S9 y el S24.
- **Listo cuando**: exportar en un equipo e importar en otro deja la app igual.

### Fase 27 — Fluidez y cierre (🟠)

- Medir en la Tab S9 y el S24 los cambios de pestaña, abrir y cerrar un dibujo, y desplazar la galería. Meta: menos del 1 % de cuadros tarde a 120 Hz, y arranque bajo 500 ms.
- Un solo juego de resortes y duraciones para toda la app. Con las animaciones del sistema apagadas, todo cambia sin movimiento.
- Perfil de arranque actualizado con las pantallas nuevas.
- Arranque con el color de tu papel (Android 12+), widget e ícono acordes.
- TalkBack, contraste y letra al 200 % en los cuatro conjuntos.
- README, capturas, ayuda de gestos y CHANGELOG en inglés y español.

### Cómo se prueba

El trabajo va en la rama `tinta`. La versión de desarrollo ("Inkvault Dev") se instala junto a la rc.1, así las dos semanas de prueba de la 1.0 siguen sin interrupciones. Conviene conectarla a una carpeta de prueba hasta terminar la Fase 23. Cada fase termina con un APK de prueba.

### Versión

Cambiado el 2026-12-23: Tinta y sus mejoras salen en la **1.0.0-rc.2**, y la **1.0.0** ya lleva ese aspecto. La idea anterior era dejarlo para la 1.1, pero quien instale una 1.1 de prueba no podría pasar luego a la 1.0.0. Las dos semanas de prueba empiezan de nuevo con la rc.2. Las Fases 18, 19 y 20 siguen después de la 1.0.

### Lo que salió al implementarlo

- **La galería no se actualizaba al volver de un dibujo.** La lógica es la misma que en la rc.1, así que conviene llevar el arreglo a la 1.0 (`DrawingStore.changes` + `refreshIfChanged`).
- Abrir un dibujo esperaba a escribir el historial, los recientes y el widget. Ahora eso va después de mostrarlo.
- "Centrar" dejaba parte del dibujo detrás de la barra. Ahora encuadra en el espacio libre.
- El papel se comprobó con archivos guardados en papel de noche: el fondo sigue siendo `#ffffff`. El lápiz guarda presión constante de 0.5.
- **Fluidez en el emulador**, abrir y cerrar un dibujo 4 veces, 3 pasadas: rc.1 con 36–45 % de cuadros tarde y mediana de 42–48 ms; Tinta con 30–33 % y 38–40 ms. Sirve para comparar, no como medida real: la meta del 1 % se comprueba en tus equipos.
- La primera vuelta al inicio todavía da un tirón (ver Fase 28).

## Mejoras de Tinta

Encontradas al implementar y probar Tinta (2026-12-23), e implementadas para la 1.0.0-rc.2. Falta probarlas con el S Pen en tus equipos ⏳.

### Fase 28 — Pulir Tinta (🟡) ✅

- **Volver al inicio sin tirón**: el inicio se vuelve a componer entero al cerrar un dibujo. Hecho: la lista, los accesos directos y los avisos se actualizan cuando termina la animación. En el emulador, la misma prueba de abrir y cerrar pasó de 30–33 % de cuadros tarde a un 2 % (en otro momento, así que es orientativo).
- **Resaltador en papel de noche**: el amarillo se ve marrón por la inversión de colores de Excalidraw. Aclararlo solo en pantalla, como ya se hace con los trazos que se pierden.
- **Ajustes: la bóveda más a mano**: la pantalla abre desde abajo, pensada para una mano, y la bóveda queda arriba del todo. Llevarla al final o darle su propia fila en Estilo.
- **Lápices de 48 dp en el teléfono**: hoy miden 44 dp de ancho para que quepan tres. Probar con 48 dp en pantallas desde 400 dp.
- **Colores en una sola fila en el teléfono**: hoy quedan 7 y 2. Una fila que se desplaza deja el panel más bajo y tapa menos dibujo.
- **Arrastrar los lápices para ordenarlos**, además del menú, y ponerles nombre a los conjuntos guardados.
- **Ocultar la barra al bajar por la galería** y mostrarla al subir. Opcional, en Estilo.

### Fase 29 — Encontrar y organizar (🟠) ✅

- **Buscar dentro de los dibujos**: el `.md` ya trae el texto en "Text Elements", así que se puede encontrar un diagrama por lo que dice, no solo por su nombre. Es la mejora con más valor de la lista. Necesita un índice local para no releer la bóveda.
- **Etiquetas de Obsidian**: leer las `tags` del encabezado y filtrar por ellas.
- **Seleccionar varios dibujos** para moverlos, fijarlos, compartirlos o borrarlos juntos.
- **Deshacer al borrar o mover**, con un aviso breve abajo, en vez de preguntar antes.
- **Pellizcar la galería** para cambiar el tamaño de las hojas, y deslizar entre pestañas.
- **Papel por carpeta**: "Diagramas" en cianotipo y "Clases" en rayas. Se guarda en la app, no en los archivos.

### Fase 30 — Dibujar mejor (🟠) ✅

- **Ajuste rápido del lápiz**: deslizar hacia arriba sobre el lápiz en uso para cambiar el grosor, sin abrir el panel.
- **Juegos de lápices**: uno para apuntes y otro para diagramas, y cambiar entre ellos manteniendo pulsado un lápiz o desde su panel. Se descartó deslizar a los lados sobre los lápices: choca con arrastrarlos para ordenarlos.
- **Vista al pasar el S Pen por encima**: un punto con el color y grosor del lápiz antes de tocar.
- **Compartir con tu papel**: opción al exportar PNG para incluir el papel y la trama. Por defecto sigue el fondo del archivo.
- **Regla o guía recta**: en las opciones del lápiz, o con Mayús. Se alinea cerca de 0, 45 y 90 grados. Se descartó mantener un dedo apoyado: la palma al escribir podía convertir la letra en líneas.

### Ajustes a fases que ya existían

- **Fase 19**: los fondos de puntos, cuadros, rayas y liso ya están como trama. Queda el color de fondo por dibujo (`viewBackgroundColor`).
- **Fase 18**: los atajos de herramientas pueden sumar 1–5 para elegir lápiz.
- **Ideas para más adelante → copias de ajustes en la bóveda**: ahora vale más, porque llevaría el estilo y los lápices de la Tab S9 al S24 sin exportar a mano.

### Lo que salió al implementarlas

- **Insertar una imagen en un dibujo que ya estaba en la bóveda no guardaba el archivo.** La carpeta se calculaba desde el almacenamiento del equipo y no desde la bóveda. También pasaba en la rc.1. Corregido y comprobado en el emulador.

## Riesgos

| Riesgo | Mitigación |
| --- | --- |
| El trazo en vivo (Ink) y el definitivo (perfect-freehand) no calzan | Prueba en la Fase 1 antes de construir encima; plan B descrito arriba |
| El esquema de Excalidraw cambia con versiones del plugin | JSON original conservado; tests con archivos reales; campos desconocidos nunca se borran |
| Obsidian Sync escribe el archivo mientras lo editas | Comparar fecha antes de guardar; ofrecer recargar o copia |
| Licencias de fuentes | Excalifont y Virgil son OFL-1.1: se pueden incluir con su licencia |
| El rediseño altera un dibujo o cambia cómo se ve en Obsidian | El papel y la trama nunca se escriben en el archivo; test de ida y vuelta en la Fase 23 |
| El paso de una barra a la otra no va fluido sobre el lienzo | Prueba corta al empezar la Fase 25, con plan B |
| Carpetas grandes lentas por SAF | Índice en Room y miniaturas en caché; solo se lee la carpeta elegida |

## Pendiente de decidir

- **Alcance de la 1.0**: la ruta recomendada es 14 → 15 → 17 → 21. Alternativas: bajar la 15 a la 1.1 (salvo imágenes) para llegar antes, o subir la 18 (teclado y ratón) para una 1.0 más completa.
- **IzzyOnDroid**: ¿publicar también ahí? Toma el APK de GitHub, así que no hay otra tienda que mantener.
- **GitHub Sponsors o Liberapay**: si quieres, actívalos en tu cuenta; Ko-fi ya está. Activar Sponsors lo tienes que hacer tú en GitHub.
- **Escritura → texto (Fase 16)**: ML Kit necesitaría el permiso de internet y es software cerrado de Google, lo que choca con "sin permisos" y con IzzyOnDroid. Opciones:
  - dejarla fuera;
  - hacerla en una variante aparte del APK;
  - limitarla a la escritura a mano del sistema en las cajas de texto (Android 14+), que no necesita permisos.
- **Captura desde la pantalla bloqueada (Fase 14)**: probar en tus equipos si Samsung deja asignar el rol de notas o si hay que usar Air Command.
- **Tus dibujos de escritorio**: cuando la Fase 11 lea los `.md` del plugin, probar con los de tu bóveda. Para los tests, 2–3 archivos con formas, flechas, texto, trazos e imagen.
