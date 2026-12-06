package com.nova3.client.movil.fotos;

import com.nova3.client.movil.ui.RanurasTextura;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.fotos.Hilos;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ExecutorService;

/**
 * Los vídeos en el cliente: los reproductores que hay abiertos ({@link #reproductor}), lo que se ve de un vídeo en las
 * miniaturas (el icono y la duración, {@link #insignia}) y el hilo donde se descomprimen sus fotogramas.
 *
 * <p>Cada sitio que enseña un vídeo pide su reproductor con una clave propia en cada fotograma en que lo dibuja; el que
 * lleva {@link #SIN_USAR_MS} ms sin dibujarse se suelta (textura y fotogramas) y se olvida.
 */
public final class VideosCliente {

    private VideosCliente() {}

    /** Tiempo sin dibujarse tras el que se suelta un reproductor. */
    private static final long SIN_USAR_MS = 1_500L;
    /** El glifo de la cámara de vídeo, el de play y el de pausa. */
    public static final int G_VIDEO = 4, G_PLAY = 28, G_PAUSA = 29;

    /** Donde se descomprimen los fotogramas para reproducir (uno: van en orden). */
    static final ExecutorService FONDO = Hilos.grupo("Nova3-Videos-Cliente", 1);
    static final RanurasTextura RANURAS = new RanurasTextura("video/t");
    private static final Map<String, Reproductor> REPRODUCTORES = new HashMap<>();

    static void registrar() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (REPRODUCTORES.isEmpty()) return;
            long limite = Util.getMillis() - SIN_USAR_MS;
            for (Iterator<Reproductor> it = REPRODUCTORES.values().iterator(); it.hasNext(); ) {
                Reproductor r = it.next();
                if (r.usado >= limite) continue;
                r.soltar();
                it.remove();
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(VideosCliente::soltarTodos));
        GrabadoraCliente.registrar();
    }

    private static void soltarTodos() {
        for (Reproductor r : REPRODUCTORES.values()) r.soltar();
        REPRODUCTORES.clear();
    }

    /**
     * El reproductor de ese vídeo para ese sitio ({@code clave}: el mismo vídeo en dos sitios va por separado). Se crea
     * si no lo hay; hay que pedirlo en cada fotograma en que se dibuja.
     */
    public static Reproductor reproductor(String clave, String id, boolean bucle) {
        Reproductor r = REPRODUCTORES.get(clave);
        if (r == null || !r.id.equals(id)) {
            if (r != null) r.soltar();
            r = new Reproductor(id, bucle);
            REPRODUCTORES.put(clave, r);
        }
        r.usado = Util.getMillis();
        return r;
    }

    /** El que hay con esa clave, o null (para la prueba). */
    public static Reproductor hay(String clave) {
        return REPRODUCTORES.get(clave);
    }

    /** Una duración como en los móviles: «0:07», «1:05». */
    public static String tiempo(int ms) {
        int s = Math.max(0, (ms + 500) / 1000);
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }

    /** En la esquina de abajo a la izquierda de una miniatura: el icono de vídeo y lo que dura. */
    public static void insignia(GuiGraphics g, int x, int y, int w, int h, int duracionMs) {
        String t = tiempo(duracionMs);
        int ancho = Math.min(w - 2, 13 + Ui.anchoMini(t));
        int px = x + 2, py = y + h - 12;
        Ui.redondo(g, px, py, ancho, 10, 3, 0xA0000000);
        Ui.glifo(g, G_PLAY, px, py + 1, Ui.BLANCO);
        Ui.mini(g, t, px + 10, py + 3, Ui.BLANCO);
    }
}
