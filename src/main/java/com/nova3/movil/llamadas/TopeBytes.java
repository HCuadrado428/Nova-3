package com.nova3.movil.llamadas;

import java.util.HashMap;
import java.util.Map;

/**
 * Lo gastado por segundo, por clave (una llamada, un jugador o el servidor entero): cuenta lo que se va gastando en
 * el segundo de reloj en curso y vuelve a cero al empezar el siguiente. Java puro, para poder probarlo solo.
 * Solo desde el hilo del servidor.
 */
public final class TopeBytes {

    private final Map<Object, long[]> cuentas = new HashMap<>();

    /** Lo que lleva gastado esa clave en el segundo de {@code ahora} (ms). */
    public long usado(Object clave, long ahora) {
        long[] c = cuentas.get(clave);
        return c == null || c[0] != ahora / 1000L ? 0 : c[1];
    }

    /** Apunta ese gasto a esa clave en el segundo de {@code ahora}. */
    public void sumar(Object clave, long cuanto, long ahora) {
        long[] c = cuentas.computeIfAbsent(clave, k -> new long[]{ahora / 1000L, 0});
        if (c[0] != ahora / 1000L) {
            c[0] = ahora / 1000L;
            c[1] = 0;
        }
        c[1] += cuanto;
    }

    /** Si cabe ese gasto sin pasar de {@code limite} por segundo; si cabe, lo apunta. */
    public boolean gastar(Object clave, long cuanto, long limite, long ahora) {
        if (usado(clave, ahora) + cuanto > limite) return false;
        sumar(clave, cuanto, ahora);
        return true;
    }

    /** Si lleva cuenta de esa clave (para las pruebas). */
    public boolean tiene(Object clave) {
        return cuentas.containsKey(clave);
    }

    public void olvidar(Object clave) {
        cuentas.remove(clave);
    }

    public void vaciar() {
        cuentas.clear();
    }
}
