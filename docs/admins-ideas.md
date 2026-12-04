# Herramientas para admins: ideas apuntadas

Aquí se va apuntando lo que el dueño pide para los admins, tal como lo dice, hasta que toque su ronda de diseño.
No es un diseño: es la lista de la que se partirá.

## Lo que ha dicho el dueño

- **Un panel** (pantalla dentro del juego) para los comandos, en vez de escribirlos. (2026-12-04)
- Desde el panel, **añadir y quitar rangos** con facilidad.
- **Vanish**: que un admin no aparezca como conectado ni se le vea, pero esté ahí. Que **se le vea si está haciendo
  rol** (poder elegir cuándo se le ve).
- **Activar eventos** desde el panel.

## Respuestas del dueño (2026-12-04)

**Panel**
- Se abre con **una tecla**. Solo lo pueden abrir los **op**.

**Rangos**
- No se usa LuckPerms: los rangos son de Nova 3 y se crean y se reparten desde el panel.
- Un rango puede poner una **etiqueta** al jugador.
- Un rango puede dar acceso **solo a partes concretas del panel**. Ejemplo del dueño: los constructores solo pueden
  coger en creativo bloques decorativos o naturales.
- Cualquier op puede dar rangos desde el panel (sin jerarquía entre ops).

**Vanish** (como en el servidor de Nova)
- El admin **se sigue viendo** en el mundo: está ahí.
- No sale en la lista del tabulador, no se ve su nombre encima, no sale el mensaje de entrada ni el de salida, y no
  sale en los minimapas de los clientes.
- Los demás admins sí ven quién está en vanish.
- **Móvil:** sigue saliendo en la agenda, pero nadie puede abrirle un chat nuevo; solo él puede abrir chats. Si ya
  había un chat abierto con él, los demás sí pueden seguir escribiéndole.

**Eventos**
- Comandos para el tiempo (hora y clima) y cosas propias del servidor. Ejemplo del dueño: convertir a un jugador en
  **piñata** y que suelte chuches cuando le pegan.

**Más respuestas (2026-12-04)**
- Bloques por rango: los deciden ellos desde el panel, eligiendo **pestañas enteras del creativo o bloques sueltos de
  una pestaña**.
- Minimapas: no hay un mod fijo. Hay que **intentar taparlos desde el cliente con cualquier minimapa**.

## Dudas apuntadas por quien lo construye

- Minimapas: no existe una forma única que valga para todos los mods. Lo realista es cubrir los más usados (Xaero,
  JourneyMap, VoxelMap) con lo que cada uno permite, y decir claro cuáles quedan cubiertos y cuáles no. Un jugador
  con un cliente modificado siempre podrá ver a quien su juego tiene cerca: el vanish tapa, no es un secreto total.

## Lo que ya queda preparado en el código

- `Config.SERVIDOR.fijar(clave, valor)`: cambiar una opción en caliente (para un futuro `/nova config`).
- Los datos del móvil están en el servidor, por jugador y por app (`DatosMovil`): un admin podrá verlos y cambiarlos.
- Los chats (fase 3) se guardan en el servidor con quién y cuándo: un admin podrá leerlos.
- Interruptor por app en `config/nova3-servidor.toml`.
- **Admins 1 (hecho):** el panel (`com.nova3.admin` y `com.nova3.client.admin`, tecla N) con secciones enchufables
  (`Secciones.registrar` + `PanelRed.alRecibir` + `SeccionesCliente.registrar`; cada una con su interruptor
  `panel.<id>.activa`). El permiso se pregunta en un solo sitio: `Panel.puede(jugador, seccion)`.
- Rangos (`DatosAdmin`, `data/nova3_rangos.dat`): un rango guarda sus secciones y conserva lo que no entiende, así que
  la restricción del creativo por rango puede añadirle datos sin migrar nada. `Rangos.de(jugador)` da el rango.
- `Vanish.esta(uuid)` / `Vanish.esta(jugador)` y `Vanish.ve(quien, aQuien)`: para los chats del móvil («nadie abre un
  chat nuevo con un admin en vanish») y para tapar los minimapas (el cliente ya recibe quién está en vanish:
  `Etiquetas.CLIENTE_VANISH` y `Etiquetas.clienteVeVanish`).
- **Admins 2 (hecho):** creativo por rango (`admin.Creativo`: el rango guarda la lista de objetos ya resuelta por el
  panel, `LimiteCreativo`), la sección Eventos con eventos enchufables (`admin.eventos`: piñata, aviso, cuenta atrás) y
  el vanish en los minimapas desde el cliente (`client.admin.MapasCliente`). Para la moderación que viene: el punto
  único del creativo es `Creativo.limiteDe(jugador)`, y un evento nuevo es una clase y una línea.
- Decisiones de admins 1 que se pueden cambiar: solo los op gestionan rangos (las secciones Jugadores y Rangos son
  `soloOp`); la etiqueta va con el nombre para mostrar y el nombre del tabulador, no con equipos; el vanish quita del
  tabulador con el aviso «listado: no» (la entrada se mantiene para que se vea la piel).

