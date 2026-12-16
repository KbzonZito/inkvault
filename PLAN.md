# Inkvault — Hoja de ruta

> Estado: **v0.1.0**, Fases 0–7 listas (salvo lo marcado ⏳) · Creado: 2026-12-15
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
| Modelo | Igual que Bookloft: repo público GPL-3.0, APK firmado en GitHub Releases por tags, gratis + Pro/propinas, Play más adelante. |
| Firma | La misma clave de Bookloft: `~/.config/biblioteca/release.p12`, alias `biblioteca`. Se reutiliza `setup-signing.sh` con el repo nuevo como argumento (la clave ya existe, solo sube los secretos). |
| Nombre | **Inkvault** (2026-12-15). appId `dev.martinvergara.pizarra`, fijo aunque cambie el nombre. La versión de desarrollo es `…pizarra.debug` ("Inkvault Dev") y convive con la instalada. |
| Idiomas | Inglés (por defecto) y español. Idioma por app (Android 13+) y selector dentro de Ajustes. |
| Tema | Claro, oscuro y "seguir al sistema"; color dinámico (Material You) o un color semilla a elección. |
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
| 4 | **Herramientas de edición**: seleccionar, mover, escalar, rotar, lazo, borrador, formas, flechas (unidas a formas), texto, propiedades, deshacer/rehacer, duplicar, copiar/pegar, orden adelante/atrás | 🟠 | ✅ ⏳ Copiar/pegar entre dibujos |
| 5 | **Bóveda y galería**: elegir carpeta, galería con miniaturas, crear/renombrar/mover/borrar (a la papelera de Obsidian `.trash`), autoguardado, conflictos con Obsidian Sync, recientes, abrir desde "compartir" | 🟠 | ✅ Abrir `.excalidraw.md` desde otras apps. ⏳ Mover entre carpetas, recientes |
| 6 | **Pulido y personalización**: diseño para una mano y para tablet, mano dominante, lápices favoritos, animaciones, atrás predictivo, vibración, primera apertura guiada | 🟡 | ✅ ⏳ Lápices favoritos (hay lápiz y resaltador con estilo propio) |
| 7 | **Exportar y extras**: SVG/PNG, compartir, exportar automático junto al `.md` (como el plugin), reconocer formas al dejar el lápiz quieto, cuadrícula con imán, borrador parcial | 🟡 | ✅ SVG/PNG, compartir, SVG automático al guardar. ⏳ Reconocer formas, imán a la cuadrícula, borrador parcial |
| 8 | **Pro y propinas**: como Bookloft (Ko-fi en la versión de GitHub, Play Billing después); definir qué es Pro | 🟠 | Más adelante |
| 9 | **Publicación en Play** (si la quieres ahí) | 🟡 | Más adelante |

Cada fase termina con un APK de prueba instalable y una entrada en el CHANGELOG. Fases 1 y 2 se hacen en modo plan.

## Riesgos

| Riesgo | Mitigación |
| --- | --- |
| El trazo en vivo (Ink) y el definitivo (perfect-freehand) no calzan | Prueba en la Fase 1 antes de construir encima; plan B descrito arriba |
| El esquema de Excalidraw cambia con versiones del plugin | JSON original conservado; tests con archivos reales; campos desconocidos nunca se borran |
| Obsidian Sync escribe el archivo mientras lo editas | Comparar fecha antes de guardar; ofrecer recargar o copia |
| Licencias de fuentes | Excalifont y Virgil son OFL-1.1: se pueden incluir con su licencia |
| Carpetas grandes lentas por SAF | Índice en Room y miniaturas en caché; solo se lee la carpeta elegida |

## Pendiente de decidir

- Revisar **Inkvault** en Play e INAPI antes de publicar en Play.
- **Qué es Pro** (Fase 8).
- Necesito **2–3 dibujos `.excalidraw.md` de escritorio** con formas, flechas, texto, trazos e imagen para los tests de la Fase 2. Dime en qué carpeta de tu bóveda están.
