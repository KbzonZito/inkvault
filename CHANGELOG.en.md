# Changelog

## [Unreleased]

## [1.0.0-rc.2] - 2026-12-23

- A new look, **Tinta**: almost everything is paper and a single color, the ink you choose. 6 inks (plus your wallpaper's), 6 papers for day and night, plain, dotted, grid or lined patterns, clean or handwritten titles and three kinds of corners. Four looks are ready to use and you can save your own. Paper and pattern belong to the app only: your files don't change.
- A floating bar at the bottom with Drawings, Folders, Style and Search. When you open a drawing, it turns into the tools. Tap the active tab again for its options.
- Your pens stand in the bar and the one in use rises. Hold a pen and drag it to change its place, or let go to remove it. Slide up on the one in use to make it thicker, and down to make it thinner. New Pencil type, with an even width. Arrows and lines are now under Shapes.
- Drawings as featured, grid or list. Folders have their own tab, and search sits next to the keyboard.
- On tablets, tools at the bottom or on the side.
- Search also finds what your drawings say and shows the passage, whatever the accents. Filter by Obsidian tags. The index stays on your device.
- Select several drawings to pin, move, share as PNG or delete them together. Deleting and moving can be undone from a notice, instead of asking first.
- Pinch the gallery to change the size of the sheets, and swipe sideways to change tabs. If you like, the bar hides as you scroll down.
- Paper per folder: hold a folder to give it its own paper and pattern. You can also name your saved looks.
- Pen sets: one for notes, one for diagrams, and up to four. Hold a pen to switch sets.
- Straight lines with the pen, which line up by themselves near 0, 45 and 90 degrees (also with Shift). Bringing the S Pen close shows its real color and width.
- Share a PNG with your paper and pattern, if you like.
- The highlighter looks yellow, not brown, on night paper.
- Colors that got lost on dark paper are lightened on screen.
- Drawings open without waiting for the history to be saved, already framed and clear of the bar.
- Fixed: coming back from a new or edited drawing, the gallery could still show the old list.
- Fixed: when you inserted an image into a drawing that was already in the vault, the image file wasn't saved and was gone when you reopened it. The SVG kept next to a drawing also went to the wrong place.
- Fixed: arrow labels no longer have a white background in dark exports.

## [1.0.0-rc.1] - 2026-12-18

- Quick to start: a Quick Settings tile, a home screen widget with your latest drawings, app shortcuts (new drawing, last and pinned drawings), and the lock screen note shortcut on devices that have one.
- Share images or text from any app with Inkvault to draw on them. Insert an image or take a photo from the menu; images are saved in the vault like the plugin does (`Pasted Image …`, under Embedded Files).
- Obsidian: copy a drawing's embed link (`![[…]]`) for a note, open it in Obsidian, and link any element to a vault note (with search) or a web page; a badge on the element opens it. A new drawing takes its name from its first text.
- Any color with the color picker, and your custom colors stay at hand. Group and ungroup, lock and unlock (and unlock everything from the menu), flip horizontally or vertically. Pen pressure curve (soft, normal, firm) in Settings.
- Your work is safer: unsaved changes are recovered after a crash or a forced close (including new drawings never saved), a local version history keeps copies of each drawing to restore them, undo survives closing and reopening a drawing, and files from newer plugin versions open read-only first.
- If Inkvault loses access to the vault folder, the gallery offers to reconnect it. If it crashes, the next launch offers to report it on GitHub with the details ready to paste (no drawings or file names in them).
- New in Settings: Gestures & shortcuts help, open source licenses, export and import settings, copy device info. Keyboard shortcuts on tablets with a keyboard (undo, copy, paste, duplicate, group, tools).

## [0.4.0] - 2026-12-18

- Your Obsidian drawings saved as `.md` now show up: the app scans the whole vault and recognizes Excalidraw plugin files even when they don't end in `.excalidraw.md`. New drawings use the folder, name and extension set in the plugin.
- Tools are remembered across drawings and restarts: pen, width, color, eraser type, shape and selection mode.
- Tool panels close when you tap outside them, and color swatches no longer overflow the edge.
- A new shape's handles work with any tool. With a finger, tap to select, drag a selection to move it, or drag the background to pan. New selection modes: surround, touch or brush. Resizing follows snap to grid.
- Diagrams: write inside shapes and arrows with a double tap, the text button or the keyboard. Arrows carry centered labels. The arrows around a selected shape create the next one, already connected. Align and distribute several items.
- Elbow arrows (horizontal and vertical only) that reroute when shapes move, red guides that help you line things up while moving, and recognition of triangles and other polygons when you hold the pen still.
- Lasso eraser to erase what you draw around, double press of the S Pen button to undo (configurable), and a recently opened sort.
- Faster: precompiled startup, smooth canvas in large drawings, and the stroke settles in the same frame when you lift the pen, with no flicker.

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
