# Nova 3 · Fase 2: el móvil en sí · Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** El móvil existe, se abre, enseña la pantalla de inicio y trae Reloj, Linterna y Ajustes, sobre una base en la que cada app futura es una pieza enchufable.

**Architecture:** Código común en `com.nova3.movil` (objeto, apps, red, datos, linterna) y `com.nova3.config`; cliente en `com.nova3.client.movil` (pantalla, vistas, apps) y `com.nova3.client.prueba` (prueba en el juego). El servidor manda: valida todo lo que llega y guarda los datos.

**Tech Stack:** el de la fase 1 (Fabric 1.20.1, Fabric API 0.92.12, nombres de Mojang) + `headlesshq/mc-runtime-test@5.0.0` en la CI.

**Spec:** `docs/superpowers/specs/2026-12-04-fase-2-movil-base-design.md`

## Global Constraints

- Las de `CLAUDE.md`. Rama `fase-2-movil`, encima de `fase-1-peluches`.
- Verificación: GameTests (`./gradlew runGametest`, en la CI) para lo de servidor; para lo visual, las capturas de la rama `prueba-fase-2-movil` (`git fetch origin prueba-fase-2-movil` y mirar los PNG).
- Arte reaprovechado de `$MISC/src/main/resources/assets/miscelanea/`: `textures/gui/movil/{carcasa,marco,fondo_0..3,iconos}.png`, `textures/item/movil.png`, `models/item/movil.json`.
- La pantalla del móvil mide 132×228 dentro de un aparato de 148×256 (la pantalla empieza en 8,14).
- Nada de cliente en `src/main`: el objeto abre la pantalla a través de un gancho que rellena el cliente.

## Review Focus

1. Paquetes hechos a mano: app que no existe, app apagada en la configuración, jugador sin móvil, datos fuera de rango o enormes → se ignoran sin tirar al jugador ni al servidor.
2. Luces de la linterna huérfanas: tras apagar, morir, salir, cambiar de dimensión o reiniciar no queda ninguna.
3. La linterna no rompe nada: nunca sustituye un bloque que no sea aire ni quita una luz que no puso ella.
4. Configuración a medio escribir o con valores absurdos: se usan los valores por defecto y el archivo se repara.
5. Datos de una versión futura o corruptos: no se pierden los del resto de jugadores ni se cae el servidor.

---

### Task 1: Probar en el juego

**Files:** Create `src/client/java/com/nova3/client/prueba/PruebaCI.java`; Modify `Nova3Cliente.java`, `.github/workflows/build.yml`.

**Interfaces:** Produces `PruebaCI.registrar()` (solo si `-Dnova3.prueba=true`), `PruebaCI.paso(String nombre, int espera, Runnable accion)` (captura `nombre.png` tras la espera), `PruebaCI.sin(...)` (sin captura), `PruebaCI.enServidor(Consumer<ServerPlayer>)`; rama `prueba-<rama>` con `screenshots/`, `prueba_nova3.txt` y `latest.log`.

- [ ] Trabajo `cliente` en la CI (solo `push`, `needs: build`, `permissions: contents: write`): baja el artefacto `nova3`, Fabric API de Modrinth, lanza `headlesshq/mc-runtime-test@5.0.0` (`mc: 1.20.1`, `modloader: fabric`, `regex: .*fabric.*`, `mc-runtime-test: fabric`, `java: 17`, `-Dnova3.prueba=true`), y empuja capturas y registros a `prueba-<rama>`. Falla si el resumen no acaba en `TODO BIEN`.
- [ ] `PruebaCI`: mantiene `player.tickCount ≤ 60` mientras dura y lo pone a 200 al acabar; cada paso espera al menos 4 fotogramas; apunta `OK`/`FALLO` por paso.
- [ ] Pasos de la fase 1: creativo, pestaña «Nova 3» abierta, los 7 peluches colocados en fila girados, uno cansado, uno de gorro en tercera persona, uno lanzado.
- [ ] Expected: la rama `prueba-fase-2-movil` tiene las capturas y se ven bien (nada morado ni negro).

### Task 2: Configuración, red y datos del móvil

**Files:** Create `src/main/java/com/nova3/config/Config.java`, `src/main/java/com/nova3/movil/{AppMovil,Apps}.java`, `src/main/java/com/nova3/movil/red/MovilRed.java`, `src/main/java/com/nova3/movil/datos/DatosMovil.java`; Test `src/gametest/java/com/nova3/pruebas/MovilPruebas.java`.

**Interfaces:**
- `Config.cargar(Path archivo)`, `Config.bool(String clave)`, `Config.entero(String clave)`; definiciones con `Config.definirBool(clave, porDefecto, comentario)` y `Config.definirEntero(clave, porDefecto, min, max, comentario)`.
- `record AppMovil(String id, int orden)`; `Apps.registrar(AppMovil)` (define también `movil.<id>.activa`), `Apps.todas()`, `Apps.porId(String)`, `Apps.activa(String id)`.
- `MovilRed.ACCION`, `MovilRed.ESTADO` (`ResourceLocation`); `MovilRed.alRecibir(String app, String accion, BiConsumer<ServerPlayer, FriendlyByteBuf>)`; `MovilRed.enviar(ServerPlayer, String app, String tipo, Consumer<FriendlyByteBuf>)`; `MovilRed.despachar(ServerPlayer, String app, String accion, FriendlyByteBuf)` → `boolean` (lo que comprueban las pruebas); `MovilRed.MAX_BYTES = 32768`.
- `DatosMovil.de(MinecraftServer)`, `CompoundTag DatosMovil.app(UUID, String app)` (lo crea vacío si no está), `DatosMovil.cambiado()`; `DatosMovil.VERSION = 1`; `DatosMovil.cargar(CompoundTag)` / `save`.
- `Movil.tieneMovil(Player)` llega en la tarea 3; aquí `MovilRed` usa un `Predicate<ServerPlayer> MovilRed.llevaMovil` que por defecto dice que no.

