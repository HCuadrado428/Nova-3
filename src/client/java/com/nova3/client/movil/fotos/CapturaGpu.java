package com.nova3.client.movil.fotos;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.nova3.Nova3;
import com.nova3.movil.fotos.Imagenes;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

/**
 * Lee trozos de la pantalla sin parar el juego: lo que usan los vídeos ({@link GrabadoraCliente}) y la cámara de atrás
 * de las videollamadas.
 *
 * <p>Se copia el trozo, ya reducido, a un {@link TextureTarget} pequeño con la tarjeta gráfica
 * ({@code glBlitFramebuffer}), y se pide su lectura a un búfer de píxeles ({@code GL_PIXEL_PACK_BUFFER}) sin esperar.
 * Unos fotogramas después ({@link #espera}), cuando la tarjeta ya ha terminado, se copian esos bytes a memoria
 * ({@link #recoger}); lo que se haga con ellos (filtro, JPEG) va en otro hilo, a cargo de quien la usa.
 *
 * <p>La pantalla se lee por un framebuffer propio que solo lleva su textura: así no hay que preguntar ni tocar de qué
 * adjunto lee la pantalla (con un pack de shaders puede ser otro). Todo en el hilo del juego.
 */
public final class CapturaGpu {

    /** Lo que se hace con un trozo ya leído: sus píxeles ({@code 0xAABBGGRR}, filas de arriba abajo) y lo que se apuntó al copiarlo. */
    public interface Leido {
        void leido(int[] abgr, int orden, Object dato, double msLectura);
    }

    private final int buferes, espera;
    private final int[] pbo, orden;
    private final long[] fotogramaDe;
    private final boolean[] lleno;
    private final Object[] dato;
    private TextureTarget destino;
    private int lector, ancho, alto;
    private long fotogramas;

    /**
     * @param buferes cuántas lecturas puede haber en marcha a la vez
     * @param espera  fotogramas que se espera a la tarjeta gráfica antes de leer una
     */
    public CapturaGpu(int buferes, int espera) {
        this.buferes = buferes;
        this.espera = espera;
        pbo = new int[buferes];
        orden = new int[buferes];
        fotogramaDe = new long[buferes];
        lleno = new boolean[buferes];
        dato = new Object[buferes];
    }

    public int ancho() {
        return ancho;
    }

    public int alto() {
        return alto;
    }

    /** Si ya tiene puesto lo de la tarjeta gráfica para ese tamaño. */
    public boolean lista(int w, int h) {
        return destino != null && ancho == w && alto == h && pbo[0] != 0;
    }

