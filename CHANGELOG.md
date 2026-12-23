# Cambios

## [Unreleased]

## [1.0.0-rc.2] - 2026-12-23

- Aspecto nuevo, **Tinta**: casi todo es papel y un solo color, la tinta que elijas. 6 tintas (más la de tu fondo de pantalla), 6 papeles de día y de noche, tramas lisa, de puntos, cuadros o rayas, títulos limpios o a mano y tres tipos de esquinas. Hay cuatro conjuntos listos y puedes guardar los tuyos. Papel y trama son solo de la app: tus archivos no cambian.
- Barra flotante abajo con Dibujos, Carpetas, Estilo y Buscar. Al abrir un dibujo se convierte en las herramientas. Toca otra vez la pestaña activa para ver sus opciones.
- Tus lápices están en la barra y el que usas asoma. Mantén pulsado uno y arrástralo para cambiarlo de sitio, o suéltalo para quitarlo. Desliza hacia arriba sobre el que usas para hacerlo más grueso, y hacia abajo para afinarlo. Nuevo tipo Lápiz, de grosor parejo. Las flechas y líneas están ahora en Formas.
- Dibujos con vista destacada, cuadrícula o lista. Las carpetas tienen su propia pestaña y la búsqueda está junto al teclado.
- En tablet, herramientas abajo o al costado.
- La búsqueda encuentra también lo que dicen los dibujos y muestra el trozo, sin fijarse en acentos. Filtra por las etiquetas de Obsidian. El índice se queda en tu equipo.
- Selecciona varios dibujos para fijarlos, moverlos, compartirlos como PNG o borrarlos juntos. Borrar y mover se pueden deshacer desde un aviso, en vez de preguntar antes.
- Pellizca la galería para cambiar el tamaño de las hojas y desliza a los lados para cambiar de pestaña. Si quieres, la barra se oculta al bajar.
- Papel por carpeta: mantén pulsada una carpeta para darle su propio papel y trama. También puedes ponerles nombre a tus conjuntos.
- Juegos de lápices: uno para apuntes, otro para diagramas y hasta cuatro. Cambia de juego manteniendo pulsado un lápiz.
- Líneas rectas con el lápiz, que se alinean solas cerca de 0, 45 y 90 grados (también con Mayús). Al acercar el S Pen se ve el color y el grosor reales.
- Comparte un PNG con tu papel y tu trama, si quieres.
- El resaltador se ve amarillo, y no marrón, en papel de noche.
- Los colores que se perdían sobre un papel oscuro se aclaran en pantalla.
- Un dibujo se abre sin esperar a guardar el historial, y aparece ya encuadrado, sin quedar detrás de la barra.
- Corregido: al volver de un dibujo nuevo o editado, la galería podía seguir mostrando la lista anterior.
- Corregido: al insertar una imagen en un dibujo que ya estaba en la bóveda, el archivo de la imagen no se guardaba y desaparecía al reabrirlo. También se guardaba en otro lugar el SVG que acompaña al dibujo.
- Corregido: las etiquetas de las flechas ya no llevan fondo blanco al exportar en oscuro.

## [1.0.0-rc.1] - 2026-12-18

- Para empezar rápido: botón en Ajustes rápidos, widget con tus últimos dibujos, accesos directos (dibujo nuevo, último y fijados) y la nota desde la pantalla de bloqueo en los equipos que la tienen.
- Comparte imágenes o texto desde cualquier app con Inkvault para dibujar encima. Inserta una imagen o toma una foto desde el menú; las imágenes se guardan en la bóveda como lo hace el plugin (`Pasted Image …`, en Embedded Files).
- Obsidian: copia el enlace de un dibujo (`![[…]]`) para una nota, ábrelo en Obsidian y enlaza cualquier elemento a una nota de la bóveda (con búsqueda) o a una web; una insignia en el elemento lo abre. Un dibujo nuevo toma el nombre de su primer texto.
- Cualquier color con el selector, y tus colores personalizados quedan a mano. Agrupa y desagrupa, bloquea y desbloquea (y desbloquea todo desde el menú), voltea en horizontal o vertical. Curva de presión del lápiz (suave, normal, firme) en Ajustes.
- Tu trabajo, más seguro: los cambios sin guardar se recuperan tras un cierre inesperado o forzado (también dibujos nuevos nunca guardados), un historial de versiones local guarda copias de cada dibujo para restaurarlas, deshacer sobrevive a cerrar y volver a abrir un dibujo, y los archivos de versiones más nuevas del plugin se abren primero solo para ver.
- Si Inkvault pierde el acceso a la carpeta de la bóveda, la galería ofrece reconectarla. Si se cierra por un error, al abrirla ofrece avisar en GitHub con los detalles listos para pegar (sin dibujos ni nombres de archivos).
- Nuevo en Ajustes: ayuda de gestos y atajos, licencias de código abierto, exportar e importar ajustes, copiar datos del equipo. Atajos de teclado en tablets con teclado (deshacer, copiar, pegar, duplicar, agrupar, herramientas).

## [0.4.0] - 2026-12-18

- Tus dibujos de Obsidian en `.md` ya aparecen: la app revisa toda la bóveda y reconoce los archivos del plugin de Excalidraw aunque no terminen en `.excalidraw.md`. Los dibujos nuevos usan la carpeta, el nombre y la extensión que configuraste en el plugin.
- Las herramientas se recuerdan entre dibujos y al reiniciar: lápiz, grosor, color, tipo de borrador, forma y modo de selección.
- Los paneles de herramientas se cierran al tocar fuera, y los colores ya no se salen del borde.
- Los puntos de una forma recién creada se pueden usar con cualquier herramienta. Con el dedo, toca para seleccionar, arrastra lo seleccionado para moverlo o arrastra el fondo para desplazarte. Nuevos modos de selección: rodear, tocar o pincel. Redimensionar respeta el imán a la cuadrícula.
- Diagramas: escribe dentro de formas y flechas con doble toque, con el botón de texto o con el teclado. Las flechas llevan etiquetas centradas. Las flechas de una forma seleccionada crean la siguiente ya conectada. Alinea y reparte varios elementos.
- Flechas en codo (solo horizontales y verticales) que se recalculan al mover las formas, guías rojas que ayudan a alinear al mover y reconocimiento de triángulos y otros polígonos al dejar el lápiz quieto.
- Borrador con lazo para borrar lo que rodees, doble pulsación del botón del S Pen para deshacer (configurable) y orden por dibujos abiertos hace poco.
- Más rápido: arranque precompilado, lienzo fluido en dibujos grandes y el trazo se fija en el mismo cuadro al levantar el lápiz, sin destello.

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
