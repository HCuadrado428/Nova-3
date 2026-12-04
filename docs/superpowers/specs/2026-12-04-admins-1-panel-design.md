# Nova 3 · Admins 1: panel, rangos y vanish

Fecha: 2026-12-04 · Estado: el dueño pidió arrancar ya con dos agentes en paralelo; lo que no viene de él está marcado
como propuesta y se puede cambiar. Notas de partida: `docs/admins-ideas.md`.

## Qué quiere el dueño (dicho por él)

- Un **panel** dentro del juego para no escribir comandos. Se abre con **una tecla** y solo lo abren los **op**.
- **Rangos** propios de Nova 3 (no se usa LuckPerms), creados y repartidos desde el panel. Cualquier op puede darlos.
  Un rango puede poner una **etiqueta** al jugador y puede dar acceso a **partes concretas del panel**.
- **Vanish**: el admin se sigue viendo en el mundo, pero no sale en el tabulador, no se ve su nombre encima, no hay
  mensaje de entrada ni de salida y no sale en los minimapas. Los demás admins sí ven quién está en vanish.
- **Eventos** lanzados desde el panel: hora y clima, y cosas propias (una piñata que suelta chuches).
- Restricción del creativo por rango (pestañas o bloques sueltos elegidos desde el panel).

## Qué entra en esta primera entrega

1. **El panel**: pantalla con secciones enchufables (como las apps del móvil: una sección nueva no toca las demás).
   Tecla propia (propuesta: **N**, se cambia en Controles → Nova 3). El servidor decide qué secciones ve cada uno y
   valida cada acción: un cliente que no es op (ni tiene un rango con permiso) no puede hacer nada mandando paquetes.
2. **Sección Jugadores**: lista de conectados con su rango, y poner o quitar rango a cada uno.
3. **Sección Rangos**: crear, renombrar y borrar rangos; cada rango tiene nombre, etiqueta, color y qué secciones del
   panel puede usar. La etiqueta se ve en el chat, en el tabulador y encima de la cabeza.
4. **Sección Vanish**: un interruptor para uno mismo. Oculta del tabulador, el nombre encima de la cabeza y los
   mensajes de entrada y salida; se guarda (si sales en vanish, vuelves en vanish). Los op y quien tenga la sección
   Vanish ven a los que están en vanish, marcados.
5. **Sección Mundo**: botones de hora (amanecer, mediodía, atardecer, medianoche) y clima (despejado, lluvia, tormenta).

## Qué se deja para la siguiente entrega de admins

- Minimapas (hay que cubrir mod a mod: Xaero, JourneyMap, VoxelMap).
- Restricción del creativo por rango (pestañas y bloques).
- Eventos propios (piñata) y plantillas de eventos.
- Moderación (congelar, silenciar, ver inventario) y todo lo del móvil para admins (leer chats, avisos).
- La regla de vanish en los chats del móvil: la fase 3 deja un punto único («¿puede A abrir chat con B?») y esta
  entrega deja preparado `Vanish.esta(jugador)`; unirlos se hace cuando las dos ramas estén juntas.

## Decisiones de quien lo construye (propuestas)

- Paquetes: `com.nova3.admin` (común) y `com.nova3.client.admin`. Red propia del panel, con el mismo patrón que la
  del móvil (acción C2S validada en el servidor, estado S2C) y el mismo tope por segundo.
- Los rangos y quién tiene cuál se guardan en el servidor, en `data/nova3_rangos.dat`, con versión y pasando por
  `ArchivoSeguro`. El vanish, también en el servidor.
- Un op siempre puede todo. Un rango solo da lo que se le marque. Un jugador tiene como mucho un rango.
- La etiqueta se pone con equipos del marcador solo si no rompe los equipos que ya use el servidor; si no, con el
  nombre para mostrar. (A decidir por quien lo construya tras mirar cómo lo hace el juego en 1.20.1.)
- Vanish en el tabulador: no se manda a los demás la entrada del jugador en la lista, pero sí su entidad. Hay que
  comprobar que el jugador se sigue dibujando sin estar en la lista (la piel depende de esa entrada); si no, se
  mantiene la entrada y se oculta solo en la pantalla del tabulador del cliente con el mod.

## Lo que sería un fracaso

- Que alguien sin permiso pueda darse un rango, entrar en vanish o cambiar la hora mandando paquetes.
- Que un admin en vanish salga en el tabulador o se anuncie al entrar.
- Perder los rangos al reiniciar.
