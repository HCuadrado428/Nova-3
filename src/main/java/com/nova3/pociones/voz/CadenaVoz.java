package com.nova3.pociones.voz;

import java.util.Random;

/**
 * Las voces de un jugador puestas en fila ({@link TipoVoz}, en su orden), con su estado. Entra el sonido de un paquete del
 * micro (16 bits, 48 kHz, mono) y sale del mismo largo. Java puro: la usan el hilo del chat de voz y las pruebas.
 *
 * <p>Topes: como mucho {@link #MAX_EFECTOS} voces a la vez (las primeras en el orden) y un trozo de como mucho
 * {@link #MAX_MUESTRAS} muestras (un paquete normal trae 960); lo que no cabe sale sin tocar. Nunca se desborda: lo que
 * se pasa de la escala se recorta en vez de dar la vuelta.
 */
public final class CadenaVoz {

    public static final int MAX_EFECTOS = 4;
    /** 120 ms: el paquete más largo que manda el chat de voz es de 20 ms; esto deja margen y pone un tope de trabajo. */
    public static final int MAX_MUESTRAS = 5760;

    private final Random azar;
    private final EfectosVoz.Proceso[] procesos = new EfectosVoz.Proceso[TipoVoz.values().length];
    private int clave;
    private float[] f = new float[960];

    public CadenaVoz(Random azar) {
        this.azar = azar;
    }

    public CadenaVoz(int clave, Random azar) {
        this(azar);
        ajustar(clave);
    }

    /** Las voces que lleva ahora. Las que ya tenía (con la misma fuerza) siguen con su estado. */
    public void ajustar(int nueva) {
        nueva = recortar(nueva);
        if (nueva == clave) return;
        for (TipoVoz t : TipoVoz.values()) {
            int i = t.ordinal();
            boolean antes = t.en(clave), ahora = t.en(nueva);
            if (!ahora) procesos[i] = null;
            else if (!antes || t.fuerteEn(clave) != t.fuerteEn(nueva)) procesos[i] = EfectosVoz.crear(t, t.fuerteEn(nueva), azar);
        }
        clave = nueva;
    }

    /** La clave con solo las {@link #MAX_EFECTOS} primeras voces. */
    public static int recortar(int clave) {
        int dejar = 0, n = 0;
        for (TipoVoz t : TipoVoz.values()) {
            if (!t.en(clave)) continue;
            if (n++ >= MAX_EFECTOS) break;
            dejar = t.poner(dejar, t.fuerteEn(clave));
        }
        return dejar;
    }

    public int clave() {
        return clave;
    }

    /** El procesador de esa voz, si la lleva (para las pruebas). */
    public EfectosVoz.Proceso proceso(TipoVoz t) {
        return procesos[t.ordinal()];
    }

    /** Procesa un trozo. Devuelve uno nuevo del mismo largo (o el mismo, sin tocar, si no hay nada que hacer). */
    public short[] procesar(short[] pcm) {
        int n = pcm.length;
        if (clave == 0 || n == 0 || n > MAX_MUESTRAS) return pcm;
        if (f.length < n) f = new float[n];
        for (int i = 0; i < n; i++) f[i] = pcm[i] / 32768.0F;
        procesar(f, n);
        short[] sale = new short[n];
        for (int i = 0; i < n; i++) sale[i] = aCorto(f[i]);
        return sale;
    }

    /** Procesa en su sitio un trozo en coma flotante (-1 a 1). */
    public void procesar(float[] x, int n) {
        for (EfectosVoz.Proceso p : procesos) {
            if (p == null) continue;
            p.procesar(x, n);
        }
        // si algo se ha vuelto loco (no debería), silencio y se empieza de cero
        for (int i = 0; i < n; i++)
            if (!Float.isFinite(x[i])) {
                java.util.Arrays.fill(x, 0, n, 0.0F);
                int c = clave;
                clave = 0;
                java.util.Arrays.fill(procesos, null);
                ajustar(c);
                return;
            }
    }

    /** De coma flotante a 16 bits, recortando (nunca da la vuelta). */
    public static short aCorto(float v) {
        float s = v * 32767.0F;
        if (s >= 32767.0F) return Short.MAX_VALUE;
        if (s <= -32768.0F) return Short.MIN_VALUE;
        return (short) Math.round(s);
    }
}
