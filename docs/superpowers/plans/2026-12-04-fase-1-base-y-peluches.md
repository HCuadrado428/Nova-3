# Nova 3 · Fase 1: base del mod y peluches del staff · Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Dejar Nova 3 como un mod de Fabric 1.20.1 que compila y arranca solo, con los 7 peluches del staff funcionando igual que en Miscelánea 1.3.2.

**Architecture:** Mod de Fabric puro con los nombres oficiales de Mojang y el código partido en `main` (común/servidor) y `client`, de modo que el servidor dedicado no pueda cargar nada de cliente. Un paquete por sistema (`com.nova3.<sistema>`). Los peluches se **portan** desde Miscelánea (misma lógica, mismos números); solo se reescribe lo que era de Forge. Las pruebas de comportamiento son GameTests en un servidor sin pantalla; las de recursos, un script de Python.

**Tech Stack:** Minecraft 1.20.1 · Fabric Loader 0.20.1 · Fabric API 0.92.12+1.20.1 · Fabric Loom 1.19 (`net.fabricmc.fabric-loom-remap`) · Gradle 9.8.2 · Java 17 de destino (JDK 25 para ejecutar Gradle en la CI) · GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-04-nova3-base-peluches-movil-design.md`

## Global Constraints

- Modid `nova3`, paquete raíz `com.nova3`. Código, nombres y comentarios **en español**.
- Solo Fabric, solo 1.20.1. Mappings `loom.officialMojangMappings()`. **No inventes APIs**: nada de `Identifier`, data components ni `setId` (son de versiones posteriores). Si dudas de una firma, mírala en las fuentes (`./gradlew genSources`) o en el código de Miscelánea, que usa los mismos nombres.
- Lo de cliente vive en `src/client` y nunca se referencia desde `src/main`.
- Fuente del port: `https://github.com/HCuadrado428/Miscelanio_Nova` (rama `main`, versión 1.3.2). En este plan, `$MISC` es la raíz de un clon de ese repo. **No** se traen las canciones de `assets/miscelanea_canciones`, la vitrina, el osito `peluche` ni los logros.
- Idiomas: toda clave nueva va en `es_es.json` **y** `en_us.json`.
- Los 7 peluches, en este orden (el índice decide el tono de cada uno): `doug, nikki, aaron, nova, yayi, cloud, kyo`.
- **Verificación.** El entorno de la nube no llega a `maven.fabricmc.net` ni a Maven Central, así que Gradle **no** se puede ejecutar ahí. La puerta es la CI: `git push` y luego
  `gh run watch "$(gh run list --branch <rama> --limit 1 --json databaseId -q '.[0].databaseId')" --exit-status` (pasa si sale con 0). Si el entorno sí tiene red, usa además `./gradlew clean build runGametest` en local. El script de recursos sí se ejecuta en local siempre.
- Ramas: la tarea 1 va a `main` (el repo está vacío). Las tareas 2 a 6 van en la rama `fase-1-peluches` y terminan en un PR.
- Cada commit termina con las líneas de atribución que indique la sesión.

## Review Focus

1. **Peluche en la mano secundaria** y los fantasmas: quien lo lleva ahí espera que cuente (en Miscelánea no contaba). → prueba en la tarea 5.
2. **Peluche agotado** (cansancio 3) al que se deja en paz: tiene que volver a 0 él solo, no quedarse grave para siempre. → prueba en la tarea 3.
3. **Peluche lanzado**: al caer tiene que ser el mismo peluche (no el primero de la lista), también si el mundo se guarda con él en el aire, y de un montón solo se gasta uno. → pruebas en la tarea 4.
4. **Romper el bloque** (también cansado): devuelve ese peluche, limpio. → prueba en la tarea 3.
5. **Servidor dedicado**: no puede caerse por cargar clases de cliente. → lo garantizan `splitEnvironmentSourceSets()` y que los GameTests arrancan un servidor de verdad (tarea 1).

