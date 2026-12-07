package com.nova3.client.movil.llamadas;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.nova3.Nova3;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.fotos.CapturaGpu;
import com.nova3.client.movil.ui.RanurasTextura;
import com.nova3.movil.fotos.Hilos;
import com.nova3.movil.fotos.Imagenes;
import com.nova3.movil.llamadas.Llamadas;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * El vídeo de la cámara de atrás en las videollamadas: lo que mando y lo que recibo.
 *
 * <p><b>Mandar.</b> Con la misma lectura sin tirones de los vídeos ({@link CapturaGpu}: copia reducida en la tarjeta
 * gráfica y lectura unos fotogramas después) se toma, {@link #FPS} veces por segundo, el centro de la pantalla en
 * vertical (3:4), sin HUD ni mano. El JPEG se hace en otro hilo, del tamaño que dé lo que me toca por segundo
 * ({@code presupuesto} del estado): 240×320 si cabe bien y, si no, 160×213. Si no da (un grupo grande con varios
 * mandando vídeo), primero se bajan las imágenes por segundo (hasta 1) y luego el tamaño, antes que no mandar nada. Si
 * el ordenador va justo, se salta un fotograma (no se acumulan).
 *
 * <p><b>Recibir.</b> Cada fotograma se descomprime en otro hilo y se copia a una textura que se reutiliza. Si llega uno
 * mientras se descomprime otro, se queda solo el más nuevo. Mientras no llega el siguiente se ve el último: nunca negro.
 */
public final class VideoLlamadaCliente {

    private VideoLlamadaCliente() {}

    public static final int FPS = 8;
    /** Los dos tamaños del vídeo que mando, y lo que tiene que caber por fotograma para usar el grande. */
    public static final int ANCHO_GRANDE = 240, ALTO_GRANDE = 320, ANCHO_PEQUE = 160, ALTO_PEQUE = 213, BYTES_GRANDE = 9000;
    /** Lo que tiene que caber por imagen para no bajar de imágenes por segundo. */
    public static final int BYTES_MIN = 1500;
    /** Si una imagen no cabe, se prueba más pequeña: a estas escalas del tamaño elegido. */
    private static final float[] ESCALAS = {1.0F, 0.75F, 0.5F, 0.375F};
    private static final float CALIDAD = 0.75F;

    private static final ExecutorService FONDO = Hilos.grupo("Nova3-Videollamada", 2);
    private static final RanurasTextura RANURAS = new RanurasTextura("llamada/t");

    // ------------------------------------------------------------------ recibir

    /** Lo que se ve de cada uno: la textura con su último fotograma. */
    private static final class Pantalla {
        DynamicTexture tex;
        ResourceLocation textura;
        int ancho, alto;
        boolean descomprimiendo;
        byte[] siguiente;
        long ultimo;
        int recibidos;
    }

    private static final Map<UUID, Pantalla> PANTALLAS = new HashMap<>();
    /** Desde cuándo se espera la primera imagen de cada uno (para no quedarse en «Conectando cámara…» para siempre). */
    private static final Map<UUID, Long> ESPERANDO = new HashMap<>();
    private static int generacion;

    static void registrar() {
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(() -> {
            limpiar();
            parar();
        }));
    }

    /** Ha llegado un fotograma de alguien de mi llamada. */
    static void recibido(UUID de, byte[] jpeg) {
        if (LlamadasCliente.estado == null || LlamadasCliente.estado.persona(de) == null) return;
        Pantalla p = PANTALLAS.computeIfAbsent(de, u -> new Pantalla());
        if (p.descomprimiendo) {
            p.siguiente = jpeg;
            return;
        }
        descomprimir(de, p, jpeg);
    }

    private static void descomprimir(UUID de, Pantalla p, byte[] jpeg) {
        p.descomprimiendo = true;
        int gen = generacion;
        FONDO.execute(() -> {
            NativeImage img = null;
            try {
                BufferedImage b = Imagenes.leerJpeg(jpeg, Llamadas.MAX_LADO_VIDEO);
                int w = b.getWidth(), h = b.getHeight();
                int[] px = Imagenes.enteros(b);
                img = new NativeImage(w, h, false);
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++) {
                        int c = px[y * w + x];
                        img.setPixelRGBA(x, y, 0xFF000000 | ((c & 0xFF) << 16) | (c & 0xFF00) | ((c >> 16) & 0xFF));
                    }
            } catch (Imagenes.NoVale | RuntimeException e) {
                if (img != null) img.close();
                img = null;
            }
            NativeImage listo = img;
            Minecraft.getInstance().execute(() -> {
                if (gen != generacion || PANTALLAS.get(de) != p) {
                    if (listo != null) listo.close();
                    return;
                }
                if (listo != null) mostrar(p, listo);
                p.descomprimiendo = false;
                byte[] otro = p.siguiente;
                p.siguiente = null;
                if (otro != null) descomprimir(de, p, otro);
            });
        });
    }

    /** Copia el fotograma a la textura (que se rehace solo si cambia de tamaño) y la sube. */
    private static void mostrar(Pantalla p, NativeImage img) {
        try {
            if (p.tex == null || p.ancho != img.getWidth() || p.alto != img.getHeight()) {
                if (p.tex != null) RANURAS.soltar(p.textura, p.tex);
                p.tex = new DynamicTexture(img.getWidth(), img.getHeight(), false);
                p.tex.setFilter(true, false);
                p.tex.bind();
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                p.textura = RANURAS.registrar(p.tex);
                p.ancho = img.getWidth();
                p.alto = img.getHeight();
            }
            NativeImage destino = p.tex.getPixels();
            if (destino != null) {
                destino.copyFrom(img);
                p.tex.upload();
                p.ultimo = Util.getMillis();
                p.recibidos++;
            }
        } finally {
            img.close();
        }
    }

    /**
     * Dibuja el último fotograma de esa persona rellenando ese rectángulo (lo que sobra se recorta).
     *
     * @return si había algo que dibujar
     */
    public static boolean dibujar(GuiGraphics g, UUID de, int x, int y, int w, int h) {
        Pantalla p = PANTALLAS.get(de);
        if (p == null || p.textura == null) return false;
        float escala = Math.max((float) w / p.ancho, (float) h / p.alto);
        float uw = w / escala, vh = h / escala;
        RenderSystem.enableBlend();
        g.blit(p.textura, x, y, w, h, (p.ancho - uw) / 2F, (p.alto - vh) / 2F, Math.round(uw), Math.round(vh), p.ancho, p.alto);
        return true;
    }

    /** Cuántos fotogramas de esa persona se han enseñado, y hace cuánto el último (ms; -1 si ninguno). */
    /** Cuánto lleva esperando la primera imagen de esa persona (ms); empieza a contar la primera vez que se pregunta. */
    public static long esperandoMs(UUID de) {
        long ahora = Util.getMillis();
        return ahora - ESPERANDO.computeIfAbsent(de, u -> ahora);
    }

    /** Esa persona ya no tiene la cámara de atrás: si la vuelve a poner, se espera desde cero. */
    public static void olvidarEspera(UUID de) {
        ESPERANDO.remove(de);
    }

    public static int recibidos(UUID de) {
        Pantalla p = PANTALLAS.get(de);
        return p == null ? 0 : p.recibidos;
    }

    public static long haceMs(UUID de) {
        Pantalla p = PANTALLAS.get(de);
        return p == null || p.ultimo == 0 ? -1 : Util.getMillis() - p.ultimo;
    }

    /** Suelta las texturas (al acabar la llamada). */
    static void limpiar() {
        generacion++;
        for (Pantalla p : PANTALLAS.values())
            if (p.tex != null) RANURAS.soltar(p.textura, p.tex);
        PANTALLAS.clear();
        ESPERANDO.clear();
    }

    public static int texturasVivas() {
        return RANURAS.vivas();
    }

    // ------------------------------------------------------------------ mandar

    private static final CapturaGpu CAPTURA = new CapturaGpu(3, 2);
    private static final AtomicInteger PENDIENTES = new AtomicInteger();
    private static long ultimaCopia;
    private static int orden, envio;
    /** Lo que se ha mandado (para la prueba en el juego): cuántos, cómo era el último y a cuántos por segundo va. */
    public static int enviados, ultimoBytes, ultimoAncho, fpsAhora = FPS;
    /** Los dos primeros fotogramas mandados desde que se puso la cámara de atrás (para la prueba en el juego). */
    public static final byte[][] PRIMEROS = new byte[2][];
    private static int deEsta;

    /**
     * Lo llama la pantalla de la llamada en cada fotograma, con la cámara de atrás puesta, antes de dibujar el móvil
     * (el mundo ya está dibujado, sin HUD ni mano): recoge lo leído y, si toca, copia otro trozo.
     */
    static void fotograma(int presupuesto) {
        CAPTURA.nuevoFotograma();
        int gen = envio;
        CAPTURA.recoger(false, (px, n, dato, ms) -> comprimir(px, (int[]) dato, gen));
        long ahora = Util.getMillis();
        // con poco presupuesto se bajan primero las imágenes por segundo; luego, el tamaño (en comprimir)
        int fps = Math.max(1, Math.min(FPS, presupuesto / BYTES_MIN));
        fpsAhora = fps;
        if (ahora - ultimaCopia < 1000L / fps || PENDIENTES.get() >= 2 || !CAPTURA.hayLibre()) return;
        int porFotograma = Math.min(Llamadas.MAX_FOTOGRAMA - 256, Math.max(Llamadas.MIN_FOTOGRAMA, presupuesto / fps));
        boolean grande = porFotograma >= BYTES_GRANDE;
        int w = grande ? ANCHO_GRANDE : ANCHO_PEQUE, h = grande ? ALTO_GRANDE : ALTO_PEQUE;
        try {
            if (!CAPTURA.lista(w, h)) CAPTURA.preparar(w, h);
        } catch (RuntimeException e) {
            Nova3.LOG.error("[Videollamada] No se puede preparar la cámara de atrás", e);
            CAPTURA.liberar();
            return;
        }
        // el centro de la ventana, en vertical (3:4) y con todo el alto
        var rt = Minecraft.getInstance().getMainRenderTarget();
        int alto = rt.height, ancho = Math.min(rt.width, alto * 3 / 4);
        int x0 = (rt.width - ancho) / 2;
        if (CAPTURA.copiar(new int[]{x0, 0, x0 + ancho, alto}, orden++, new int[]{w, h, porFotograma})) ultimaCopia = ahora;
    }

    /** Filtro de tamaño y JPEG, fuera del hilo del juego; luego, en él, se manda. */
    private static void comprimir(int[] abgr, int[] medida, int gen) {
        PENDIENTES.incrementAndGet();
        FONDO.execute(() -> {
            try {
                int w = medida[0], h = medida[1];
                if (abgr.length != w * h) return;
                int[] rgb = CapturaGpu.aRgb(abgr);
                // si no cabe, más pequeña: mejor una imagen pequeña que ninguna
                byte[] jpeg = null;
                int ancho = w;
                for (float escala : ESCALAS) {
                    int nw = Math.round(w * escala), nh = Math.round(h * escala);
                    if (nw < Llamadas.MIN_LADO_VIDEO || nh < Llamadas.MIN_LADO_VIDEO) break;
                    int[] px = escala == 1.0F ? rgb : Imagenes.reescalar(rgb, w, h, nw, nh);
                    jpeg = Imagenes.jpegQueQuepa(Imagenes.deEnteros(px, nw, nh), CALIDAD, medida[2]);
                    ancho = nw;
                    if (jpeg != null) break;
                }
                if (jpeg == null) return;
                byte[] listo = jpeg;
                int anchoListo = ancho;
                Minecraft.getInstance().execute(() -> {
                    if (gen != envio || LlamadasCliente.miCamara() != com.nova3.movil.llamadas.Llamada.CAM_TRASERA) return;
                    MovilCliente.accion(Llamadas.APP.id(), "fotograma", b -> b.writeByteArray(listo));
                    if (deEsta < PRIMEROS.length) PRIMEROS[deEsta++] = listo;
                    enviados++;
                    ultimoBytes = listo.length;
                    ultimoAncho = anchoListo;
                });
            } catch (Throwable e) {
                Nova3.LOG.warn("[Videollamada] No se ha podido comprimir un fotograma", e);
            } finally {
                PENDIENTES.decrementAndGet();
            }
        });
    }

    /** Deja de mandar y suelta lo de la tarjeta gráfica. En el hilo del juego. */
    static void parar() {
        envio++;
        deEsta = 0;
        PRIMEROS[0] = PRIMEROS[1] = null;
        if (CAPTURA.tieneRecursos()) {
            CAPTURA.recoger(true, (px, n, dato, ms) -> {});
            CAPTURA.liberar();
        }
    }

    public static boolean mandando() {
        return CAPTURA.tieneRecursos();
    }
}
