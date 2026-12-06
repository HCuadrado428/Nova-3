# Nova 3 · Admins 3: moderación desde el panel

Fecha: 2026-12-06 · Estado: el dueño eligió hacerlo («Hagamos del 1 al 5»). Lo de abajo son propuestas de quien lo
construye a partir de lo que se le ofreció: «ver el inventario de alguien, congelarlo o silenciarlo; leer chats para
moderar, dejando registro de quién mira qué; ver y ajustar saldos del banco; borrar fotos y publicaciones de Minegram».

## Qué entra

Secciones nuevas del panel (con el estilo de vanilla del panel actual), **solo para op** salvo que se diga otra cosa:

1. **Sección «Moderar»** (un rango puede darla): elegir un jugador (conectado o, para lo que tenga sentido,
   desconectado) y:
   - **Congelar / descongelar**: no puede moverse, romper, poner, usar objetos ni abrir contenedores; ve un aviso en
     pantalla. Se guarda (si sale congelado, vuelve congelado).
   - **Silenciar** durante 5 min, 30 min, 1 h, 1 día o hasta quitarlo: no puede escribir en el chat del juego ni en los
     chats del móvil, ni comentar en Minegram. Se guarda y caduca solo.
   - **Ver su inventario** (y su cofre de ender) en una pantalla de solo lectura, como un cofre que no se puede tocar.
     Los op pueden además **quitarle** objetos sueltos (queda en el registro). Solo de conectados.
   - **Ir a él** y **traerlo** (como `/tp`).
   - **Historial de moderación** de ese jugador: quién le hizo qué y cuándo.
2. **Sección «Móvil»** (solo op): de un jugador elegido:
   - **Chats**: la lista de sus chats y leer cualquiera, por páginas. Cada lectura queda apuntada (quién, qué chat,
     cuándo) y se ve en la propia sección («Registro de lecturas»). El jugador **no** recibe ningún aviso.
   - **Banco**: su saldo, su historial por páginas y **ajustar el saldo** (sumar o restar con un motivo obligatorio; usa
     `Banco.mover` y queda en `[Banco]` con quién lo hizo).
   - **Fotos**: su galería en miniaturas; ver una; **borrarla** (con motivo; se quita también de chats y Minegram).
   - **Minegram**: sus publicaciones y comentarios; **borrar** cualquiera (con motivo).
   - **Quitarle el móvil** un tiempo como castigo (las apps no le funcionan; ve un aviso al abrirlo) y devolvérselo.
3. **Registro de moderación** en el servidor: cada acción de moderación queda en el registro del servidor
   (`[Moderación] …`) y en un archivo propio (`data/nova3_moderacion.dat`, por tandas, con versión, conservando lo
   desconocido, por `ArchivoSeguro`), consultable desde el panel.

## Reglas

- El servidor decide y valida todo en el momento de la acción. Nadie sin permiso puede leer chats, ver inventarios,
  cambiar saldos ni borrar nada mandando paquetes a mano.
- Un admin no puede congelar, silenciar ni quitar el móvil a un op (salvo que él mismo sea op y el otro no).
- Las lecturas de chats y fotos privadas se apuntan siempre, también las de los op.
- Nada de mandar listas enteras: páginas.

## Lo que sería un fracaso

- Que alguien sin permiso lea mensajes privados o vea fotos privadas.
- Que una lectura de un admin no quede apuntada.
- Que un jugador congelado pueda moverse o hacer cosas con un cliente trucado.