---

### Task 1: Esqueleto del mod y CI

**Files:**
- Create: `build.gradle`, `gradle.properties`, `settings.gradle`, `gradlew`, `gradlew.bat`, `gradle/wrapper/*`, `.gitignore`
- Create: `src/main/resources/fabric.mod.json`, `src/main/resources/assets/nova3/lang/{es_es,en_us}.json`
- Create: `src/main/java/com/nova3/Nova3.java`, `src/client/java/com/nova3/client/Nova3Cliente.java`
- Create: `src/gametest/resources/fabric.mod.json`, `src/gametest/java/com/nova3/pruebas/BasePruebas.java`
- Create: `.github/workflows/build.yml`, `CLAUDE.md`, `README.md`, `CHANGELOG.md`

**Interfaces:**
- Produces: `Nova3.MODID = "nova3"`, `Nova3.LOG` (slf4j), `static ResourceLocation Nova3.id(String ruta)`; `Nova3 implements ModInitializer`; `Nova3Cliente implements ClientModInitializer`. Tarea de Gradle `runGametest`.

- [ ] **Step 1: Partir de la plantilla oficial.** Clona `https://github.com/FabricMC/fabric-example-mod` (rama `1.20.1`) y copia `build.gradle`, `gradle.properties`, `settings.gradle`, `gradlew`, `gradlew.bat`, `gradle/` y `.gitignore`. Ya trae Loom `1.19-SNAPSHOT` con `net.fabricmc.fabric-loom-remap`, Gradle 9.8.2, `loom.officialMojangMappings()`, `splitEnvironmentSourceSets()` y `options.release = 17`: no lo cambies. No copies los mixins de ejemplo ni `maven-publish`.

- [ ] **Step 2: Ajustar `gradle.properties` y `build.gradle`.** `group=com.nova3`, `version=0.1.0`, `archivesBaseName`/`base.archivesName = "nova3"`, `fabric_api_version=0.92.12+1.20.1`, `loader_version=0.20.1`; en `loom.mods` el id pasa a `"nova3"`. Añade a `build.gradle` el conjunto de fuentes y la ejecución de pruebas:

```groovy
sourceSets {
	gametest {
		compileClasspath += sourceSets.main.compileClasspath + sourceSets.main.output
		runtimeClasspath += sourceSets.main.runtimeClasspath + sourceSets.main.output
	}
}
loom {
	mods { "nova3-gametest" { sourceSet sourceSets.gametest } }
	runs {
		gametest {
			server()
			name "Game Test"
			source sourceSets.gametest
			vmArg "-Dfabric-api.gametest"
			vmArg "-Dfabric-api.gametest.report-file=${layout.buildDirectory.get()}/junit.xml"
			runDir "build/gametest"
		}
	}
}
```

- [ ] **Step 3: `fabric.mod.json` (main).** `id: nova3`, `name: "Nova 3"`, `version: ${version}`, `environment: "*"`, `license: "All-Rights-Reserved"`, entradas `main: com.nova3.Nova3` y `client: com.nova3.client.Nova3Cliente`, sin `mixins`, `depends`: `fabricloader >=0.20.1`, `minecraft ~1.20.1`, `java >=17`, `fabric-api *`. El de `src/gametest/resources`: `id: nova3-gametest`, entrada `"fabric-gametest": ["com.nova3.pruebas.BasePruebas"]`, `depends: { "nova3": "*" }`.

- [ ] **Step 4: Escribir la prueba que falla** en `BasePruebas implements FabricGameTest`:

```java
@GameTest(template = EMPTY_STRUCTURE)
public void modCargado(GameTestHelper h) {
    if (!FabricLoader.getInstance().isModLoaded("nova3")) h.fail("nova3 no está cargado");
    if (!Nova3.id("x").toString().equals("nova3:x")) h.fail("Nova3.id no usa el modid");
    h.succeed();
}
```

