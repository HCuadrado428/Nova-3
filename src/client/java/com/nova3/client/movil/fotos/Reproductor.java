package com.nova3.client.movil.fotos;

import com.mojang.blaze3d.systems.RenderSystem;
import com.nova3.Nova3;
import com.nova3.movil.fotos.Imagenes;
import com.nova3.movil.fotos.VideoArchivo;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Reproduce un vídeo dentro del móvil, a su velocidad real: cada fotograma se ve el tiempo que dice su marca, vaya el
 * juego a los FPS que vaya. El vídeo se baja entero ({@link FotosCliente#video}) y sus fotogramas se descomprimen de
 * uno en uno, un par por delante del que se ve, fuera del hilo del juego ({@link VideosCliente#FONDO}), ya como imagen
 * nativa. Se dibuja en una sola textura del tamaño del vídeo: cuando cambia el fotograma, se copia de golpe y se sube.
 *
 * <p>Mientras no hay fotograma se ve la miniatura. Lo crea y lo suelta {@link VideosCliente}: si deja de dibujarse un
 * rato, se libera (textura y fotogramas) solo.
 */
public final class Reproductor {

    /** Fotogramas que se descomprimen por delante del que se ve. */
    private static final int POR_DELANTE = 3;

    public final String id;
    /** Si vuelve a empezar al acabar (Minegram) o se para (con play/pausa). */
    public final boolean bucle;
    private byte[] datos;
    private VideoArchivo.Indice ix;
    private boolean roto, reproduciendo = true;
    /** Por dónde va (ms), cuándo se movió por última vez y cuántas veces ha dado la vuelta. */
    private double pos;
    private long ultimo = -1;
    private int vueltas;
    // la textura y lo que lleva
    private DynamicTexture tex;
    private ResourceLocation textura;
    private int mostrado = -1;
    /** Los fotogramas ya descomprimidos (memoria fuera de Java: se cierran al quitarlos). */
    private final Map<Integer, NativeImage> listos = new HashMap<>();
    private final Set<Integer> haciendo = new HashSet<>();
    long usado = Util.getMillis();
    /** Sube al soltarlo: lo que termine de descomprimirse después se tira. */
    private int generacion;
    /** Cuántos fotogramas distintos se han enseñado (para la prueba). */
    private int cambios;

    Reproductor(String id, boolean bucle) {
        this.id = id;
        this.bucle = bucle;
    }

    /** Si ya tiene el vídeo y el primer fotograma. */
    public boolean listo() {
        return mostrado >= 0;
    }

    /** Si no se puede ver: no se puede leer, o el servidor ha dicho que ahora no lo puede mandar. */
    public boolean roto() {
        return roto || (ix == null && FotosCliente.sinVideo(id));
    }

    public boolean reproduciendo() {
        return reproduciendo;
    }

    /** Por dónde va (ms). */
    public int posicion() {
        return (int) pos;
    }

    /** Lo que dura (ms), o 0 si aún no se sabe. */
    public int duracion() {
        return ix == null ? 0 : ix.duracion;
    }

    public int vueltas() {
        return vueltas;
    }

    public int cambios() {
        return cambios;
    }

    /** Play o pausa. Si estaba parado al final, vuelve a empezar. */
    public void alternar() {
        if (!reproduciendo && ix != null && pos >= ix.duracion) pos = 0;
        reproduciendo = !reproduciendo;
        ultimo = Util.getMillis();
    }

    /** Salta a esa parte (0 a 1). */
    public void ir(double fraccion) {
        if (ix == null) return;
        pos = Math.max(0, Math.min(ix.duracion - 1, fraccion * ix.duracion));
        ultimo = Util.getMillis();
    }

    /** Lo que ha avanzado desde el último fotograma, al ritmo del reloj de verdad. */
    private void avanzar() {
        long ahora = Util.getMillis();
        if (ultimo < 0 || !reproduciendo || mostrado < 0) {
            ultimo = ahora;
            return;
        }
        // un parón muy largo (el juego se ha quedado colgado) no se salta medio vídeo
        pos += Math.min(500, ahora - ultimo);
        ultimo = ahora;
        if (pos >= ix.duracion) {
            if (bucle) {
                pos %= ix.duracion;
                vueltas++;
            } else {
                pos = ix.duracion;
                reproduciendo = false;
            }
        }
    }

    /** Pone al día lo que se ve. Se llama al dibujarlo. */
    private void actualizar() {
        usado = Util.getMillis();
        if (roto) return;
        if (ix == null) {
            datos = FotosCliente.video(id);
            if (datos == null) return;
            try {
                // en el cliente se admite cualquier cosa que tenga forma de vídeo (lo ha validado el servidor)
                ix = VideoArchivo.leer(datos, new VideoArchivo.Limites(4096, Integer.MAX_VALUE, Integer.MAX_VALUE, 1000, Integer.MAX_VALUE, 1));
            } catch (Imagenes.NoVale e) {
                Nova3.LOG.warn("[Vídeos] El vídeo {} no se puede leer: {}", id, e.getMessage());
                roto = true;
                return;
            }
        }
        avanzar();
        int i = ix.en(Math.min(pos, ix.duracion - 1));
        // los que ya no hacen falta, fuera (se quedan el que se ve y los de delante)
        listos.entrySet().removeIf(e -> {
            if (cerca(i, e.getKey())) return false;
            e.getValue().close();
            return true;
        });
        for (int k = 0; k <= POR_DELANTE; k++) descomprimir((i + k) % ix.n());
        NativeImage px = listos.get(i);
        if (i != mostrado && px != null) mostrar(i, px);
    }

    private boolean cerca(int i, int k) {
        int d = Math.floorMod(k - i, ix.n());
        return d <= POR_DELANTE;
    }

    private void descomprimir(int i) {
        if (listos.containsKey(i) || haciendo.contains(i)) return;
        haciendo.add(i);
        byte[] jpeg = ix.fotograma(datos, i);
        int gen = generacion;
        VideosCliente.FONDO.execute(() -> {
            NativeImage img = null;
            try {
                BufferedImage b = Imagenes.leerJpeg(jpeg, 4096);
                if (b.getWidth() == ix.ancho && b.getHeight() == ix.alto) {
                    int[] px = Imagenes.enteros(b);
                    // a una imagen nativa (ABGR), aquí y no en el hilo del juego
                    img = new NativeImage(ix.ancho, ix.alto, false);
                    int w = ix.ancho;
                    for (int y = 0; y < ix.alto; y++)
                        for (int x = 0; x < w; x++) {
                            int c = px[y * w + x];
                            img.setPixelRGBA(x, y, 0xFF000000 | ((c & 0xFF) << 16) | (c & 0xFF00) | ((c >> 16) & 0xFF));
                        }
                }
            } catch (Imagenes.NoVale | RuntimeException e) {
                if (img != null) img.close();
                img = null;
            }
            NativeImage listo = img;
            Minecraft.getInstance().execute(() -> {
                if (gen != generacion) {
                    if (listo != null) listo.close();
                    return;
                }
                haciendo.remove(i);
                if (listo != null) {
                    NativeImage antes = listos.put(i, listo);
                    if (antes != null) antes.close();
                }
            });
        });
    }

    /** Copia el fotograma a la textura de golpe y la sube a la tarjeta gráfica. */
    private void mostrar(int i, NativeImage px) {
        if (tex == null) {
            tex = new DynamicTexture(ix.ancho, ix.alto, false);
            tex.setFilter(true, false);
            tex.bind();
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            textura = VideosCliente.RANURAS.registrar(tex);
        }
        NativeImage img = tex.getPixels();
        if (img == null) return;
        img.copyFrom(px);
        tex.upload();
        if (mostrado != i) cambios++;
        mostrado = i;
    }

    /**
     * Lo dibuja en ese rectángulo: {@code llenar} lo recorta para llenarlo entero; si no, cabe entero, centrado. Si aún
     * no hay fotograma, la miniatura. @return dónde ha quedado (x, y, w, h), o null si no se ha dibujado nada
     */
    public int[] dibujar(GuiGraphics g, int x, int y, int w, int h, boolean llenar) {
        actualizar();
        if (mostrado < 0 || textura == null) {
            FotosCliente.Imagen mini = FotosCliente.imagen(id, FotosCliente.Forma.MINI);
            if (mini == null) return null;
            if (llenar) {
                mini.llenar(g, x, y, w, h);
                return new int[]{x, y, w, h};
            }
            return mini.caber(g, x, y, w, h);
        }
        int aw = ix.ancho, ah = ix.alto;
        RenderSystem.enableBlend();
        if (llenar) {
            float escala = Math.max((float) w / aw, (float) h / ah);
            float uw = w / escala, vh = h / escala;
            g.blit(textura, x, y, w, h, (aw - uw) / 2F, (ah - vh) / 2F, Math.round(uw), Math.round(vh), aw, ah);
            return new int[]{x, y, w, h};
        }
        float escala = Math.min((float) w / aw, (float) h / ah);
        int dw = Math.max(1, Math.round(aw * escala)), dh = Math.max(1, Math.round(ah * escala));
        int dx = x + (w - dw) / 2, dy = y + (h - dh) / 2;
        g.blit(textura, dx, dy, dw, dh, 0, 0, aw, ah, aw, ah);
        return new int[]{dx, dy, dw, dh};
    }

    /** Suelta la textura y los fotogramas (al dejar de verse). */
    void soltar() {
        generacion++;
        for (NativeImage img : listos.values()) img.close();
        listos.clear();
        haciendo.clear();
        if (tex != null) VideosCliente.RANURAS.soltar(textura, tex);
        tex = null;
        textura = null;
        mostrado = -1;
    }
}
