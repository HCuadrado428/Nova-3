package com.nova3.movil.fotos;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Hilos propios para el trabajo de las fotos (validar, comprimir, leer y escribir archivos). No se usa el ejecutor de
 * fondo del juego, que es el que genera los chunks: una tanda de fotos no puede frenar el mundo.
 */
public final class Hilos {

    private Hilos() {}

    /** Un grupo pequeño de hilos de baja prioridad que no impiden que el juego se cierre. */
    public static ExecutorService grupo(String nombre, int hilos) {
        AtomicInteger n = new AtomicInteger();
        return Executors.newFixedThreadPool(hilos, r -> {
            Thread t = new Thread(r, nombre + "-" + n.incrementAndGet());
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
    }
}
