package com.nova3.banco;

/**
 * Cómo ha acabado algo que se le ha pedido al banco. Viaja al cliente como su número de orden: los nuevos, siempre al
 * final. El texto que ve el jugador está en {@code banco.nova3.resultado.<nombre en minúsculas>}.
 */
public enum Resultado {
    /** Se ha hecho entero. */
    HECHO,
    /** En el cajero: se ha retirado solo lo que cabía en el inventario. */
    PARCIAL,
    /** El importe no vale (cero, negativo o absurdo). */
    IMPORTE,
    /** No hay tanto saldo. */
    SIN_SALDO,
    /** No lleva tantas esmeraldas encima. */
    SIN_EFECTIVO,
    /** No cabe en el inventario (lo retirado, o el cambio al ingresar). */
    SIN_HUECO,
    /** Pasa del máximo por Bizum. */
    TOPE,
    /** Pasa del máximo que se puede enviar en un día. */
    TOPE_DIARIO,
    /** El destinatario no vale: uno mismo, alguien que no existe o que no sale en la agenda. */
    DESTINATARIO,
    /** El concepto es demasiado largo. */
    CONCEPTO,
    /** La cuenta que recibe no puede tener más dinero. */
    LLENO,
    /** Demasiadas operaciones seguidas. */
    DEPRISA,
    /** No está delante de un cajero (o el cajero ya no está). */
    LEJOS,
    /** No lleva el móvil encima. */
    SIN_MOVIL,
    /** El banco está cerrado hasta que se reinicie el servidor: su archivo no se pudo leer al arrancar. */
    CERRADO,
    /** En el cajero: está en modo creativo, y ahí las esmeraldas salen de la nada. */
    CREATIVO;

    /** El resultado con ese número de orden, o {@link #IMPORTE} si no existe. */
    public static Resultado deNumero(int n) {
        return n >= 0 && n < values().length ? values()[n] : IMPORTE;
    }

    /** Si se ha movido dinero. */
    public boolean bien() {
        return this == HECHO || this == PARCIAL;
    }
}