- [ ] **Step 5: Implementar `Nova3` y `Nova3Cliente`.** `onInitialize()` solo escribe una línea en el registro; `onInitializeClient()` vacío por ahora. Idiomas con una sola clave: `"itemGroup.nova3.principal": "Nova 3"` en los dos.

- [ ] **Step 6: CI** `.github/workflows/build.yml`, `on: [push, pull_request]`, `ubuntu-24.04`: checkout → `gradle/actions/wrapper-validation` → `actions/setup-java` (microsoft, 25) → `python3 herramientas/comprobar_recursos.py` **solo si el archivo existe** → `./gradlew clean build runGametest` → subir `build/libs/` y `build/junit.xml` como artefactos (`if: always()` para el informe). Si el servidor de pruebas se para pidiendo el EULA, añade antes un paso que escriba `eula=true` en `build/gametest/eula.txt`.

- [ ] **Step 7: `CLAUDE.md`, `README.md`, `CHANGELOG.md`.** `CLAUDE.md`: las restricciones globales de este plan en forma de convenciones del repo (toolchain, paquetes, español, idiomas, cliente aparte, cómo se verifica, ramas). `README.md`: qué es Nova 3, instalación (Fabric Loader + Fabric API, cliente y servidor) y cómo compilar. `CHANGELOG.md`: sección `0.1.0` vacía.

- [ ] **Step 8: Commit y push a `main`; comprobar la CI.**

```bash
git add -A && git commit -m "Esqueleto del mod: Fabric 1.20.1, CI y pruebas"
git push -u origin main
```
Expected: la ejecución de `main` termina en `success` y el informe tiene `modCargado` aprobado. Después: `git switch -c fase-1-peluches`.

---

### Task 2: Recursos de los peluches

**Files:**
- Create: `herramientas/comprobar_recursos.py`
- Create (copiados): `src/main/resources/assets/nova3/{blockstates,models/block,models/item,textures/block,sounds}/…`, `src/main/resources/assets/nova3/sounds.json`, `src/main/resources/data/nova3/loot_tables/blocks/peluche_*.json`
- Modify: `src/main/resources/assets/nova3/lang/{es_es,en_us}.json`

**Interfaces:**
- Produces: para cada nombre `n`: blockstate `nova3:peluche_<n>` (propiedad `rotation` 0..15), modelos `block/peluche_<n>{,_22,_45,_m22}`, modelo de objeto, textura `block/peluche_<n>` y tabla de botín. Sonidos `nova3:pel_chirrido`, `pel_abrazo`, `pel_cansado`, `pel_pof`. Claves de idioma de la lista del paso 3.

- [ ] **Step 1: Escribir `herramientas/comprobar_recursos.py`** (solo biblioteca estándar; sale con 1 y lista todos los fallos). Comprueba, para los 7 nombres: que existen y son JSON válido el blockstate, los 4 modelos de bloque, el modelo de objeto y la tabla de botín; que el blockstate tiene 16 casos y todo modelo que nombra existe; que cada textura que nombra un modelo existe como PNG; que la tabla de botín suelta `nova3:peluche_<n>`. Además: `sounds.json` tiene los 4 eventos y cada `.ogg` que nombra existe; `es_es.json` y `en_us.json` tienen **las mismas claves** y entre ellas todas las del paso 3; y la cadena `miscelanea` no aparece en ningún archivo de `src/main/resources`.

- [ ] **Step 2: Ejecutarlo y ver que falla.** Run: `python3 herramientas/comprobar_recursos.py` → Expected: FAIL (faltan todos los archivos).

- [ ] **Step 3: Traer los recursos.**

