# Inkvault — Hoja de ruta

> Estado: **v0.2.0**, Fases 0–7 listas (salvo lo marcado ⏳) · Creado: 2026-12-15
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
| 4 | **Herramientas de edición**: seleccionar, mover, escalar, rotar, lazo, borrador, formas, flechas (unidas a formas), texto, propiedades, deshacer/rehacer, duplicar, copiar/pegar, orden adelante/atrás | 🟠 | ✅ Copiar/pegar en formato de Excalidraw |
| 5 | **Bóveda y galería**: elegir carpeta, galería con miniaturas, crear/renombrar/mover/borrar (a la papelera de Obsidian `.trash`), autoguardado, conflictos con Obsidian Sync, recientes, abrir desde "compartir" | 🟠 | ✅ Abrir `.excalidraw.md` desde otras apps. ⏳ Mover entre carpetas, recientes |
| 6 | **Pulido y personalización**: diseño para una mano y para tablet, mano dominante, lápices favoritos, animaciones, atrás predictivo, vibración, primera apertura guiada | 🟡 | ✅ Lápices favoritos |
| 7 | **Exportar y extras**: SVG/PNG, compartir, exportar automático junto al `.md` (como el plugin), reconocer formas al dejar el lápiz quieto, cuadrícula con imán, borrador parcial | 🟡 | ✅ SVG/PNG, compartir, SVG automático al guardar, reconocer formas, imán a la cuadrícula, borrador parcial |
| 8 | **Pro y propinas**: como Bookloft (Ko-fi en la versión de GitHub, Play Billing después); definir qué es Pro | 🟠 | Más adelante |
| 9 | **Publicación en Play** (si la quieres ahí) | 🟡 | Más adelante |

Cada fase termina con un APK de prueba instalable y una entrada en el CHANGELOG. Fases 1 y 2 se hacen en modo plan.

## Siguientes fases (v0.3 en adelante)

Planeado el 2026-12-16, después de la v0.2.0. Orden recomendado: 10 → 11 → 12 → 13 → 14 → 15 → 16 → 17. Cada fase es una versión menor (0.3, 0.4…) y se puede reordenar.

| Fase | Contenido | Nivel | Estado |
| --- | --- | --- | --- |
| 10 | **Pendientes y pulido**: lo marcado ⏳ arriba, galería más útil, detalles visuales | 🟡 | |
| 11 | **Captura rápida con el S Pen**: abrir Inkvault desde la pantalla bloqueada, mosaico y accesos directos, compartir hacia la app, insertar en una nota | 🟠 | |
| 12 | **Más herramientas de edición**: agrupar, bloquear, alinear, voltear, líneas de varios puntos, flechas en codo, colores libres, imágenes, enlaces a notas | 🟠 | |
| 13 | **Escritura a mano → texto**: convertir trazos en texto y buscar dentro de los dibujos | 🟠 | |
| 14 | **Rendimiento y seguridad de los datos**: dibujos grandes fluidos, historial de versiones, recuperación tras un cierre inesperado | 🔴 | |
| 15 | **Tablet con teclado y ratón**: atajos, trackpad, DeX y ventanas, minimapa y zoom | 🟡 | |
| 16 | **Biblioteca, plantillas y fondos** compatibles con el plugin | 🟡 | |
| 17 | **Presentar y exportar**: marcos, modo presentación, puntero láser, PDF | 🟡 | |

### Fase 10 — Pendientes y pulido (🟡)

- **Galería**:
  - mover dibujos entre carpetas de la bóveda, con un selector de carpeta;
  - ver subcarpetas como filtros (chips abajo, al alcance del pulgar);
  - recientes arriba;
  - fijar dibujos favoritos;
  - ordenar por fecha o nombre.