- [ ] Pruebas: `configEscribeYLee`, `configReparaLoRoto` (valor fuera de rango y línea ilegible → por defecto), `configNoPisaLoDelDueno`; `redRechazaAppDesconocida`, `redRechazaAppApagada`, `redRechazaSinMovil`, `redRechazaDemasiadoGrande`, `redEntregaLoBueno`, `redAguantaUnManejadorQueFalla`; `datosVanYVuelven`, `datosDeVersionFuturaNoSePierden`.
- [ ] Implementar. Expected: CI en `success`.

### Task 3: El objeto, la pantalla y el inicio

**Files:** Create `src/main/java/com/nova3/movil/{Movil,MovilItem,MovilTinteReceta}.java`, `src/client/java/com/nova3/client/movil/{MovilCliente,MovilScreen,Vista,AppCliente,AppsCliente,VistaInicio}.java`, `src/client/java/com/nova3/client/movil/ui/Ui.java`, recursos (modelo, texturas, receta, idiomas); Modify `Pestanas`, `Nova3`, `Nova3Cliente`, `comprobar_recursos.py`, `PruebaCI`.

**Interfaces:**
- `Movil.MOVIL` (`MovilItem`), `Movil.registrar()`, `Movil.tieneMovil(Player)`; `MovilItem.color(ItemStack)`, `MovilItem.colorDeTinte(DyeColor)`, `MovilItem.COLOR_BASE = 0x3A3E46`, `MovilItem.abrirEnCliente` (`IntConsumer`).
- `abstract class Vista` (`dibujar`, `clic`, `rueda`, `tecla`, `tic`, `titulo`), `MovilScreen.abrir(Vista)`, `MovilScreen.atras()`, `MovilScreen.inicio()`; `record AppCliente(AppMovil app, int icono, Supplier<Vista> abrir)`; `AppsCliente.registrar(AppCliente)`.
- `MovilCliente.datos(String app)` (`CompoundTag`), `MovilCliente.accion(String app, String accion, Consumer<FriendlyByteBuf>)`, `MovilCliente.appsActivas`.

- [ ] Pruebas (GameTest): `tinteCambiaElColor` (móvil + tinte rojo → `0xC8363A`), `tinteNoAdmiteDos`, `tieneMovilMiraInventarioYManos`, `alEntrarSeMandanLosDatos` (lo que se enviaría).
- [ ] Capturas: `20_movil_inicio`, `21_movil_rojo`, móvil en la mano y en el inventario.

### Task 4: Reloj y Ajustes

**Files:** Create `src/main/java/com/nova3/movil/apps/{Reloj,Ajustes}.java`, `src/client/java/com/nova3/client/movil/apps/{VistaReloj,VistaAjustes}.java`.

**Interfaces:** acciones `reloj/alarma` (int minuto 0..1439 o -1) y `ajustes/fondo` (int 0..3); datos `reloj{alarma}` y `ajustes{fondo}`.

- [ ] Pruebas: `alarmaSeGuarda`, `alarmaFueraDeRangoSeIgnora`, `fondoSeGuarda`, `fondoFueraDeRangoSeIgnora`. Capturas de las dos apps y del inicio con otro fondo.

### Task 5: Linterna

**Files:** Create `src/main/java/com/nova3/movil/linterna/{Linterna,LucesGuardadas}.java`, `src/client/java/com/nova3/client/movil/apps/VistaLinterna.java`.

**Interfaces:** acción `linterna/poner` (boolean); `Linterna.cambiar(ServerPlayer, boolean)`, `Linterna.encendida(UUID)`, `Linterna.iluminar(ServerPlayer)`, `Linterna.apagar(ServerPlayer)`, `Linterna.limpiarChunk(ServerLevel, ChunkPos)`; configuración `movil.linterna.alcance` (12, de 2 a 32).

- [ ] Pruebas: `linternaPoneLuzDondeMira`, `linternaSigueAlJugador` (la luz vieja se quita), `linternaAlApagarNoDejaNada`, `linternaNoPisaBloques` (mirando a una pared pegada), `linternaNoQuitaLucesAjenas`, `linternaSinMovilSeApaga`, `lucesHuerfanasSeLimpianAlCargar`.
- [ ] Capturas: app encendida y una cueva a oscuras con y sin linterna.

### Task 6: Entrega

- [ ] README, CHANGELOG, `CLAUDE.md` (cómo se añade una app y cómo se mira la rama de capturas). PR `fase-2-movil` → `fase-1-peluches` con las capturas y lo que queda por probar a mano (sonido, dos jugadores, shaders).