```bash
O=$MISC/src/main/resources; D=src/main/resources
mkdir -p $D/assets/nova3/{blockstates,models/block,models/item,textures/block,sounds} $D/data/nova3/loot_tables/blocks
for n in doug nikki aaron nova yayi cloud kyo; do
  cp $O/assets/miscelanea/blockstates/peluche_$n.json $D/assets/nova3/blockstates/
  cp $O/assets/miscelanea/models/block/peluche_${n}{,_22,_45,_m22}.json $D/assets/nova3/models/block/
  cp $O/assets/miscelanea/models/item/peluche_$n.json $D/assets/nova3/models/item/
  cp $O/assets/miscelanea/textures/block/peluche_$n.png $D/assets/nova3/textures/block/
  cp $O/data/miscelanea/loot_tables/blocks/peluche_$n.json $D/data/nova3/loot_tables/blocks/
done
cp $O/assets/miscelanea/sounds/pel_*.ogg $D/assets/nova3/sounds/
grep -rlI 'miscelanea:' $D | xargs sed -i 's/miscelanea:/nova3:/g'
sed -i '/"render_type"/d' $D/assets/nova3/models/block/peluche_*.json
```
`"render_type"` es una extensión de Forge: en Fabric la capa se pone por código (tarea 3). `sounds.json`: las cuatro entradas `pel_*` de Miscelánea, con el espacio de nombres y los subtítulos en `nova3`. Idiomas (textos tal cual de Miscelánea): `block.nova3.peluche_<n>` («Peluche de Doug» / «Doug Plushie»…), `tooltip.nova3.peluche.ayuda1`, `.ayuda2`, `.ayuda3` (los tres textos de `block.miscelanea.peluche_nova.ayuda*`, una sola vez para todos), `subtitles.nova3.pel_chirrido|pel_abrazo|pel_cansado|pel_pof` y `entity.nova3.peluche_vuelo` («Peluche lanzado» / «Thrown Plushie»).

- [ ] **Step 4: Ejecutarlo y ver que pasa.** Run: `python3 herramientas/comprobar_recursos.py` → Expected: `OK` y salida 0.

- [ ] **Step 5: Commit.** `git commit -m "Recursos de los peluches del staff y comprobador de recursos"`

---

### Task 3: El peluche como bloque y como objeto

**Files:**
- Create: `src/main/java/com/nova3/registro/Sonidos.java`, `src/main/java/com/nova3/registro/Pestanas.java`
- Create: `src/main/java/com/nova3/peluches/{Peluches,PeluchePersonaBlock,PeluchePersonaItem}.java`
- Create: `src/client/java/com/nova3/client/peluches/PeluchesCliente.java`
- Modify: `Nova3.java`, `Nova3Cliente.java`, `src/gametest/resources/fabric.mod.json`
- Test: `src/gametest/java/com/nova3/pruebas/PeluchesPruebas.java`

**Interfaces:**
- Consumes: `Nova3.id(String)`; recursos y claves de la tarea 2.
- Produces:
  - `Sonidos.PEL_CHIRRIDO`, `PEL_ABRAZO`, `PEL_CANSADO`, `PEL_POF` (`SoundEvent`, ya registrados al cargar la clase) y `static void Sonidos.registrar()`.
  - `Peluches.NOMBRES` (`String[]`, el orden global), `Map<String, PeluchePersonaBlock> Peluches.BLOQUES`, `Map<String, PeluchePersonaItem> Peluches.OBJETOS` (`LinkedHashMap`), `static String Peluches.id(String nombre)` → `"peluche_" + nombre`, `static void Peluches.registrar()`.
  - `PeluchePersonaBlock(BlockBehaviour.Properties, int indice)` con `ROTACION` (`BlockStateProperties.ROTATION_16`) y `CANSANCIO` (`IntegerProperty` `"cansancio"` 0..3); `PeluchePersonaItem(Block, Item.Properties, int indice) extends BlockItem implements Equipable`, con `int indice()`.
  - `Pestanas.PRINCIPAL` (`ResourceKey<CreativeModeTab>`, id `nova3:principal`) y `static void Pestanas.registrar()`.
  - `static void PeluchesCliente.registrar()`.

