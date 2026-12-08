package com.nova3.pociones.voz;

/**
 * Las voces de las pociones de la tanda 2, en el orden en que se aplican cuando alguien lleva varias (primero lo que
 * cambia el ritmo, luego el tono, luego el timbre y el eco al final, para que repita la voz ya cambiada). Java puro: lo
 * usan el hilo del chat de voz y las pruebas sin el juego.
 *
 * <p>Lo que lleva un jugador se guarda en un {@code int} ({@link #clave}): un bit por voz y, ocho bits más arriba, un bit
 * por voz en su versión fuerte.
 */
public enum TipoVoz {
    TARTAMUDEO, BORRACHERA, ARDILLA, HELIO, ROBOT, VENTILADOR, RISA, ECO;

    private static final TipoVoz[] TODAS = values();

    public int bit() {
        return 1 << ordinal();
    }

    /** Si la clave lleva esta voz. */
    public boolean en(int clave) {
        return (clave & bit()) != 0;
    }

    /** Si la clave lleva esta voz en su versión fuerte. */
    public boolean fuerteEn(int clave) {
        return (clave & bit() << 8) != 0;
    }

    /** La clave con esta voz añadida (fuerte o no). */
    public int poner(int clave, boolean fuerte) {
        return clave | bit() | (fuerte ? bit() << 8 : 0);
    }

    /** La clave de una sola voz. */
    public int clave(boolean fuerte) {
        return poner(0, fuerte);
    }

    public static TipoVoz[] todas() {
        return TODAS.clone();
    }

    /** Cuántas voces lleva la clave. */
    public static int cuantas(int clave) {
        return Integer.bitCount(clave & 0xFF);
    }
}
