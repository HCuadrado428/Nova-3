# Nova 3: base del mod, peluches del staff y móvil nuevo

Fecha: 2026-12-04 · Estado: aprobado por el dueño (2026-12-04)

## Qué es y por qué

Nova 3 es un mod nuevo de **Fabric para Minecraft 1.20.1**, hecho para el servidor. Se inspira en Miscelánea
(Forge 1.20.1, https://github.com/HCuadrado428/Miscelanio_Nova), pero **no es un port de todo**: se avanza poco a
poco por tres vías:

1. **Lo que queremos de Miscelánea**: se rescata solo lo que el servidor echa de menos.
2. **Herramientas para admins**: se diseñan más adelante, en su propia ronda.
3. **Cosas nuevas.**

Lo que la gente del servidor más echa de menos es **el móvil** (lo usan para todo) y **los peluches que
representan al staff**. Este documento cubre esas dos cosas y la base que necesitan.

## Objetivos

- Tener un mod de Fabric limpio que compile, arranque en cliente y servidor, y en el que se pueda ir añadiendo
  cosas sin rehacer la base.
- **Peluches del staff**: los 7 de la última versión de Miscelánea, con el mismo comportamiento.
- **Móvil**: todas las apps que tenía Miscelánea, pero **rehechas desde cero y mejor**. Sobre todo la cámara, que
  salía negra, se veía muy mal e iba a trompicones, igual que las videollamadas.

## Lo que no entra ahora

- El resto de sistemas de Miscelánea (recreativas, feria, armas, estática, pociones, etc.). Si se quieren, se
  piden más adelante, uno a uno.
- Los comandos y las herramientas de admin: ronda propia, después.
- La vitrina de Miscelánea (donde se exponían los peluches) y el osito de la caseta de tiro (no es del staff).
- Compatibilidad con Forge. Nova 3 es solo para Fabric.
- Las canciones con copyright de `miscelanea_canciones`: no se traen.

## Lo que sería un fracaso aunque "funcione"

- Una cámara o una videollamada que vuelva a salir negra, a trompicones o con mala calidad.
- Un móvil que le cause lag a todo el servidor (por ejemplo, vídeo pesado pasando por el servidor sin control).
- Traer el código del móvil viejo tal cual y heredar sus fallos.

## Restricciones

- Minecraft Java 1.20.1, Fabric Loader + Fabric API, Java 17.
- El mod va en el servidor **y** en todos los clientes.
- Tiene que funcionar con y sin shaders (Iris).
- Simple Voice Chat es opcional: sin él, todo funciona menos la voz de las llamadas y las notas de voz.

## Formas de montarlo que se consideraron

| | Cómo | A favor | En contra |
|---|---|---|---|
| **A. Fabric con mappings de Mojang (elegida)** | Fabric Loom con los nombres oficiales de Mojang, los mismos que usa Miscelánea | La lógica de Miscelánea se aprovecha casi tal cual, el mod es Fabric puro y se puede ir poco a poco | Hay que reescribir registros, red, eventos y configuración |
| B. Multiloader (Architectury) | Forge y Fabric a la vez | Un mismo mod para los dos cargadores | El doble de trabajo en cada paso, y no hace falta |
| C. Sinytra Connector | Ejecutar el Miscelánea de Forge dentro de Fabric | Lo más rápido | No es un mod nuevo, arrastra todo y da fallos raros |

Se eligió la **A**. Además, **el móvil se rehace desde cero**: las apps de Miscelánea sirven como lista de lo
que tiene que hacer, no como código que se copia. Los peluches sí se pasan casi tal cual, porque funcionaban bien.

### Cámara y videollamadas

El fallo de fondo de Miscelánea era **cómo se capturaba la imagen**. Se copiaba a mitad de dibujado con un mixin,
y eso con shaders salía negro o congelado. Además el vídeo pasaba por el servidor a 180×320.

**Fotos y visor (decidido, solo había una forma sensata):**
- El visor **no copia nada**. La pantalla del móvil deja un hueco por el que se ve el mundo real tal como lo dibuja
  el juego: siempre a tus FPS, con tu calidad y tus shaders, y nunca negro.
- El selfie usa la vista frontal en tercera persona.
- La foto se hace con el mismo mecanismo que F2 (la imagen final del fotograma), quitando el HUD y el móvil en
  ese fotograma.
- Los filtros se aplican a la foto ya hecha.

**Videollamadas (se consideraron tres formas):**

| | Cómo | A favor | En contra |
|---|---|---|---|
| A. Vídeo de verdad bien hecho | Captura sin frenar el juego, mejor compresión y envío por el servidor | Ves exactamente lo que ve el otro | Gasta red del servidor (más en grupo) y nunca es tan nítido como el juego |
| B. Tu juego dibuja la escena del otro | El servidor manda dónde está el otro y hacia dónde mira, y tu cliente dibuja la escena | Perfecto, a color y fluido, casi sin red | Cuesta FPS, obliga a mantener zonas cargadas y es lo más complejo |
| **C. Mezcla (elegida)** | Cámara frontal: tu juego dibuja al otro (su skin o modelo, en su sitio, moviendo la cabeza y "hablando" cuando suena su voz). Cámara trasera ("enséñame lo que ves"): vídeo de verdad bien hecho | Lo que más se usa (ver a la persona) va perfecto y es barato | Hay dos caminos que mantener |

## Lo que se ha decidido

### Por fases (cada una se puede usar en el servidor al terminarla)

1. **Base + peluches del staff.**
2. **El móvil en sí**: el objeto, la pantalla de inicio, la carcasa que se tiñe, el reloj, la linterna y los ajustes.
3. **Agenda y chats.**
4. **Banco, Bizum y cajero.**
5. **Cámara y galería** (fotos, filtros, vídeos cortos que duran lo que tienen que durar aunque el juego vaya a pocos FPS).
6. **Minegram.**
7. **Ubicación y mapa con GPS.**
8. **Llamadas y videollamadas** (con Simple Voice Chat): van al final porque son lo más delicado.

Cada fase tiene su propio plan detallado antes de empezarla. Este documento solo concreta la **fase 1**.

### El móvil se va a seguir ampliando

El dueño ha avisado de que el móvil **no se toca una sola vez**: después de las apps de Miscelánea vendrán apps y
funciones nuevas. Por eso, desde la fase 2, el móvil se monta como una **base + apps enchufables**:

- Cada app es una pieza independiente (su pantalla, sus mensajes de red, sus datos guardados y su interruptor en
  la configuración) que se **registra** en el móvil. Añadir una app nueva no obliga a tocar las demás ni la base.
- La base ofrece lo común a todas: la pantalla de inicio con los iconos, la navegación, las notificaciones, el
  guardado en el servidor y las piezas de interfaz compartidas (botones, listas, teclado).
- Los datos guardados llevan número de versión, para poder cambiar una app más adelante sin perder lo que ya
  hay en el servidor.

### Fase 1: base del mod

- Gradle con Fabric Loom, mappings oficiales de Mojang, Java 17, Fabric API.
- `fabric.mod.json` con entrada común y entrada de cliente, separadas: lo de cliente nunca se referencia desde
  el código común.
- Pestaña del creativo **Nova 3**.
- Idiomas: `es_es` y `en_us`.
- Compilación automática en GitHub Actions que deja el `.jar` en cada push.

### Fase 1: peluches del staff

Los 7 de la última versión de Miscelánea (1.3.2): **Nova, Yayi, Aaron, Kyo, Nikki, Doug y Cloud**. Cada uno con su
bloque, su objeto, su modelo y su textura, traídos de Miscelánea. Comportamiento, igual que allí:

- Al colocarlo mira a quien lo pone, en 16 direcciones.
- **Clic derecho**: chilla, cada uno con su tono. Se cansa si abusas (4 niveles, cada vez más grave) y descansa
  solo con el tiempo.
- **Agachado + clic derecho**: abrazo.
- **En la mano, clic derecho**: se lanza, rebota y chilla (entidad propia que vuelve a ser objeto).
- **En la mano, agachado + clic derecho**: te lo pones de gorro.
- **Llevar uno en el inventario o en la cabeza** evita que salgan fantasmas (phantoms).
- Sonidos traídos de Miscelánea: chirrido (3 variantes), abrazo, cansado y "pof".
- Todos son solo de creativo (no tienen receta), como en Miscelánea.

## Lo que se deja al que lo construya

- Las versiones exactas de Loom, Fabric Loader y Fabric API para 1.20.1, comprobadas en el momento.
- La estructura de paquetes (llamada mía: `com.nova3`, un paquete por sistema, código y comentarios en español
  como en Miscelánea).
- El modid (llamada mía: `nova3`).
- Cómo se pasan los eventos de Forge que usan los peluches a sus equivalentes de Fabric.

## Decidido para fases posteriores

- **Nova 3 empieza de cero** (dueño, 2026-12-04): no se traen saldos, chats, fotos ni ningún otro dato de Miscelánea.
  No hace falta ningún conversor ni compatibilidad con sus archivos.
- Herramientas de admin: ronda propia.