- [ ] **Step 1: Escribir las pruebas que fallan** en `PeluchesPruebas implements FabricGameTest` (añádela a `fabric-gametest` del `fabric.mod.json` de pruebas). Ayudante `BlockPos poner(GameTestHelper h, String nombre, int cansancio)`: suelo de piedra en `(1,1,1)` y el peluche encima con ese cansancio; devuelve `(1,2,1)`. `apretar` = `h.useBlock(pos, h.makeMockPlayer())`; para abrazar, el jugador simulado con `setShiftKeyDown(true)`.

```java
@GameTest(template = EMPTY_STRUCTURE) apretarCansa:        // 1 clic → CANSANCIO == 1
@GameTest(template = EMPTY_STRUCTURE) noPasaDeTres:        // 6 clics → CANSANCIO == 3, sin excepción
@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 700)
agotadoSeRecuperaDelTodo:                                  // empieza en 3, 1 clic; h.succeedWhen(CANSANCIO == 0)
@GameTest(template = EMPTY_STRUCTURE) abrazoDescansaYCura: // empieza en 2; abrazo → CANSANCIO == 0 y el jugador
                                                           // tiene MobEffects.REGENERATION (amplificador 0, duración ≤ 100)
@GameTest(template = EMPTY_STRUCTURE) alRomperloSuelta:    // empieza en 2; level.destroyBlock(pos, true) →
                                                           // h.assertItemEntityPresent(OBJETOS.get("kyo"), pos, 2)
@GameTest(template = EMPTY_STRUCTURE) seLlevaDeGorro:      // para los 7: Equipable.get(new ItemStack(obj))
                                                           //   .getEquipmentSlot() == EquipmentSlot.HEAD
@GameTest(template = EMPTY_STRUCTURE) estanLosSiete:       // BLOQUES y OBJETOS tienen 7, en el orden de NOMBRES,
                                                           // y BuiltInRegistries.BLOCK.getKey(b) == nova3:peluche_<n>
```

- [ ] **Step 2: Subir y ver que falla.** Push de la rama → Expected: la CI falla al compilar (`Peluches` no existe).

- [ ] **Step 3: Implementar `Sonidos`.** Cada evento: `Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id))`.

- [ ] **Step 4: Portar `PeluchePersonaBlock` y `PeluchePersonaItem`** desde `$MISC/src/main/java/com/miscelanea/feria/`, con la **misma lógica y los mismos números** (forma, `DESCANSO = 200`, volúmenes, tonos, partículas, regeneración 100 tics). Cambios y solo estos: paquete `com.nova3.peluches`; `ModSounds.X.get()` → `Sonidos.X`; fuera las llamadas a `LogrosMiscelanea`; `javax.annotation.Nullable` → `org.jetbrains.annotations.Nullable`; la descripción usa las tres claves `tooltip.nova3.peluche.ayudaN`; en `PeluchePersonaItem.use`, **en esta tarea** solo queda la rama de agachado (gorro) y de pie devuelve `InteractionResultHolder.pass` (el lanzamiento llega en la tarea 4).

- [ ] **Step 5: Implementar `Peluches.registrar()` y `Pestanas`.** Por cada nombre, con su índice: bloque con `BlockBehaviour.Properties.of().mapColor(MapColor.WOOL).strength(0.5F).sound(SoundType.WOOL).noOcclusion()` y objeto con `new Item.Properties().rarity(Rarity.RARE)`, registrados en `BuiltInRegistries.BLOCK` / `ITEM` con `Nova3.id(Peluches.id(n))`. Pestaña con `FabricItemGroup.builder()`: título `itemGroup.nova3.principal`, icono el peluche de Nova, contenido los 7 en orden. `Nova3.onInitialize()` llama, en este orden, a `Sonidos.registrar()`, `Peluches.registrar()`, `Pestanas.registrar()`.