    /** Prepara la tarjeta gráfica para leer trozos de {@code w×h} (lo que hubiera en marcha se tira). Puede fallar. */
    public void preparar(int w, int h) {
        try {
            if (destino == null || destino.width != w || destino.height != h) {
                if (destino != null) destino.destroyBuffers();
                destino = null;
                destino = new TextureTarget(w, h, false, Minecraft.ON_OSX);
            }
            for (int k = 0; k < buferes; k++) {
                if (pbo[k] == 0) pbo[k] = GL15.glGenBuffers();
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[k]);
                GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, (long) w * h * 4, GL15.GL_STREAM_READ);
                lleno[k] = false;
                dato[k] = null;
            }
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        }
        ancho = w;
        alto = h;
    }

    /** Un fotograma más del juego (para saber cuánto lleva esperando cada lectura). */
    public void nuevoFotograma() {
        fotogramas++;
    }

    /** Si hay un búfer libre para otra copia. */
    public boolean hayLibre() {
        for (int k = 0; k < buferes; k++)
            if (!lleno[k]) return true;
        return false;
    }

    /**
     * Copia ese trozo de la ventana ({@code {x0, y0, x1, y1}}, en píxeles de verdad desde arriba a la izquierda),
     * reducido a {@link #ancho()}×{@link #alto()}, a un búfer libre, sin esperar a la tarjeta gráfica. Se llama con el
     * mundo ya dibujado (al empezar a dibujar el móvil, donde nadie tiene puesto el recorte).
     *
     * @return si se ha podido (hay búfer libre y el trozo no es demasiado pequeño)
     */
    public boolean copiar(int[] trozo, int ordenCopia, Object datoCopia) {
        int k = -1;
        for (int i = 0; i < buferes && k < 0; i++)
            if (!lleno[i]) k = i;
        if (k < 0 || destino == null) return false;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        int H = main.height;
        int x0 = Math.max(0, trozo[0]), y0 = Math.max(0, trozo[1]), x1 = Math.min(main.width, trozo[2]), y1 = Math.min(H, trozo[3]);
        if (x1 - x0 < Imagenes.MIN_LADO || y1 - y0 < Imagenes.MIN_LADO) return false;
        // la copia respeta el recorte (scissor): se quita (en Miscelánea, con él puesto salía negra). Esto se llama al
        // empezar a dibujar la pantalla del móvil, donde nadie lo tiene puesto, así que se quita con el estado que lleva
        // el juego (sin preguntar a la tarjeta) y no hace falta volver a ponerlo
        RenderSystem.disableScissor();
        try {
            int textura = main.getColorTextureId();
            if (lector == 0) lector = GL30.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, lector);
            // se engancha en cada copia: al cambiar el tamaño de la ventana (o con F11) el juego rehace la textura de la
            // pantalla y puede darle el mismo número, así que mirar si el número ha cambiado no basta
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, textura, 0);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, destino.frameBufferId);
            // en la tarjeta gráfica, la y va de abajo arriba
            GlStateManager._glBlitFrameBuffer(x0, H - y1, x1, H - y0, 0, 0, ancho, alto, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, destino.frameBufferId);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[k]);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            GL11.glReadPixels(0, 0, ancho, alto, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            main.bindWrite(false);
        }
        lleno[k] = true;
        orden[k] = ordenCopia;
        fotogramaDe[k] = fotogramas;
        dato[k] = datoCopia;
        return true;
    }

    /** Lee los búferes que ya están (o todos, si {@code todos}), de menor a mayor orden, y se los pasa a {@code alListo}. */
    public void recoger(boolean todos, Leido alListo) {
        while (true) {
            int k = -1;
            for (int i = 0; i < buferes; i++)
                if (lleno[i] && (todos || fotogramas - fotogramaDe[i] >= espera) && (k < 0 || orden[i] < orden[k])) k = i;
            if (k < 0) return;
            long t0 = System.nanoTime();
            int[] px = null;
            try {
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[k]);
                ByteBuffer b = GL15.glMapBuffer(GL21.GL_PIXEL_PACK_BUFFER, GL15.GL_READ_ONLY);
                if (b != null) {
                    // RGBA en bytes: leído como enteros «little endian», cada uno es 0xAABBGGRR; y las filas, de abajo arriba
                    IntBuffer ib = b.order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
                    px = new int[ancho * alto];
                    for (int y = 0; y < alto; y++) {
                        ib.position((alto - 1 - y) * ancho);
                        ib.get(px, y * ancho, ancho);
                    }
                    GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
                }
            } catch (RuntimeException e) {
                Nova3.LOG.warn("[Captura] No se ha podido leer un trozo de la pantalla", e);
                px = null;
            } finally {
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            }
            lleno[k] = false;
            Object d = dato[k];
            dato[k] = null;
            double ms = (System.nanoTime() - t0) / 1e6;
            if (px != null) alListo.leido(px, orden[k], d, ms);
        }
    }

    /** Suelta lo de la tarjeta gráfica (búferes, la imagen pequeña y el framebuffer de leer). En el hilo del juego. */
    public void liberar() {
        for (int k = 0; k < buferes; k++) {
            if (pbo[k] != 0) GL15.glDeleteBuffers(pbo[k]);
            pbo[k] = 0;
            lleno[k] = false;
            dato[k] = null;
        }
        if (destino != null) destino.destroyBuffers();
        destino = null;
        if (lector != 0) GL30.glDeleteFramebuffers(lector);
        lector = 0;
    }

    /** Si tiene algo puesto en la tarjeta gráfica. */
    public boolean tieneRecursos() {
        if (destino != null || lector != 0) return true;
        for (int p : pbo)
            if (p != 0) return true;
        return false;
    }

    /** Convierte píxeles leídos ({@code 0xAABBGGRR}) a los de una imagen normal ({@code 0xRRGGBB}). */
    public static int[] aRgb(int[] abgr) {
        int[] px = new int[abgr.length];
        for (int i = 0; i < px.length; i++) {
            int c = abgr[i];
            px[i] = ((c & 0xFF) << 16) | (c & 0xFF00) | ((c >> 16) & 0xFF);
        }
        return px;
    }
}
