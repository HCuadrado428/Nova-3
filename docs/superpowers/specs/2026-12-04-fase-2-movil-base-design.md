# Nova 3 · Fase 2: el móvil en sí

Fecha: 2026-12-04 · Estado: el dueño pidió seguir sin más preguntas («Dale. Tú sigue»); las decisiones de abajo son
de quien lo construye y se pueden cambiar.

Diseño general: `2026-12-04-nova3-base-peluches-movil-design.md` (fase 2 de 8).

## Qué entra

- **Probar en el juego sin pantalla.** La CI abre el juego de verdad (Xvfb + gráficos por software, con
  `headlesshq/mc-runtime-test`, igual que Miscelánea), recorre el mod sacando capturas y las deja en la rama
  `prueba-<rama>`. Así lo visual se puede mirar sin estar en el PC. Solo se activa con `-Dnova3.prueba=true`.
- **El móvil**: objeto con receta (cobre, panel de cristal, redstone y amatista, como en Miscelánea), carcasa que se
  tiñe con un tinte en la mesa de crafteo (16 colores suaves), se abre con clic derecho o con su tecla (B).
- **La pantalla**: el aparato dibujado a escala entera de píxel, barra de estado, pantalla de inicio con la hora,
  el día, la luna y el tiempo, y los iconos de las apps.
- **Apps de esta fase**: Reloj (hora y alarma), Linterna (ilumina de verdad) y Ajustes (fondo de pantalla).
- **La base para todo lo que viene**: registro de apps, red, datos guardados en el servidor y configuración.

## Qué no entra

- Las demás apps (fases 3 a 8). El tono de llamada de Ajustes llega con las llamadas.
- El móvil en la mano en tercera persona y su animación (necesita playerAnimator): más adelante.
- Los comandos de admin: ronda propia.

## Decisiones

- **Se reaprovecha el arte de Miscelánea** (modelo y textura del objeto, carcasa, marco, fondos y hoja de iconos):
  es del dueño y está bien. **El código se escribe de nuevo.**
- **Apps enchufables.** Una app es: un `AppMovil` en el código común (id y orden), sus acciones de red, su trozo de
  datos guardados y su interruptor en la configuración; y en el cliente, un `AppCliente` (icono, nombre y la vista
  que abre). La pantalla de inicio enseña las que el servidor tiene activas. Añadir una app no toca las demás.
- **Red.** Dos canales para todo el móvil: del cliente al servidor `nova3:movil_accion` (app, acción, datos) y del
  servidor al cliente `nova3:movil_estado` (app, tipo, datos). El servidor valida siempre: que la app exista y esté
  activa, que el jugador lleve un móvil, y el tamaño y los rangos de lo que llega.
- **Datos en el servidor**, por jugador y por app, en `data/nova3_movil.dat`, con número de versión. Se mandan al
  jugador al entrar y cuando cambian. La alarma y el fondo de pantalla se guardan ahí (en Miscelánea eran del
  cliente): así te siguen de un PC a otro y los admins podrán verlos.
- **Configuración** en `config/nova3-servidor.toml`: claves `clave = valor` con un comentario en español encima de
  cada una. Un interruptor por app y los números de la linterna. Si falta una clave se añade sola sin tocar las demás.
- **Linterna.** Bloques de luz invisibles puestos por el servidor, porque es la única forma de que la luz sea de
  verdad y la vea todo el mundo sin mods de luces dinámicas. El bloque es del mod (`nova3:luz`), no `minecraft:light`
  (cambiado tras la revisión): así una luz sin dueño en un chunk que se carga es, seguro, un resto de un cierre
  brusco y se quita sin depender de ningún registro; y estorba lo mínimo (se puede poner cualquier cosa en su sitio,
  el agua pasa, un pistón la atraviesa). Solo se pone en aire, un bloque antes de lo que toca el haz. Se quita al
  apagar, quedarse sin móvil, salir, morir, cambiar de dimensión y parar el servidor.
- **CI**: se lanza solo con `push` (antes compilaba dos veces cada commit de un PR).

## Lo que sería un fracaso

- Luces de la linterna que se quedan puestas para siempre.
- Que un cliente pueda cambiar datos de otro jugador o saltarse un interruptor mandando paquetes a mano.
- Una app nueva que obligue a tocar la pantalla base o las otras apps.
