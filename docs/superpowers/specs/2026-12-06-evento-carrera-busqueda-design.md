# Nova 3 · Evento: carrera y búsqueda

Fecha: 2026-12-06 · Estado: el dueño lo eligió («Carrera / búsqueda»: un objeto escondido o una meta; gana el
primero). Propuestas de quien lo construye; se pueden cambiar.

## Qué entra

Un evento nuevo en la sección Eventos del panel (con botones, como la piñata), con dos modos:

1. **Búsqueda del tesoro**: el admin coloca uno o varios **cofres del tesoro** (un bloque del mod que solo se obtiene
   desde el panel, no en supervivencia) donde quiera. Al lanzar el evento, todos ven «¡Búsqueda del tesoro!» y una
   cuenta atrás. Gana quien abra (clic derecho) primero un cofre; con varios cofres, cada uno tiene su ganador y el
   evento acaba al encontrarse todos o al agotarse el tiempo. Pistas opcionales que el admin puede mandar desde el
   panel («Está cerca de la fuente»), y una opción de que cada N minutos salga en la barra de acción la distancia
   aproximada al tesoro más cercano («caliente / frío»).
2. **Carrera**: el admin marca la **salida** y la **meta** (y, si quiere, puntos de control en orden) con un objeto
   del panel o con «aquí» desde su posición. Al lanzar: cuenta atrás de 3‑2‑1 con título, y gana el primero en
   llegar a la meta habiendo pasado por los puntos de control en orden. Se ven los tres primeros puestos y los tiempos.
   Opcional: llevar a todos los apuntados a la salida antes de empezar.

En los dos:
- **Quién participa**: todos los conectados, o solo quienes se apunten con un botón/comando durante la cuenta atrás
  (elige lo más sencillo y dilo). Los admins en vanish no participan.
- **Premios** configurables desde el panel: objetos de una lista y/o dinero del banco (`Banco.mover`, con autor), con
  tope, a los tres primeros.
- Todo queda en el registro del servidor (quién lanzó, quién ganó, qué premio).
- Marcadores de la meta, los puntos y los cofres visibles mientras dura (partículas o un rayo de luz), y una barra de
  jefe con el tiempo que queda.
- El servidor decide quién llega o encuentra (no el cliente): posición real, sin teletransportes durante la carrera
  (quien se teletransporte queda fuera), y sin abrir el cofre desde lejos.

## Lo que sería un fracaso
- Que alguien gane con un cliente trucado o un teletransporte.
- Que el cofre del tesoro se pueda conseguir o duplicar fuera del evento, o que dé premios más de una vez.
