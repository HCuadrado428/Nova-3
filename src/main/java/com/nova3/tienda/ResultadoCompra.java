package com.nova3.tienda;

/**
 * Cómo ha acabado una compra en la tienda. Viaja al cliente como su número de orden: los nuevos, siempre al final. El
 * texto que ve el jugador está en {@code tienda.nova3.resultado.<nombre en minúsculas>}.
 */
public enum ResultadoCompra {
    /** Comprado y todo en el inventario. */
    HECHO,
    /** Comprado, pero lo que no cabía ha ido a «Pendientes». */
    PENDIENTES,
    /** No hay tanto saldo en el banco. */
    SIN_SALDO,
    /** No quedan tantas unidades. */
    SIN_STOCK,
    /** Pasa del tope de ese producto por jugador y día. */
    TOPE_DIA,
    /** La cantidad no vale (cero, negativa, no es un número de lotes o pasa del máximo por compra). */
    CANTIDAD,
    /** El producto ya no está a la venta (lo han quitado u ocultado). */
    NO_HAY,
    /** El precio o la comisión han cambiado desde que lo miró: se le enseña lo nuevo y vuelve a decidir. */
    CAMBIADO,
    /** La tienda está cerrada (apagada en la configuración, o su archivo o el del banco no se pudo leer). */
    CERRADA,
    /** No lleva el móvil o se lo han retenido. */
    SIN_MOVIL,
    /** Demasiadas compras seguidas. */
    DEPRISA,
    /** Tiene demasiadas cosas en «Pendientes»: primero tiene que recogerlas. */
    LLENO,
    /** Son tantas pilas de golpe (objetos que no se apilan) que no caben ni en «Pendientes»: que compre menos. */
    DEMASIADO,
    /** Algo ha fallado en el servidor después de cobrar: se ha deshecho todo y se ha devuelto el dinero. */
    ERROR;

    /** El resultado con ese número de orden, o {@link #CANTIDAD} si no existe. */
    public static ResultadoCompra deNumero(int n) {
        return n >= 0 && n < values().length ? values()[n] : CANTIDAD;
    }

    /** Si se ha cobrado y entregado. */
    public boolean bien() {
        return this == HECHO || this == PENDIENTES;
    }
}
