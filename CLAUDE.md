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
- Lo visual (texturas, sonidos, pantallas) solo se comprueba en el juego: déjalo apuntado en el PR.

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
- **El móvil** (cuando llegue) es una base con apps enchufables: una app nueva no toca las demás.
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
