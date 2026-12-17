# Cambios

## [Unreleased]

## [0.3.0] - 2026-12-16

- Galería: mueve dibujos a otra carpeta de la bóveda (o a una nueva), filtra por carpeta con los chips de abajo, fija tus favoritos arriba y ordena por más recientes, nombre o más antiguos.
- Al abrir un dibujo, su miniatura se expande hasta el editor, y se encoge de vuelta al cerrarlo.
- El borrador parcial deja las puntas afinadas en los cortes, en vez de romas.
- El panel de estilo se cierra al cambiar de herramienta, y la tarjeta de bienvenida ya no se monta sobre la galería vacía en tablet.
- Accesibilidad: TalkBack anuncia la herramienta y el color elegidos (con su nombre) y cuántos elementos tiene el dibujo.

## [0.2.0] - 2026-12-16

- Corregido: los rectángulos, rombos, flechas y líneas con esquinas redondeadas se guardaban dañados (aparecían como "Unknown" en Obsidian). Al abrir un dibujo afectado se repara solo; ábrelo y edítalo una vez para que se guarde bien.
- Borrador parcial: borra solo la parte del trazo que tocas. En las opciones del borrador puedes volver a borrar trazos completos.
- Reconocimiento de formas: deja el lápiz quieto al final de un trazo y se convierte en una línea, flecha, rectángulo, elipse o rombo limpios. Las flechas se unen a las formas. Se desactiva en Ajustes.
- Imán a la cuadrícula: formas, flechas y lo que muevas se alinean con la cuadrícula. Se activa en el menú o en Ajustes.
- Copiar y pegar en el formato de Excalidraw: copia una selección y pégala en otro dibujo, o en Excalidraw y Obsidian en el computador. El texto copiado de otras apps se pega como texto.
- Lápices favoritos: guarda combinaciones de lápiz, color y grosor y cámbialas con un toque desde las opciones del lápiz. Mantén pulsado para quitar uno.

## [0.1.0] - 2026-12-16

- Dibuja con el S Pen con muy baja latencia (androidx.ink). Los dedos mueven y hacen zoom; la palma se ignora mientras el lápiz está cerca. Sin lápiz, los dedos también dibujan.
- Mantén el botón del S Pen para borrar (o seleccionar con lazo, a elección en Ajustes). Toca con dos dedos para deshacer y con tres para rehacer.
- Herramientas: lápiz y resaltador, rectángulo, elipse y rombo, flechas y líneas que se unen a las formas, texto (también dentro de formas), borrador y selección con lazo para mover, escalar, rotar, duplicar, ordenar y eliminar.
- Panel de estilo como en Excalidraw: colores, relleno, grosor, línea discontinua o punteada, irregularidad, bordes, puntas de flecha, fuente, tamaño, alineación y opacidad.
- Los dibujos se ven igual que en Obsidian: el trazo a mano (rough.js) y los trazos de lápiz (perfect-freehand) se portaron con resultados idénticos, con las fuentes Excalifont y Virgil.
- Conecta tu bóveda de Obsidian: la galería muestra todos sus `.excalidraw.md` con miniaturas, búsqueda, renombrar, duplicar y eliminar (a la papelera `.trash` de la bóveda). Abre y edita dibujos hechos en el escritorio sin perder nada que la app no entienda.
- Autoguardado; si Obsidian Sync cambia el dibujo mientras lo editas, eliges recargar, sobrescribir o guardar una copia.
- Exporta y comparte como PNG o SVG, y opcionalmente guarda un SVG junto a cada dibujo.
- Abre archivos `.excalidraw.md` desde otras apps.
- Ajustes nuevos: bóveda y carpeta, compresión, quién dibuja, botón del lápiz, colores del lienzo (con el modo oscuro de Excalidraw), cuadrícula y atenuar controles al dibujar. Enlace para invitar un café en Ko-fi.
- Tema claro, oscuro o el del sistema, con los colores del fondo de pantalla o un color de acento a elección.
- En inglés y español; el idioma se cambia en Ajustes.
- Mano con la que escribes: los botones se mueven al lado de tu mano libre. En tablet horizontal la barra va vertical en ese borde.