- **Transición compartida** miniatura → editor, y animación de vuelta al cerrar el dibujo.
- **Borrador parcial**: que los trozos conserven el afinado de la punta (hoy el corte queda romo) recalculando las presiones en los extremos.
- **Arreglos visuales vistos en las pruebas**:
  - la tarjeta de bienvenida se monta sobre el estado vacío en tablet;
  - el panel de propiedades queda abierto al cambiar de herramienta.
- **Accesibilidad**:
  - etiquetas para TalkBack en toda la barra;
  - descripción del dibujo por número de elementos;
  - contraste del lienzo oscuro;
  - texto grande en Ajustes.
- **Medir la latencia** en tu S24 Ultra y tu Tab S9 (registro de tiempos de entrada a pantalla en la versión de desarrollo) y ajustar la predicción de Ink si hace falta.
- **Probar con tus dibujos de escritorio** y convertir los problemas que salgan en tests (ver "Pendiente de decidir").

### Fase 11 — Captura rápida con el S Pen (🟠)

- **App de notas del sistema (Android 14+)**: declarar el rol de notas (`android.app.role.NOTES`, `ACTION_CREATE_NOTE`). Así, al sacar el lápiz o al pulsar su botón con la pantalla bloqueada, se abre un lienzo nuevo encima del bloqueo, y lo dibujado se guarda en la bóveda. Por privacidad, desde la pantalla bloqueada no se muestra la galería.
  - ⚠️ En Samsung, sacar el S Pen abre Air Command y no este rol. Hay que probar qué se puede asignar en tus equipos. Plan B: acceso directo en Air Command a "Nuevo dibujo".
- **Mosaico de Ajustes rápidos** "Nuevo dibujo" y **accesos directos** de la app (mantener el ícono): nuevo dibujo, último dibujo, dibujos fijados.
- **Widget** con los últimos dibujos y un botón "Nuevo" (Glance, Material 3).
- **Recibir desde otras apps**:
  - compartir una imagen o captura crea un dibujo con la imagen para anotarla encima;
  - compartir texto crea un elemento de texto.
- **Insertar en una nota**: botón "Copiar enlace" que pone `![[Dibujo.excalidraw]]` en el portapapeles para pegarlo en Obsidian, y "Abrir en Obsidian" (`obsidian://open?vault=…&file=…`).
- **Nombre del dibujo**: al primer guardado, sugerir uno a partir del primer texto escrito, en vez de solo la fecha.

### Fase 12 — Más herramientas de edición (🟠)

- **Agrupar / desagrupar**: `groupIds`, igual que Excalidraw. Un toque selecciona el grupo y un doble toque entra en él.
- **Bloquear elementos**: `locked`; el elemento no se mueve ni se borra hasta desbloquearlo.
- **Alinear y distribuir** la selección (izquierda, centro, derecha, arriba, medio, abajo; repartir en horizontal o vertical) y **voltear** en horizontal o vertical.
- **Líneas y flechas de varios puntos**: tocar para añadir puntos y doble toque para terminar, curvas suaves (`roundness` en líneas), y **flechas en codo** (`elbowed`, como el Excalidraw actual).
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
  - texto en flechas (etiquetas de flecha, `containerId` en flechas);
  - ajustar el texto a un ancho fijo;
  - redimensionar texto cambiando el tamaño de letra.
- **Presión**: curva de presión configurable (suave, normal, firme) y grosor mínimo, porque el S Pen tiene 4096 niveles.

### Fase 13 — Escritura a mano → texto (🟠)

- **Reconocimiento en el teléfono**, sin enviar nada a internet, con ML Kit Digital Ink Recognition en inglés y español:
  - seleccionas trazos y eliges "Convertir en texto";
  - el texto queda en el mismo lugar, color y tamaño aproximado;
  - se puede deshacer.
- **Escritura directa en cajas de texto**: Android 14+ convierte la escritura a mano en texto en los campos de texto, con `handwritingDelegate` en el editor de texto.
- **Buscar dentro de los dibujos** desde la galería: indexar los `## Text Elements` de cada archivo (Room) y, si se activa, el texto reconocido de los trazos.
- ⚠️ ML Kit descarga el modelo de cada idioma una vez (unos 20 MB) desde los servidores de Google. El reconocimiento funciona sin conexión, pero la descarga inicial sí la necesita. Va desactivado por defecto y se explica en Ajustes.

