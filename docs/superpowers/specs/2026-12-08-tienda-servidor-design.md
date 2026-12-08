# Tienda del servidor (móvil + panel) — diseño

## Por qué
El dueño quiere una tienda en el móvil. Ha elegido **tienda del servidor**: los admins ponen cosas a la venta con
stock y precio desde el panel, y los jugadores compran desde el móvil pagando con el banco. Sobre la comisión
eligió «que la elijan los admins»: hay un porcentaje configurable desde el panel, que empieza en 0.

## Qué entra
- **App «Tienda» en el móvil** (apps enchufables):
  - Lista de productos por categorías, con icono del objeto, nombre, precio, stock («quedan N» o «sin límite») y
    tope por jugador si lo hay.
  - Al comprar se elige la cantidad, se confirma y se cobra del banco con `Banco.mover`, con autor «Tienda».
  - El objeto va al inventario; lo que no quepa queda en **«Pendientes»** dentro de la app, para recogerlo
    después. Nunca se tira al suelo ni se pierde.
  - Historial de mis compras.
- **Sección «Tienda» en el panel** (se puede dar por rango, pero precios y stock solo los toca quien tenga la
  sección; el dinero no sale de nadie, así que no hace falta que sea op):
  - Añadir un producto: **el objeto que el admin lleva en la mano** (con su NBT, validado: nada de objetos con
    datos de admin, contenedores con contenido ni pociones de admin), precio por unidad, cantidad por compra,
    stock (o sin límite), tope por jugador y día (opcional), categoría y si está visible.
  - Editar, ocultar, reponer stock y quitar productos.
  - **Comisión** global en %, de 0 a 50 y 0 por defecto. Se aplica como recargo sobre el precio y se enseña
    desglosada al comprar. Lo recaudado se apunta (no va a ninguna cuenta: es dinero que sale de la economía).
  - Ventas: quién compró qué, cuándo y por cuánto, con resumen del día.
- **Datos**: `data/nova3_tienda.dat` (por tandas, con versión, conservando lo desconocido, `ArchivoSeguro`, con un
  tope de historial).
- **Configuración**: `tienda.activa`, `tienda.max_productos` (200), `tienda.max_por_compra` (64) y
  `tienda.historial_max`.

## Normas
- **El servidor decide todo.** Precio, stock y saldo se comprueban en el momento de comprar, en el hilo del
  servidor. Si dos compran la última unidad a la vez, solo uno se la lleva. No hay forma de duplicar: el objeto
  entregado es una copia del producto, y el stock y el cobro van juntos en el mismo paso (si algo falla, no se
  cobra). Tras comprar se guarda enseguida, igual que en el cajero, para que un cuelgue no duplique.
- Las reglas del móvil se mantienen: retenido, silenciado (sí puede comprar), vanish (un admin en vanish puede
  comprar) y sin móvil.
- Lo que cambian los admins queda en el registro de moderación con su autor.
- **Pruebas**: GameTests de comprar (saldo, stock, tope por jugador, comisión, inventario lleno → pendientes,
  dos a la vez por la última unidad, cuelgue → no se duplica), de permisos del panel, de validación del objeto
  de la mano y de datos. Capturas de la app (lista, comprar, pendientes) y del panel (lista, editar, ventas).

## Fracaso
- Dinero u objetos duplicados o perdidos.
- Que un jugador sin la sección pueda tocar precios o stock con paquetes a mano.
- Que se venda algo con NBT de admin.
