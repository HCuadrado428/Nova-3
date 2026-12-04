# Nova 3 · Fase 3: agenda y chats

Fecha: 2026-12-04 · Estado: aprobado por el dueño (2026-12-04)

Diseño general: `2026-12-04-nova3-base-peluches-movil-design.md` (fase 3 de 8). Nova 3 empieza de cero: no se trae
nada de Miscelánea.

## Qué quiere el dueño

- Que la gente se escriba por el móvil, como hacía en Miscelánea.
- **Agenda automática**: salen los jugadores que llevan un móvil en el inventario. Sin números ni agregarse.
- Quien no lleva móvil no sale en la agenda.

## Lo decidido con el dueño

- **Desconectados**: el servidor recuerda si llevaban móvil al salir. Si lo llevaban, siguen en la agenda como
  «desconectado» y se les pueden dejar mensajes, que ven al volver.
- **Quien suelta o pierde el móvil** desaparece de la agenda de los demás. Sus chats no se borran: quedan en gris,
  sin poder escribirle, y vuelven a funcionar cuando recupera un móvil.
- Cuenta el inventario: con el móvil en un cofre no se está en la agenda.

- **Vanish** (llegará con las herramientas de admin): un admin en vanish sigue en la agenda, pero nadie puede
  abrirle un chat nuevo; él sí puede abrirlos, y en un chat que ya existía los demás pueden seguir escribiendo. Los
  chats se construyen ya con esa regla prevista: «¿puede A abrir chat con B?» es una pregunta aparte que hoy siempre
  dice que sí.

## Lo que propone quien lo construye (se puede cambiar)

- **Chats privados y de grupo.** Los grupos se crean eligiendo gente de la agenda y poniéndoles nombre; cualquiera
  puede salirse; quien lo creó puede añadir y quitar gente.
- **Solo texto en esta fase.** Las fotos llegan con la cámara (fase 5) y las notas de voz con las llamadas (fase 8);
  el chat se hace ya pensando en que un mensaje pueda llevar algo adjunto.
- **Avisos**: número de mensajes sin leer en el icono de Chats, sonido y un aviso arriba en la pantalla del juego
  cuando llega un mensaje con el móvil guardado. Solo si llevas el móvil.
- **Límites** (en la configuración): largo de un mensaje (256), mensajes guardados por chat (500, los más viejos se
  van borrando), gente por grupo (16) y grupos por jugador (20).
- **Los mensajes se guardan en el servidor**, en un archivo aparte del de los datos por jugador, con copia de
  seguridad si alguna vez no se puede leer (el aviso que dejó la revisión de la fase 2).
- **El cliente no recibe todo de golpe**: al entrar, la lista de chats con su último mensaje; los mensajes de un
  chat, por páginas, al abrirlo.
- **Los admins pueden leer los chats** más adelante (ronda de herramientas de admin). Aquí solo se deja preparado:
  los mensajes están en el servidor, con quién y cuándo.

## Primero, ampliar la base del móvil

Lo que un chat necesita y la base no tiene todavía (lo avisó la revisión de la fase 2):

- escribir texto en una vista (y que la tecla del móvil no lo cierre mientras se escribe);
- listas con desplazamiento, recortadas dentro de su zona;
- número de avisos en los iconos de la pantalla de inicio, y páginas si no caben las apps;
- datos compartidos entre jugadores (no solo por jugador);
- que cada app decida qué manda a un jugador al entrar, en vez de mandarlo todo.

## Lo que sería un fracaso

- Poder leer o escribir en un chat que no es tuyo mandando paquetes a mano.
- Perder mensajes al reiniciar, o que un archivo dañado se lleve los de todo el mundo.
- Que un jugador con miles de mensajes tarde en entrar o sea expulsado al entrar.
- Lag por escribir muy deprisa o por mensajes enormes.