- [ ] **Step 6: Implementar `PeluchesCliente.registrar()`**: `BlockRenderLayerMap.INSTANCE.putBlock(bloque, RenderType.cutout())` para los 7 (sustituye al `render_type` del modelo de Forge). Llamarlo desde `Nova3Cliente`.

- [ ] **Step 7: Subir y ver que pasa.** Expected: CI en `success`, las 7 pruebas nuevas y `modCargado` aprobadas.

- [ ] **Step 8: Commit.** `git commit -m "Peluches del staff: bloque, objeto, sonidos y pestaña"`

---

### Task 4: Lanzar el peluche

**Files:**
- Create: `src/main/java/com/nova3/peluches/PelucheVueloEntity.java`
- Modify: `Peluches.java`, `PeluchePersonaItem.java`, `src/client/java/com/nova3/client/peluches/PeluchesCliente.java`
- Test: `src/gametest/java/com/nova3/pruebas/PeluchesPruebas.java`

**Interfaces:**
- Consumes: `Peluches.OBJETOS`, `PeluchePersonaItem.indice()`, `Sonidos.PEL_CHIRRIDO`, `Sonidos.PEL_POF`.
- Produces: `EntityType<PelucheVueloEntity> Peluches.VUELO` (id `nova3:peluche_vuelo`); `PelucheVueloEntity(EntityType<? extends PelucheVueloEntity>, Level)` y `PelucheVueloEntity(Level, LivingEntity lanzador, int variante)`, `extends ThrowableItemProjectile`.

- [ ] **Step 1: Escribir las pruebas que fallan.**

```java
@GameTest(template = EMPTY_STRUCTURE) lanzarCreaElPelucheEnVuelo:
// jugador simulado con 3 peluches de Kyo en la mano; OBJETOS.get("kyo").use(level, jugador, MAIN_HAND)
// → hay una entidad Peluches.VUELO cuyo getItem() es peluche_kyo con cantidad 1, y en la mano quedan 2
@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200) alCaerVuelveASerElMismo:
// suelo de piedra 3×3 en y=1; se suelta un VUELO de Yayi desde y=4 con velocidad (0,-0.3,0)
// → h.succeedWhen: no queda ningún VUELO y hay un ItemEntity de peluche_yayi
@GameTest(template = EMPTY_STRUCTURE) seGuardaEnPlenoVuelo:
// VUELO de Cloud: saveWithoutId(tag) y load(tag) en una entidad nueva → getItem() es peluche_cloud
@GameTest(template = EMPTY_STRUCTURE) noHaceDano:
// un VUELO choca contra una vaca (velocidad hacia ella) → tras 20 tics la vaca tiene la vida completa
```

- [ ] **Step 2: Subir y ver que falla.** Expected: la CI falla al compilar (`Peluches.VUELO` no existe).

- [ ] **Step 3: Portar `PelucheVueloEntity`** desde `$MISC/.../feria/PelucheVueloEntity.java`, con los mismos números (`REBOTE = 0.45`, `REBOTES = 3`, gravedad `0.045F`, tope de 600 tics, tonos y volúmenes). Cambios: paquete; `ModEntities.PELUCHE_VUELO.get()` → `Peluches.VUELO`; `ModSounds` → `Sonidos`; `getDefaultItem()` devuelve `Peluches.OBJETOS.get(Peluches.NOMBRES[0])`.

- [ ] **Step 4: Registrar el tipo** en `Peluches.registrar()`, después de los objetos: `EntityType.Builder.<PelucheVueloEntity>of(PelucheVueloEntity::new, MobCategory.MISC).sized(0.4F, 0.4F).clientTrackingRange(8).updateInterval(1).noSummon().build("peluche_vuelo")`, en `BuiltInRegistries.ENTITY_TYPE`.