### Fase 14 — Rendimiento y seguridad de los datos (🔴, modo plan)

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

### Fase 15 — Tablet con teclado y ratón (🟡)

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

### Fase 16 — Biblioteca, plantillas y fondos (🟡)

- **Biblioteca de Excalidraw** (`.excalidrawlib`):
  - importar archivos y abrir enlaces de libraries.excalidraw.com;
  - usar la misma librería que el plugin si está en la bóveda;
  - panel con búsqueda para arrastrar formas;
  - guardar la selección como elemento de biblioteca.
- **Plantillas de dibujo**: usar la carpeta de plantillas del plugin (`Excalidraw/Template.excalidraw`) y algunas incluidas (mapa mental, Kanban, diagrama de flujo, línea de tiempo).
- **Fondos del lienzo**: puntos, cuadrícula, líneas de cuaderno, lisa; y color de fondo por dibujo (`viewBackgroundColor`, que el plugin respeta).
- **Estilos guardados**: guardar el estilo de un elemento (colores, trazo, relleno, fuente) y aplicarlo a otros, como "copiar estilo / pegar estilo".

### Fase 17 — Presentar y exportar (🟡)

- **Marcos (frames)**: crearlos, nombrarlos y mover su contenido con ellos. Hoy se muestran como marcador.
- **Modo presentación**: los marcos son diapositivas, a pantalla completa. Se avanza con un deslizamiento o con el botón del S Pen (el gesto Air Actions "siguiente" llega como tecla multimedia).
- **Puntero láser** que se desvanece, para presentar o para explicar en una videollamada.
- **Exportar**:
  - PDF con una página por marco o del dibujo completo;
  - PNG con fondo transparente, escala 1×/2×/3× y solo la selección;
  - copiar como imagen al portapapeles.
- **Anotar PDFs**: importar páginas de un PDF como imágenes, como hace el plugin con `![[archivo.pdf#page=3]]`, para escribir encima con el lápiz. Es grande; quizás va en una fase propia.

### Ideas para más adelante (sin fase)

- **Mermaid → diagrama**: pegar código Mermaid y convertirlo en formas y flechas editables, como "Text to diagram" de Excalidraw.
- **Pinceles extra solo para dibujar libre** (lápiz grafito con inclinación, acuarela). En Obsidian se verían como trazo normal, porque el formato no los admite, así que habría que decidir si vale la pena.
- **Modo de una mano en teléfono**: deslizar desde el borde inferior para cambiar de herramienta sin mirar la barra.
- **Copias de seguridad** de los ajustes (favoritos, paleta, biblioteca) en la bóveda, para tenerlos en ambos dispositivos.
- **Wear OS**: botón en el reloj para crear un dibujo nuevo en el teléfono. Poco valor; solo si sobra tiempo.

### Propuesta de qué sería Pro (Fase 8)

Todo lo que existe hoy sigue gratis. Propuesta para Pro: escritura → texto y búsqueda dentro de los dibujos (13), historial de versiones (14), plantillas y biblioteca (16), y presentación y PDF (17). La versión de GitHub incluiría todo y pediría una propina opcional, igual que Bookloft. Por decidir.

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
- **Qué es Pro** (Fase 8): hay una propuesta arriba.
- **Escritura → texto (Fase 13)**: ¿aceptas que ML Kit descargue el modelo desde Google la primera vez?
- **Captura desde la pantalla bloqueada (Fase 11)**: probar en tus equipos si Samsung deja asignar el rol de notas o si hay que usar Air Command.
- Necesito **2–3 dibujos `.excalidraw.md` de escritorio** con formas, flechas, texto, trazos e imagen para los tests de la Fase 2. Dime en qué carpeta de tu bóveda están.
