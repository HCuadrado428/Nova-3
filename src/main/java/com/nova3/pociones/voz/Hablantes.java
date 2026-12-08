package com.nova3.pociones.voz;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * El procesado de la voz de los que hablan con una poción de voz, en el servidor: por cada paquete del micro, decodifica
 * (Opus → PCM), pasa su {@link CadenaVoz} y vuelve a codificar. Java puro: el códec lo pone el plugin del chat de voz
 * ({@code CodecOpus}) y las pruebas ponen uno de mentira.
 *
 * <p><b>Topes</b> (lo que no cabe sale tal cual, sin efecto, nunca roto ni callado):
 * <ul>
 *   <li>por servidor: como mucho {@link #maxHablantes} hablando a la vez con efecto y {@link #nsPorSegundo} de trabajo
 *       por segundo entre todos;</li>
 *   <li>por paquete: si uno tarda más de {@link #nsPorPaquete}, a ese jugador no se le procesa durante
 *       {@link #CASTIGO_NS};</li>
 *   <li>por cadena: {@link CadenaVoz#MAX_EFECTOS} voces y {@link CadenaVoz#MAX_MUESTRAS} muestras.</li>
 * </ul>
 * A quien no lleva voz no se le toca nada: ni se decodifica su audio ni se le crea nada.
 *
 * <p>Se llama desde el hilo de red del chat de voz; está todo bajo un cerrojo (el trabajo es pequeño y el chat de voz
 * procesa los paquetes en un solo hilo).
 */
public final class Hablantes {

    /** Decodificar y codificar Opus (uno por jugador: guarda estado entre paquetes). */
    public interface Codec {
        short[] decodificar(byte[] opus);

        byte[] codificar(short[] pcm);

        void cerrar();
    }

    /** Paquetes del principio de cada uno que no cuentan para el tope por paquete. */
    public static final int CALENTAR = 5;
    public static final long SEGUNDO_NS = 1_000_000_000L, CASTIGO_NS = 10 * SEGUNDO_NS;
    /** Quien lleva este rato sin hablar se olvida (y se cierran sus códecs). */
    public static final long OLVIDO_NS = 5 * SEGUNDO_NS;

    public volatile int maxHablantes = 8;
    public volatile long nsPorSegundo = 250_000_000L, nsPorPaquete = 8_000_000L;

    private final Supplier<Codec> fabrica;
    private final Map<UUID, Hablante> hablantes = new HashMap<>();
    private long ventana, gastado, ultimaLimpieza;
    private boolean empezado;
    /** Cuentas: paquetes procesados, los que salieron sin efecto por un tope y el trabajo total (ns). */
    private long procesados, porTope, nsTotal, nsMax;

    public Hablantes(Supplier<Codec> fabrica) {
        this.fabrica = fabrica;
    }

    private static final class Hablante {
        final Codec codec;
        final CadenaVoz cadena = new CadenaVoz(new Random());
        long ultimo, castigoHasta = Long.MIN_VALUE;
        int paquetes;

        Hablante(Codec codec) {
            this.codec = codec;
        }
    }

    /**
     * Un paquete del micro de {@code quien}, que lleva las voces de {@code clave} (0: ninguna). Devuelve el paquete nuevo,
     * o null si hay que dejarlo como estaba.
     */
    public synchronized byte[] procesar(UUID quien, int clave, byte[] opus, long ahora) {
        if (!empezado) {
            empezado = true;
            ventana = ultimaLimpieza = ahora;
        }
        if (ahora - ultimaLimpieza >= SEGUNDO_NS) limpiar(ahora);
        if (clave == 0) {
            Hablante h = hablantes.remove(quien);
            if (h != null) cerrar(h);
            return null;
        }
        if (opus == null || opus.length == 0) return null;
        if (ahora - ventana >= SEGUNDO_NS) {
            ventana = ahora;
            gastado = 0;
        }
        Hablante h = hablantes.get(quien);
        if (h == null) {
            if (activos(ahora) >= maxHablantes || gastado >= nsPorSegundo) {
                porTope++;
                return null;
            }
            try {
                h = new Hablante(fabrica.get());
            } catch (RuntimeException e) {
                return null;
            }
            hablantes.put(quien, h);
        }
        h.ultimo = ahora;
        if (h.castigoHasta > ahora || gastado >= nsPorSegundo) {
            porTope++;
            return null;
        }
        long t0 = System.nanoTime();
        byte[] sale;
        try {
            short[] pcm = h.codec.decodificar(opus);
            if (pcm == null || pcm.length == 0) return null;
            h.cadena.ajustar(clave);
            sale = h.codec.codificar(h.cadena.procesar(pcm));
        } catch (RuntimeException e) {
            hablantes.remove(quien);
            cerrar(h);
            return null;
        }
        long dt = System.nanoTime() - t0;
        gastado += dt;
        nsTotal += dt;
        nsMax = Math.max(nsMax, dt);
        procesados++;
        // los primeros paquetes no cuentan: el primero carga el códec y aún no está todo compilado
        if (++h.paquetes > CALENTAR && dt > nsPorPaquete) h.castigoHasta = ahora + CASTIGO_NS;
        return sale == null || sale.length == 0 ? null : sale;
    }

    private int activos(long ahora) {
        int n = 0;
        for (Hablante h : hablantes.values())
            if (ahora - h.ultimo < SEGUNDO_NS) n++;
        return n;
    }

    private void limpiar(long ahora) {
        ultimaLimpieza = ahora;
        Iterator<Hablante> it = hablantes.values().iterator();
        while (it.hasNext()) {
            Hablante h = it.next();
            if (ahora - h.ultimo >= OLVIDO_NS) {
                it.remove();
                cerrar(h);
            }
        }
    }

    private static void cerrar(Hablante h) {
        try {
            h.codec.cerrar();
        } catch (RuntimeException ignorar) {
            // ya estaba cerrado
        }
    }

    /** Cierra todo (al pararse el chat de voz). */
    public synchronized void cerrarTodo() {
        for (Hablante h : hablantes.values()) cerrar(h);
        hablantes.clear();
    }

    /** Cuántos tiene ahora (con sus códecs abiertos). */
    public synchronized int cuantos() {
        return hablantes.size();
    }

    /** Las cuentas: {procesados, sin efecto por tope, ns de media por paquete, ns del más lento}. */
    public synchronized long[] cuentas() {
        return new long[]{procesados, porTope, procesados == 0 ? 0 : nsTotal / procesados, nsMax};
    }
}
