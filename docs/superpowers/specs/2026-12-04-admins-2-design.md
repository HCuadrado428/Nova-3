# Nova 3 · Admins 2: creativo por rango, eventos y minimapas

Fecha: 2026-12-04 · Estado: el dueño pidió seguir en paralelo («Dale. Recuerda mejorar»). Lo que no viene de él está
marcado como propuesta. Sus palabras: `docs/admins-ideas.md`. Primera entrega: `2026-12-04-admins-1-panel-design.md`.

## Qué quiere el dueño (dicho por él)

- **Creativo por rango**: desde el panel se decide qué puede coger en creativo cada rango, eligiendo **pestañas
  enteras del creativo o bloques sueltos de una pestaña**. Ejemplo: los constructores solo bloques decorativos o
  naturales.
- **Eventos** desde el panel, con **botones** (como los de la hora y el clima). Ejemplo: convertir a un jugador en
  **piñata** y que suelte chuches cuando le pegan.
- **Minimapas**: que quien está en vanish no salga, intentándolo desde el cliente con cualquier minimapa.

## Qué entra

1. **Creativo por rango.** En la sección Rangos, cada rango tiene una lista de lo que puede coger en creativo:
   pestañas enteras y objetos sueltos. Un rango sin lista no tiene límite (como hoy). **Lo decide el servidor**: si
   un jugador con rango limitado intenta sacar del creativo algo que no está en su lista, no lo obtiene (no basta con
   esconder pestañas en el cliente). En el cliente, además, las pestañas y objetos no permitidos no se muestran. Los
   op no tienen límite. El panel necesita un selector cómodo: lista de pestañas con interruptor y, dentro de cada
   una, sus objetos para marcar sueltos.
2. **Sección Eventos**, con botones:
   - **Piñata**: se elige un jugador conectado y se convierte en piñata durante un tiempo (propuesta: 60 s, con
     cuenta atrás visible). Mientras lo es, cada golpe de otro jugador le hace soltar «chuches» y no le hace daño; se
     nota que es piñata (propuesta: brillo y partículas de confeti). Las chuches: propuesta, objetos de comida dulce
     del juego (galleta, tarta de calabaza, bayas dulces, manzana dorada de vez en cuando), de una lista en la
     configuración. Se puede parar antes desde el panel. Un jugador en vanish no puede ser piñata.
   - **Aviso a todos**: un texto corto que sale en grande en pantalla a todos los conectados.
   - **Cuenta atrás**: N segundos visibles para todos.
   - La sección queda hecha para añadir más eventos sin tocar los anteriores (un registro de eventos, como las
     secciones del panel).
3. **Minimapas.** Tapar a quien está en vanish en los minimapas más usados, desde el cliente y sin depender de que
   el servidor lleve esos mods: **Xaero's Minimap / World Map**, **JourneyMap** y **VoxelMap**, cada uno con lo que
   permita (su API, o un mixin opcional que solo se aplica si ese mod está instalado). Si con alguno no se puede
   hacer de forma limpia, se deja sin cubrir y se dice. Nunca debe impedir arrancar el juego si el minimapa no está
   o cambia de versión.
4. **Arreglos pendientes de la primera entrega** (los dejó la revisión):
   - poder quitar el rango a jugadores desconectados (lista de quién tiene cada rango);
   - no mandar la marca «(vanish)» en el nombre del tabulador a quien no puede verla, y ocultar al admin que entra en
     vanish desde el primer momento (sin el instante en que se le ve);
   - mensajes y nombres hechos solo de espacios raros o caracteres invisibles: no valen (etiquetas y nombres de rango);
   - documentar en `CLAUDE.md` cómo se añade una sección al panel.

## Qué no entra

- Moderación (congelar, silenciar, ver inventarios) y lo del móvil para admins (leer chats, saldos): siguiente entrega.
- Plantillas de eventos guardadas.

## Mejor, no solo más

- Todo lo nuevo sigue la regla de la casa: el servidor decide y valida, el cliente solo enseña.
- Cada evento y cada límite deja constancia en el registro del servidor de quién lo lanzó.
- Los minimapas no pueden romper nada: integración opcional y a prueba de versiones.

## Lo que sería un fracaso

- Que un constructor saque del creativo algo que su rango no permite con un cliente trucado.
- Que la piñata sirva para matar a alguien, robarle o generar objetos valiosos sin control.
- Que el juego no arranque porque falta un minimapa o porque ha cambiado de versión.
