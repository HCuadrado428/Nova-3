# Nova 3 · Fase 4: banco, Bizum y cajero

Fecha: 2026-12-04 · Estado: el dueño pidió seguir en paralelo («Dale. Recuerda mejorar»). Lo de abajo son propuestas
de quien lo construye a partir de cómo era en Miscelánea; se pueden cambiar. Nova 3 empieza de cero: no hay saldos
que traer.

## Qué es

El dinero de cada jugador, guardado en el servidor, y las formas de moverlo: el cajero (un bloque) y la app Banco
del móvil.

## Qué entra

- **Dinero = esmeraldas.** Una esmeralda vale 1 y un bloque de esmeralda, 9. (En Miscelánea también valían las
  monedas del mod OmegaChips; aquí no, salvo que el dueño lo pida.)
- **Cajero automático** (bloque, con la receta de Miscelánea: hierro, panel de cristal, redstone y un lingote de
  oro): ver el saldo, ingresar y retirar sin límite, con «Ingresar todo» y «Retirar todo». Al retirar da el mínimo de
  objetos posible; si no caben en el inventario, no se retira lo que no cabe (nunca se pierde dinero ni se tira al suelo).
- **App Banco** en el móvil: saldo, **Bizum** a cualquier contacto de la agenda (con concepto, aunque el otro esté
  desconectado), e **historial** de movimientos. El que recibe un Bizum tiene su aviso (sonido y cartel) como en los chats.
- **Registro**: cada movimiento queda en el historial del jugador y en el registro del servidor (`[Banco] …`).
- **Configuración**: máximo por Bizum y máximo al día por jugador, y cuántos movimientos guarda el historial.

## Qué no entra

- Enviar objetos por el móvil y las fichas de recreativa (no hay recreativas en Nova 3).
- Ingresar o retirar esmeraldas desde el móvil lejos de un cajero (en Miscelánea se podía «un poco»): aquí el efectivo
  solo se mueve en el cajero y el móvil solo mueve saldo. Es más simple y más de rol.
- Herramientas de admin sobre el banco (ver y cambiar saldos, leer el historial): van en la entrega de admins, pero
  se deja la puerta (`Banco.saldo`, `Banco.mover`) y una sección del panel la usará.

## Mejor que en Miscelánea

- **El dinero no puede duplicarse ni perderse.** Todo movimiento es una sola operación en el servidor que o se hace
  entera o no se hace; los importes son enteros positivos con tope; nunca se da más de lo que hay; el saldo no puede
  quedar negativo ni desbordarse.
- **El cliente no decide nada**: manda «quiero ingresar N» y el servidor mira su inventario de verdad.
- **Respeta la agenda y el vanish**: solo se hace Bizum a quien sale en tu agenda; a un admin en vanish se le puede
  hacer igual que a un desconectado (no delata nada).
- **El historial se pide por páginas**, no entero al entrar.
- Pruebas de servidor de todos los casos raros (inventario lleno, importe 0 o negativo, sin saldo, a uno mismo,
  destinatario inexistente, tope diario, cajero lejos).

## Lo que sería un fracaso

- Cualquier forma de crear o duplicar dinero, o de perderlo, con paquetes a mano o con dos jugadores a la vez.
- Poder usar el cajero sin estar delante.
- Que un archivo dañado se lleve los saldos de todos sin dejar copia.