- [ ] **Step 5: Completar `PeluchePersonaItem.use`** con la rama de pie de Miscelánea (sonido, crear la entidad con `setItem(st.copyWithCount(1))`, `shootFromRotation(j, j.getXRot(), j.getYRot(), 0.0F, 0.7F, 1.0F)`, estadística, y gastar uno si no es creativo), sin el logro.

- [ ] **Step 6: Cliente.** En `PeluchesCliente.registrar()`: `EntityRendererRegistry.register(Peluches.VUELO, ThrownItemRenderer::new)`.

- [ ] **Step 7: Subir y ver que pasa.** Expected: CI en `success` con las 4 pruebas nuevas aprobadas.

- [ ] **Step 8: Commit.** `git commit -m "Peluches: se lanzan, rebotan y vuelven a ser objeto"`

---

### Task 5: Con un peluche encima no salen fantasmas

**Files:**
- Create: `src/main/java/com/nova3/peluches/PelucheEventos.java`
- Modify: `Peluches.java`, `Nova3.java`
- Test: `src/gametest/java/com/nova3/pruebas/PeluchesPruebas.java`

**Interfaces:**
- Produces: `static boolean Peluches.esPeluche(ItemStack)`, `static boolean Peluches.llevaPeluche(Player)`, `static void PelucheEventos.registrar()`, `static void PelucheEventos.tranquilizar(ServerPlayer)`.

- [ ] **Step 1: Escribir la prueba que falla.**

```java
@GameTest(template = EMPTY_STRUCTURE) llevaPelucheMiraTodoElCuerpo:
// jugador simulado vacío → false; con un peluche en una casilla del inventario → true;
// solo en la cabeza → true; solo en la mano secundaria → true; con una manzana → false
```

- [ ] **Step 2: Subir y ver que falla.** Expected: la CI falla al compilar (`llevaPeluche` no existe).

- [ ] **Step 3: Implementar.** `esPeluche`: pila no vacía cuyo objeto es `PeluchePersonaItem`. `llevaPeluche`: mira `getInventory().items`, la cabeza y la mano secundaria. `tranquilizar(j)`: si `llevaPeluche(j)` y `Stats.CUSTOM.get(Stats.TIME_SINCE_REST)` es mayor que 0, lo pone a 0. `PelucheEventos.registrar()`: `ServerTickEvents.END_SERVER_TICK`, y para cada jugador conectado, una vez cada 100 tics (`j.tickCount % 100 == 0`), llama a `tranquilizar`. Llamar a `PelucheEventos.registrar()` desde `Nova3.onInitialize()`.

- [ ] **Step 4: Subir y ver que pasa.** Expected: CI en `success`.

- [ ] **Step 5: Commit.** `git commit -m "Peluches: con uno encima no salen fantasmas"`

---

### Task 6: Entrega de la fase 1

**Files:**
- Modify: `README.md`, `CHANGELOG.md`

- [ ] **Step 1: Documentar.** `CHANGELOG.md`, sección `0.1.0`, con el estilo de Miscelánea (negrita con el nombre y explicación para jugadores): los peluches del staff y cómo se usan. `README.md`: sección «Peluches del staff» con los 7 nombres y los controles.

- [ ] **Step 2: Commit, push y PR** de `fase-1-peluches` a `main`. La descripción lleva esta lista para probar **en el juego**, que es lo que los GameTests no ven:
  - los 7 salen en la pestaña «Nova 3», con su textura (nada morado ni negro) y su descripción en español e inglés;
  - colocados, miran al jugador y se ven bien girados en las 16 direcciones, con los huecos transparentes;
  - suenan al apretarlos (cada uno en su tono, cada vez más grave) y al abrazarlos, con subtítulos;
  - de gorro se ven en la cabeza, en primera y tercera persona;
  - lanzados, se ve el objeto volando, rebota y se puede recoger;
  - en un servidor dedicado con dos jugadores, el otro lo ve y lo oye todo igual.

- [ ] **Step 3: Comprobar la CI del PR.** Expected: `success`; el `.jar` está en los artefactos de la ejecución.
