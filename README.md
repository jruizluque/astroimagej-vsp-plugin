# AAVSO VSP for AstroImageJ

AstroImageJ plugin for querying the AAVSO VSP REST API, creating RA/Dec apertures, and saving an annotated PNG image.

## Features

- Choose a configured language in the query dialog; the workspace, table, messages, and PNG legend follow the selection. English and Spanish are included, with English selected by default.
- Query by star name, RA/Dec, or Chart ID. If a Chart ID response omits the target's coordinates or AUID, the plugin asks for the target's name, designation, or AUID and resolves it separately. Fields that do not apply to the selected mode are disabled.
- VSP returns all available filters together; the comparison-stars window defaults to **Clear**, or you can select a filter to display its magnitude and error.
- Name searches accept the star's name, designation, or AUID.
- The table displays RA in hours:minutes:seconds and Dec in degrees:minutes:seconds. The initial limiting magnitude is 16.5.
- The table labels the target `T1` and active comparison stars `C2`, `C3`, etc. Disabled stars are not numbered and are shown as unused. It displays the selected filter's magnitude and error, plus the B-V index whenever available.
- Open an existing RADEC file in **RADEC File** mode. This restores the Chart ID, plot URL, B-V index, magnitudes and errors by filter, target name, AUID, labels, selection state, check-star state, and coordinates. The filter in the filename is selected when it is available. **Download Chart Image** is available when the file contains the URL.
- Copy a cell value with **Ctrl+C** or the context menu (right-click), for example to copy an AUID.
- A query by RA/Dec asks for the name of the object being measured and performs an additional name search to resolve its coordinates; the object is added as `T1`.
- Preserve the Chart ID and `image_uri` returned by VSP. Copy the ID or download and open the official chart.
- Display field stars and their magnitudes in a table. Comparison stars can be enabled or disabled, commented on, and selected as the check star.
- Use the button above the table to select all comparison stars or deselect them when they are all selected; the target remains selected. The adjacent filter menu lists filters available in the VSP response and includes **Clear** as the default. With 'Ckear' (filter selected), the table's magnitude and error cells are blank and RADEC aperture lines omit the magnitude field.
- Read WCS information from an image's FITS header (even when it is displayed in a standard ImageJ window) and project the markers. The image must already be open in AstroImageJ.
- Save an AstroImageJ-compatible `.radec` file whose aperture line uses the selected filter's magnitude, import it into AIJ, and export a flattened PNG with the markers and a color legend for Target, Comp, Check, and unused stars.
- The saved chart and marked PNG are opened in the default image viewer.
- The Chart ID and check star are identified in comments in the `.radec` file. The check star is written as `0` in the third column, restored as a check comparison star, and highlighted in the PNG.
- When importing RADEC, convert the image to an AstroImageJ window if it is not one already.
- Each star's AUID and label are included in RADEC comments. Coordinates for disabled stars are also saved as comments so they can be re-enabled manually; AIJ ignores them when importing the file.
- Check for a newer plugin release using **Check for updates** in the query dialog footer.

## Adding a language

The UTF-8 text catalogs are in `src/main/resources/ar/joaquin/aij/vsp/i18n/`. Add a language code and display name to `languages.properties`, then add a `messages_<code>.properties` catalog using the keys in `messages_en.properties`. Missing translations fall back to English.

## Requirements

- JDK 25 or newer and Maven are required to build the plugin.
- An internet connection is required to query AAVSO VSP and check for or download releases.
- Tested with AstroImageJ v6.1.1.00 on Ubuntu 26.04 LTS and Windows 11.

## Build

From the project directory, run:

```bash
mvn clean package
```

Maven runs the tests as part of the build. The JAR is created at `/target` and requires Java 25 or newer.

## Install in AstroImageJ

