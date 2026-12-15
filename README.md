# Inkvault

Hand-drawn whiteboard for Android with S Pen support that saves straight into your Obsidian vault as `.excalidraw.md`, compatible with the [Obsidian Excalidraw plugin](https://github.com/zsviczian/obsidian-excalidraw-plugin).

> 🚧 Early development. See [PLAN.md](PLAN.md) for the roadmap (in Spanish).

- Infinite canvas with low-latency pen input (Jetpack Ink)
- Shapes, arrows, text and freehand strokes in a sketchy style
- Opens and edits drawings made on desktop
- English and Spanish · light, dark and system theme · Material You

## Install

Download the latest APK from [Releases](../../releases).

## Develop

Requires JDK 21 and the Android SDK (Homebrew: `openjdk@21`, `android-commandlinetools`).

```bash
scripts/dev.sh          # debug build on the phone emulator or a connected device
scripts/dev.sh Tablet   # on the tablet emulator
scripts/build-apk.sh    # signed test APK in builds/
scripts/release.sh 0.1.0
```

---

## Español

Pizarra a mano alzada para Android con S Pen que guarda directo en tu bóveda de Obsidian como `.excalidraw.md`. Abre y edita los dibujos hechos en escritorio. En inglés y español, con tema claro, oscuro o del sistema.

## License

GPL-3.0
