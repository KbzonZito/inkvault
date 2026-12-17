# Changelog

## [Unreleased]

## [0.3.0] - 2026-12-16

- Gallery: move drawings to another vault folder (or a new one), filter by folder with the chips at the bottom, pin favorites to the top, and sort by most recent, name or oldest.
- Opening a drawing grows its thumbnail into the editor, and closing it shrinks it back.
- The partial eraser leaves tapered tips where it cuts, instead of blunt ends.
- The style panel closes when you switch tools, and the welcome card no longer overlaps the empty gallery on tablets.
- Accessibility: TalkBack announces the selected tool and color (by name) and how many elements the drawing has.

## [0.2.0] - 2026-12-16

- Fixed: rounded rectangles, diamonds, arrows and lines were saved broken (they showed as "Unknown" in Obsidian). Affected drawings are repaired when opened; open and edit one once to save it correctly.
- Partial eraser: erases only the part of a stroke you touch. Switch back to erasing whole strokes in the eraser options.
- Shape recognition: hold the pen still at the end of a stroke to turn it into a clean line, arrow, rectangle, ellipse or diamond. Arrows stick to shapes. Turn it off in Settings.
- Snap to grid: shapes, arrows and moved items line up with the grid. Turn it on from the menu or in Settings.
- Copy and paste in Excalidraw's format: copy a selection and paste it into another drawing, or into Excalidraw and Obsidian on your computer. Text copied from other apps pastes as text.
- Favorite pens: save pen, color and width combinations and switch with one tap from the pen options. Long-press one to remove it.

## [0.1.0] - 2026-12-16

- Draw with the S Pen at very low latency (androidx.ink). Fingers move and zoom; the palm is ignored while the pen is near. Without a pen, fingers draw too.
- Hold the S Pen button to erase (or lasso-select, your choice in Settings). Tap with two fingers to undo, three to redo.
- Tools: pen and highlighter, rectangle, ellipse and diamond, arrows and lines that stick to shapes, text (also inside shapes), eraser, and lasso selection to move, resize, rotate, duplicate, reorder and delete.
- Excalidraw-like style panel: colors, fill, width, dashed or dotted lines, sloppiness, edges, arrowheads, font, size, alignment and opacity.
- Drawings look the same as in Obsidian: the hand-drawn look (rough.js) and pen strokes (perfect-freehand) were ported with identical results, with the Excalifont and Virgil fonts.
- Connect your Obsidian vault: the gallery shows all its `.excalidraw.md` files with thumbnails, search, rename, duplicate and delete (to the vault's `.trash`). Open and edit drawings made on desktop without losing anything the app doesn't understand.
- Autosave; if Obsidian Sync changes the drawing while you edit, choose to reload, overwrite or save a copy.
- Export and share as PNG or SVG, and optionally keep an SVG next to each drawing.
- Open `.excalidraw.md` files from other apps.
- New settings: vault and folder, compression, who draws, pen button, canvas colors (with Excalidraw's dark mode), grid and fading controls while drawing. Ko-fi link to buy me a coffee.
- Light, dark or system theme, with wallpaper colors or an accent color of your choice.
- In English and Spanish; change the language in Settings.
- Writing hand: buttons move next to your free hand. On a tablet in landscape the toolbar stands vertically on that edge.