1. Build or download the latest JAR from [Releases](https://github.com/jruizluque/astroimagej-vsp-plugin/releases).
2. Copy it to AstroImageJ's `plugins` folder and restart AstroImageJ. The command will appear under **Plugins > AAVSO VSP Query**.
3. Open an image with WCS in AstroImageJ before applying RADEC or saving an annotated PNG.
4. Use **Download Chart Image** to save and open the official chart published at `image_uri`.
5. Suggested RADEC filenames include the star name, Chart ID, and selected filter (or `Clear`); Finding chart filenames include the star name, Chart ID, and filter if selected.

> [!IMPORTANT]
> Before updating the plugin, remove the previous version of the JAR from AstroImageJ's `plugins` directory, then copy the new JAR into the same directory.

The query requires a connection to `https://apps.aavso.org/vsp/api/chart/`. Coordinate searches send the position in decimal degrees; sexagesimal coordinates are also accepted in the form fields. If VSP cannot resolve the target star by name, the query reports this and does not mark an assumed position as `T1`.

---

# AAVSO VSP para AstroImageJ

Plugin de AstroImageJ para consultar la API REST de AAVSO VSP, crear aperturas RA/Dec y guardar una imagen PNG anotada.

## Funciones

- Seleccione un idioma configurado en el formulario de consulta; la ventana de trabajo, la tabla, los mensajes y la leyenda del PNG usan el idioma elegido. Se incluyen inglés y español, con inglés como idioma predeterminado.
- Consulta por nombre, por RA/Dec o por Chart ID. Si la respuesta de un Chart ID no incluye las coordenadas o el AUID del objetivo, el plugin solicita su nombre, designación o AUID y lo resuelve por separado. Los campos que no corresponden al modo elegido quedan deshabilitados.
- VSP devuelve juntos todos los filtros disponibles; la ventana de estrellas de comparación inicia en **Ninguno**, o puede seleccionar un filtro para mostrar su magnitud y error.
- La búsqueda por nombre admite el nombre, la designación o el AUID de la estrella.
- La tabla presenta RA en horas:minutos:segundos y Dec en grados:minutos:segundos; la magnitud límite inicial es 16.5.
- La tabla nombra el objetivo `T1` y las comparaciones activas `C2`, `C3`, etc. Las desactivadas no se numeran y se muestran como no usadas. Muestra la magnitud y el error del filtro seleccionado, además del índice B-V cuando está disponible.
- Permite abrir un archivo RADEC anterior desde el modo **Archivo RADEC**; restaura Chart ID, URL del plot, índice B-V, magnitudes y errores por filtro, nombre del objetivo, AUID, etiquetas, selección, control y coordenadas. Selecciona el filtro indicado en el nombre si está disponible. El botón **Descargar imagen del chart** queda disponible si el archivo contiene la URL.
- Se puede copiar el valor de una celda con **Ctrl+C** o con el menú contextual (clic derecho), por ejemplo para copiar un AUID.
- Al buscar por RA/Dec solicita el nombre del objeto medido y hace una consulta adicional por nombre para resolver sus coordenadas; lo agrega como `T1`.
- Conserva el Chart ID y `image_uri` recibidos de VSP. Permite copiar el ID y descargar y abrir la carta oficial.
- Muestra estrellas del campo y sus magnitudes en una tabla. Las comparaciones se pueden activar/desactivar, comentar y seleccionar una como control.
- Use el botón sobre la tabla para seleccionar todas las estrellas de comparación o deseleccionarlas cuando todas estén marcadas; el objetivo permanece seleccionado. El menú adyacente lista los filtros disponibles en la respuesta de VSP e incluye **Ninguno** como opción predeterminada. Sin filtro seleccionado, la tabla deja vacías las celdas de magnitud y error y las líneas RADEC omiten el campo de magnitud.
- Lee el WCS desde el encabezado FITS de una imagen (aunque tenga una ventana estándar de ImageJ) y proyecta las marcas. La imagen debe estar abierta previamente en AstroImageJ.
- La ventana de trabajo ya no ofrece botones para abrir una imagen individual ni cargar una secuencia.
- Guarda un archivo `.radec` compatible con AstroImageJ cuya línea de apertura usa la magnitud del filtro seleccionado, lo importa en AIJ y permite exportar una carta aplanada con las marcas y una leyenda de colores para Target, Comp, Check y estrellas no usadas.
- El PNG descargado del chart y el PNG marcado se abren con el visor predeterminado.
- El Chart ID y la estrella de control quedan identificados en los comentarios del archivo `.radec`; la estrella de control se escribe con `0` en la tercera columna, se restaura como comparación de control y también se resalta en el PNG.
- Al importar RADEC, convierte la imagen a una ventana AstroImageJ si todavía no lo está.
- Cada estrella incluye AUID y etiqueta en comentarios del RADEC. Las coordenadas de las estrellas desactivadas también se guardan comentadas para permitir reactivarlas manualmente; AIJ las ignora al importar.
- Permite buscar una versión nueva del plugin con **Buscar actualizaciones** en el pie del diálogo de consulta.

## Agregar un idioma

Los catálogos de texto UTF-8 están en `src/main/resources/ar/joaquin/aij/vsp/i18n/`. Agregue el código y el nombre visible del idioma en `languages.properties`, y luego cree un catálogo `messages_<código>.properties` con las claves de `messages_en.properties`. Las traducciones faltantes usan el texto en inglés.

## Requisitos

- Se requiere JDK 25 o posterior y Maven para compilar el plugin.
- Se requiere conexión a internet para consultar AAVSO VSP y buscar o descargar versiones.
- Probado con AstroImageJ v6.1.1.00 en Ubuntu 26.04 LTS y Windows 11.

## Compilar

Desde el directorio del proyecto, ejecute:

```bash
mvn clean package
```

Maven ejecuta las pruebas durante la compilación. El JAR se genera en `/target` y requiere Java 25 o posterior.

## Instalar en AstroImageJ

1. Descargue el JAR más reciente desde [Releases](https://github.com/jruizluque/astroimagej-vsp-plugin/releases).
2. Cópielo a la carpeta `plugins` de AstroImageJ y reinicie AstroImageJ. El comando aparecerá como **Plugins > AAVSO VSP Query**.
3. Abra una imagen con WCS en AstroImageJ antes de aplicar RADEC o guardar un PNG anotado.
4. Use **Descargar imagen del chart** para guardar y abrir el PNG oficial publicado en `image_uri`.
5. Los nombres sugeridos para el RADEC incluyen el nombre de la estrella, el Chart ID y el filtro seleccionado (o `Clear`); los cartas incluyen el nombre de la estrella, el Chart ID y el filtro si se selecciona.

> [!IMPORTANT]
> Antes de actualizar el plugin, elimina la versión anterior del archivo JAR del directorio `plugins` de AstroImageJ y luego copia el nuevo JAR en ese mismo directorio.

La consulta requiere conexión a `https://apps.aavso.org/vsp/api/chart/`. La búsqueda por coordenadas envía la posición en grados decimales; también se aceptan coordenadas sexagesimales en los campos del formulario. Si la estrella objetivo no puede resolverse por nombre en VSP, la consulta lo informará y no se marcará una posición supuesta como `T1`.
