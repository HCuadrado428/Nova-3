# Nova 3 (mod de Fabric 1.20.1)

Mod de Fabric para **Minecraft 1.20.1** (modid `nova3`), hecho para el servidor. Cliente **y** servidor necesitan
el mod. Se inspira en Miscelánea (Forge, https://github.com/HCuadrado428/Miscelanio_Nova), pero **no** es un port
de todo: se avanza poco a poco. El diseño y los planes están en `docs/superpowers/`.

## Toolchain
| | |
|---|---|
| Minecraft / Fabric | 1.20.1 / Loader 0.20.1, Fabric API 0.92.12+1.20.1 (`gradle.properties`) |
| Build | Fabric Loom 1.19 (`net.fabricmc.fabric-loom-remap`), Gradle 9.8.2, código para **Java 17** |
| Mappings | `loom.officialMojangMappings()`: los nombres son los de Mojang (los mismos que en Miscelánea), **no** Yarn |

**Solo hay un target (Fabric 1.20.1).** Nada de Forge, NeoForge ni 1.21+.

## Comandos
- Compilar y probar: `./gradlew clean build runGametest` (el jar queda en `build/libs/`).
- Recursos: `python3 herramientas/comprobar_recursos.py` (no necesita red).
- En la nube **no hay pantalla** y puede no haber red hacia `maven.fabricmc.net`: entonces la puerta es la CI
  (`.github/workflows/build.yml`). Sube la rama y mira el resultado con `gh run watch <id> --exit-status`.
- **Lo visual se mira en las capturas.** La CI abre el juego sin monitor (`client/prueba/PruebaCI` + `Pasos`, solo con
  `-Dnova3.prueba=true`) y deja capturas y registro en la rama `prueba-<rama>`:
  `git fetch origin prueba-<rama> && git show FETCH_HEAD:screenshots/<nombre>.png > /tmp/x.png` y se abre la imagen.
  Cada sistema nuevo añade sus pasos y sus capturas. El sonido y el juego entre dos jugadores no se pueden probar
  así: se dejan apuntados en el PR.

## Estructura y convenciones (síguelas)
- Código, nombres y comentarios **en español**.
- Un paquete por sistema: `com.nova3.<sistema>` (`peluches`, `movil`…). Los registros generales, en `com.nova3.registro`.
- **Cliente aparte:** lo de cliente va en `src/client/java/com/nova3/client/…` y **nunca** se referencia desde `src/main`.
- **Registro:** `Registry.register(BuiltInRegistries.X, Nova3.id("nombre"), objeto)`. Cada sistema tiene un
  `registrar()` estático que se llama desde `Nova3.onInitialize()` (o desde `Nova3Cliente` si es de cliente).
- **Pruebas:** GameTests en `src/gametest` (mod aparte `nova3-gametest`, no va en el jar). Primero la prueba que
  falla, luego el código. Cada clase de pruebas se apunta en `src/gametest/resources/fabric.mod.json`.
- **Idiomas:** toda clave nueva va en `assets/nova3/lang/es_es.json` **y** `en_us.json`.
- **Datos (1.20.1):** carpetas en plural: `loot_tables/`, `recipes/`, `tags/items/`, `advancements/`.
- **Modelos:** `"render_type"` en un modelo es de Forge y aquí no hace nada: la capa se pone por código en el cliente
  (`BlockRenderLayerMap`).
- **El móvil** es una base con apps enchufables: una app nueva no toca la pantalla ni las demás apps. Para añadir una:
  1. común: `Apps.registrar(new AppMovil("mi_app", orden))` (con eso ya tiene su interruptor `movil.mi_app.activa`),
     sus acciones con `MovilRed.alRecibir("mi_app", "accion", ...)` (**valida siempre** rangos y tamaños: lo que manda
     un cliente no es de fiar) y sus datos en `DatosMovil.de(servidor).app(jugador, "mi_app")` + `cambiado()` +
     `Movil.enviarDatos(jugador, "mi_app")`;
  2. cliente: una `Vista` y `AppsCliente.registrar(new AppCliente(app, Ui.APP_X, MiVista::new))`; pide cosas con
     `MovilCliente.accion(...)` y lee lo guardado con `MovilCliente.datos("mi_app")`;
  3. idiomas (`movil.nova3.app.mi_app`), pruebas (GameTests de sus acciones) y pasos en `client/prueba/Pasos.java`.
  Mira `Reloj` + `VistaReloj` como ejemplo.
- **El panel de admins** (`com.nova3.admin` y `com.nova3.client.admin`) es otra base con piezas enchufables. Para
  añadir una **sección**:
  1. común: `Secciones.registrar(new Seccion("mi_seccion", orden, soloOp))` (con eso ya tiene su interruptor
     `panel.mi_seccion.activa` y, si no es solo de op, se puede marcar en un rango) y sus acciones con
     `PanelRed.alRecibir("mi_seccion", "accion", ...)`: solo llegan si el jugador es op o su rango da la sección
     (`Panel.puede`), pero **valida siempre** lo que traen (`Rangos.limpiar` para textos, rangos y topes para números);
  2. cliente: una `VistaPanel` y `SeccionesCliente.registrar(new SeccionCliente(seccion, MiVista::new))`; pide cosas
     con `PanelCliente.accion(...)` y recibe con `PanelCliente.alRecibir(...)`. El panel se ve como una pantalla del
     juego: la vista crea **widgets de vanilla** (`Button`, `EditBox`, `CycleButton.onOffBuilder`, `PanelUi.Lista`)
     en `iniciar()` con `anadir(...)` (sus botones de abajo con `botonPie`, si `usaPie()`), dibuja el resto en
     `dibujar` con la letra del juego (`PanelUi.texto`, colores `PanelUi.BLANCO/GRIS/VERDE…`) y llama a `rehacer()`
     cuando cambia lo que enseña; nada de rectángulos ni de la paleta del móvil;
  3. idiomas (`panel.nova3.seccion.mi_seccion`), GameTests de sus acciones (que sin permiso no hagan nada) y pasos con
     capturas en `client/prueba/Pasos.java`. No se toca `PanelScreen` ni las demás secciones.
  Nada de mandar listas enteras: resúmenes en `Panel.sincronizar` y lo demás, cuando la vista lo pide (`pedir_…`).
  Un **evento** de la sección Eventos es aún menos: una clase que implemente `admin.eventos.Evento`, una línea en
  `Eventos.registrar()` y, en el cliente, `EventosCliente.registrar(new EventoCliente(...))` con su vista.
- **Configuración:** `Config.SERVIDOR.definirBool/definirEntero(clave, …, comentario en español)` al registrar el
  sistema; se lee con `bool`/`entero`. Archivo: `config/nova3-servidor.toml`.
- **No se traen** las canciones con copyright de Miscelánea.

## Ramas y registro de cambios
- `main` = lo que se juega. Trabaja en una rama de tema y abre un PR; no subas directo a `main` salvo que se pida.
- Todo cambio visible para el jugador se apunta en `CHANGELOG.md` (frase en negrita con el nombre y explicación
  para jugadores) y, si hace falta, en el `README.md`.

## Reglas de oro
1. **No inventes APIs.** Esto es 1.20.1: nada de `Identifier`, data components, `CustomPacketPayload` ni `setId`.
   Si dudas, mira las fuentes (`./gradlew genSources`) o el código de Miscelánea.
2. Antes de crear algo, mira si en Miscelánea ya había algo parecido y qué fallaba.
3. Un cambio no está terminado hasta que la compilación y las pruebas pasan.
