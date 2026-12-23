# Inkvault

A hand-drawn whiteboard for Android tablets and phones, made for the S Pen. Your drawings are saved straight into your Obsidian vault and open in the [Obsidian Excalidraw plugin](https://github.com/zsviczian/obsidian-excalidraw-plugin) on desktop, and the other way round.

Free and open source. No ads, no accounts, no tracking: the app doesn't even have internet access.

[**Download the latest APK**](https://github.com/KbzonZito/inkvault/releases/latest) · [Support on Ko-fi](https://ko-fi.com/kbzonzito)

## What it does

- **Pen first.** Low-latency strokes with pressure, neat shapes when you hold the pen still, the pen button to erase or select, double press to undo.
- **Diagrams.** Rectangles, ellipses, diamonds, arrows that stick to shapes (straight, curved or elbow), text inside shapes, next-shape handles, groups, locking, links to your notes.
- **Your vault, your files.** Drawings are regular `.excalidraw.md` files (or `.md`, following the plugin's settings) in the folder you choose. Obsidian Sync, Syncthing or any folder sync works.
- **Easy to find.** Search by name or by what a drawing says, filter by your Obsidian tags, and organize several drawings at once, with undo.
- **Quick to start.** A Quick Settings tile, a home screen widget, app shortcuts, and the lock screen note shortcut on devices that have one. Share images or text with Inkvault to draw on them.
- **Safe.** Autosave, recovery after a crash, a local version history for every drawing, and a read-only mode for files from newer plugin versions.
- English and Spanish · light, dark and system theme · layouts for left or right hand.
- **Yours.** Choose the ink, the paper and its pattern, the titles and the corners, or start from one of four looks. Folders can have their own paper, and your pens come in sets. It only changes the app, never your files.

## Install

Download the APK from [Releases](https://github.com/KbzonZito/inkvault/releases), or add `https://github.com/KbzonZito/inkvault` to [Obtainium](https://github.com/ImranR98/Obtainium) to get updates automatically. Release candidates (`-rc`) are marked as pre-releases: turn on "Include prereleases" in Obtainium to get them.

Requires Android 10 or newer. Then open Style → the last button → Obsidian vault, and pick your vault's folder.

## Help and feedback

- In the app: Style → the last button → Gestures & shortcuts.
- Found a bug or have an idea? [Open an issue](https://github.com/KbzonZito/inkvault/issues/new/choose). If the app crashed, it offers to fill in the details for you.
- [Privacy](PRIVACY.md) · [Contributing](CONTRIBUTING.md) · [Changelog](CHANGELOG.en.md)

## Develop

Requires JDK 21 and the Android SDK (Homebrew: `openjdk@21`, `android-commandlinetools`).

```bash
scripts/dev.sh          # debug build on the phone emulator or a connected device
scripts/dev.sh Tablet   # on the tablet emulator
scripts/build-apk.sh    # signed test APK in builds/
scripts/release.sh 1.0.0
```

The roadmap is in [PLAN.md](PLAN.md) (in Spanish).

---

## Español

Pizarra a mano alzada para tablets y móviles Android, pensada para el S Pen. Los dibujos se guardan directo en tu bóveda de Obsidian y se abren con el plugin Excalidraw en el escritorio, y al revés.

Gratis y de código abierto. Sin anuncios, sin cuentas, sin rastreo: la app ni siquiera tiene acceso a internet.

- Lápiz primero: trazos con presión y baja latencia, formas limpias al dejar el lápiz quieto, botón del lápiz para borrar o seleccionar.
- Diagramas: formas, flechas que se pegan (rectas, curvas o en ángulo), texto dentro de formas, grupos, bloqueo y enlaces a tus notas.
- Tus archivos en tu bóveda, con cualquier sincronización (Obsidian Sync, Syncthing…).
- Fácil de encontrar: busca por nombre o por lo que dice un dibujo, filtra por etiquetas de Obsidian y ordena varios a la vez.
- Para empezar rápido: botón de Ajustes rápidos, widget, accesos directos y la nota de la pantalla de bloqueo.
- A tu gusto: tinta, papel, trama, títulos y esquinas, sin tocar tus archivos.
- Seguro: guardado automático, recuperación tras un cierre inesperado, historial de versiones local.

Descarga el APK desde [Releases](https://github.com/KbzonZito/inkvault/releases) o añade el repositorio a Obtainium. Si te resulta útil, puedes [apoyarlo en Ko-fi](https://ko-fi.com/kbzonzito).

## Credits

Ports of [rough.js](https://github.com/rough-stuff/rough), [perfect-freehand](https://github.com/steveruizok/perfect-freehand) and [lz-string](https://github.com/pieroxy/lz-string) (MIT). Fonts Virgil and Excalifont from [Excalidraw](https://github.com/excalidraw/excalidraw) (OFL-1.1), and [Hanken Grotesk](https://github.com/marcologous/hanken-grotesk) (OFL-1.1). The full notices are in the app settings, under Open source licenses.

Inkvault is an independent project, not affiliated with Excalidraw or Obsidian.

## License

[GPL-3.0](LICENSE)
