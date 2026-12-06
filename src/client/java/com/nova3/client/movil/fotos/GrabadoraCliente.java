package com.nova3.client.movil.fotos;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.nova3.Nova3;
import com.nova3.client.movil.red.SubidasCliente;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.fotos.Hilos;
import com.nova3.movil.fotos.Imagenes;
import com.nova3.movil.fotos.VideoArchivo;
import com.nova3.movil.fotos.Videos;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Graba vídeos cortos con la cámara del móvil.
 *
 * <p><b>Al ritmo del reloj de verdad.</b> El tiempo se parte en huecos de {@link #MS} ms (10 por segundo). En cada
 * fotograma que dibuja el juego, si ha empezado un hueco nuevo, se toma la imagen y se le pone la marca de tiempo de
 * su hueco. Si el juego va a menos de 10 FPS, algunos huecos se quedan sin imagen y la anterior dura más (se ve hasta
 * la marca de la siguiente): el vídeo dura siempre lo que ha durado de verdad, ni a cámara rápida ni lenta.
 *
 * <p><b>Sin tirones.</b> En el hilo del juego solo se hace lo que tiene que hacerse allí, y en pequeño: al empezar a
 * dibujar el móvil (el mundo ya está, sin HUD ni móvil, igual que en las fotos) se copia el visor, ya reducido, a un
 * {@link TextureTarget} pequeño con la tarjeta gráfica ({@code glBlitFramebuffer}), y se pide su lectura a un búfer
 * de píxeles ({@code GL_PIXEL_PACK_BUFFER}) sin esperar. Dos fotogramas después, cuando la tarjeta ya ha terminado, se
 * copian esos bytes (unos 400 KB) a memoria y el filtro y el JPEG se hacen en otro hilo ({@link #FONDO}). Hay tope de
 * fotogramas sin comprimir a la vez ({@link #MAX_PENDIENTES}) y de lo que ocupa lo comprimido (lo que admite el
 * servidor): si se llega, se salta el hueco o se para la grabación.
 *
 * <p><b>Tamaño.</b> El vídeo mide lo que el visor en pantalla, sin pasar de 360×480 (nunca se amplía).
 *
 * <p><b>Parones.</b> Si el juego se queda parado más de lo que puede durar un fotograma, al armar el vídeo el hueco se
 * rellena repitiendo el fotograma anterior ({@link VideoArchivo#armar}), y lo armado se comprueba con las mismas reglas
 * que el servidor antes de subirlo: nunca se sube algo que el servidor vaya a rechazar por sus tiempos.
 *
 * <p><b>La tarjeta gráfica.</b> Los búferes de lectura y la imagen pequeña se crean al empezar a grabar y se sueltan al
 * parar, al salir del servidor y al cambiar de tamaño. El visor se lee por un framebuffer propio que solo lleva la
 * textura de la pantalla: así no hay que preguntar ni tocar de qué adjunto lee la pantalla.
 */
public final class GrabadoraCliente {

    private GrabadoraCliente() {}

    public static final int MS = 1000 / Videos.FPS;
    public static final int ANCHO_MAX = 360, ALTO_MAX = 480;
    /** Búferes de lectura, fotogramas que se esperan antes de leerlos y fotogramas sin comprimir que puede haber a la vez. */
    private static final int BUFERES = 4, ESPERA_FOTOGRAMAS = 2, MAX_PENDIENTES = 4;
    /** Calidad con que se empieza a comprimir cada fotograma (baja sola si no cabe en lo que le toca). */
    public static final float CALIDAD = 0.82F;
    /** Lo que se considera un mantener el disparador (no un toque): al soltar, se para. */
    public static final long MS_MANTENER = 500L;

    static final ExecutorService FONDO = Hilos.grupo("Nova3-Grabar", 2);

    /** Lo que ha salido del último vídeo (para la prueba en el juego y los avisos). */
    public record Resultado(int ancho, int alto, int fotogramas, int duracion, int bytes, int saltados, int coloresMin, int brilloMedio,
                            double msCopiaMedia, double msCopiaMax, double msLecturaMedia, double msLecturaMax, int fpsJuego) {}

    // el estado
    private static boolean grabando, guardando;
    private static long inicioNs;
    private static int ultimoHueco, ancho, alto, maxMs, presupuesto, limiteBytes;
    private static TextureTarget destino;
    /** El framebuffer por el que se lee la pantalla, y la textura que lleva puesta. */
    private static int lector, lectorTextura = -1;
    private static final int[] PBO = new int[BUFERES], PBO_TIEMPO = new int[BUFERES];
    private static final long[] PBO_FOTOGRAMA = new long[BUFERES];
    private static final boolean[] PBO_LLENO = new boolean[BUFERES];
    private static final Filtro[] PBO_FILTRO = new Filtro[BUFERES];
    private static long fotogramas;
    private static int generacion;
    private static final TreeMap<Integer, byte[]> HECHOS = new TreeMap<>();
    private static final AtomicInteger PENDIENTES = new AtomicInteger();
    private static final AtomicLong BYTES = new AtomicLong();
    private static volatile int[] primero;
    private static volatile int coloresMin, brilloSuma, brillos;
    // lo que tarda (en el hilo del juego)
    private static int copias, lecturas, saltados;
    private static double copiaTotal, copiaMax, lecturaTotal, lecturaMax;
    /** El último vídeo y cuántos ha guardado el servidor en esta sesión. */
    public static volatile Resultado ultimo;
    public static int guardados;
    /** Cuándo se pulsó el disparador para empezar (para saber si se mantiene). */
    static long pulsadoEn;

    static void registrar() {
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(GrabadoraCliente::cancelar));
    }

    public static boolean grabando() {
        return grabando;
    }

    /** Si se está preparando o subiendo el último vídeo. */
    public static boolean guardando() {
        return guardando;
    }

    /** Lo que lleva grabado (ms). */
    public static int llevado() {
        return grabando && inicioNs != 0 ? (int) Math.min(maxMs, (System.nanoTime() - inicioNs) / 1_000_000L) : 0;
    }

    public static int maximo() {
        return grabando ? maxMs : FotosCliente.maxSegundosVideo * 1000;
    }

    /** Si se puede empezar a grabar ahora. */
    public static boolean listo() {
        return !grabando && !guardando && SubidasCliente.enMarcha() == 0 && CamaraCliente.enUso();
    }

    /**
     * Empieza a grabar. {@code visor} es dónde está el visor en la ventana ({@code {x0, y0, x1, y1}}): de ahí sale el
     * tamaño del vídeo. La primera imagen se toma en el próximo fotograma (ahí empieza el reloj).
     *
     * @return si ha empezado
     */
    public static boolean empezar(int[] visor) {
        if (!listo()) return false;
        if (FotosCliente.estadoRecibido && FotosCliente.videos >= FotosCliente.topeVideos) {
            CamaraCliente.avisar("movil.nova3.camara.error.lleno_videos", true);
            return false;
        }
        int vw = visor[2] - visor[0], vh = visor[3] - visor[1];
        if (vw < Imagenes.MIN_LADO || vh < Imagenes.MIN_LADO) return false;
        double f = Math.min(1.0D, Math.min((double) ANCHO_MAX / vw, (double) ALTO_MAX / vh));
        int w = Math.max(Imagenes.MIN_LADO, (int) Math.round(vw * f)), h = Math.max(Imagenes.MIN_LADO, (int) Math.round(vh * f));
        try {
            if (destino == null || destino.width != w || destino.height != h) {
                if (destino != null) destino.destroyBuffers();
                destino = null;
                destino = new TextureTarget(w, h, false, Minecraft.ON_OSX);
            }
            for (int k = 0; k < BUFERES; k++) {
                if (PBO[k] == 0) PBO[k] = GL15.glGenBuffers();
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, PBO[k]);
                GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, (long) w * h * 4, GL15.GL_STREAM_READ);
                PBO_LLENO[k] = false;
            }
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        } catch (RuntimeException e) {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            liberar();
            Nova3.LOG.error("[Vídeo] No se puede preparar la grabación", e);
            CamaraCliente.avisar("movil.nova3.camara.error", true);
            return false;
        }
        ancho = w;
        alto = h;
        maxMs = Math.max(1, FotosCliente.maxSegundosVideo) * 1000;
        int maxFotogramas = maxMs / MS + 1;
        int maxBytes = FotosCliente.maxVideoBytes;
        // lo que le toca a cada fotograma, con margen, y lo más que puede ocupar todo
        limiteBytes = maxBytes - VideoArchivo.cabecera(maxFotogramas);
        presupuesto = Math.min(Videos.MAX_FOTOGRAMA, Math.max(4096, (int) (limiteBytes * 0.95D / maxFotogramas)));
        generacion++;
        synchronized (HECHOS) {
            HECHOS.clear();
        }
        BYTES.set(0);
        PENDIENTES.set(0);
        primero = null;
        coloresMin = Integer.MAX_VALUE;
        brilloSuma = 0;
        brillos = 0;
        copias = lecturas = saltados = 0;
        copiaTotal = copiaMax = lecturaTotal = lecturaMax = 0;
        fotogramas = 0;
        inicioNs = 0;
        ultimoHueco = -1;
        grabando = true;
        Nova3.LOG.info("[Vídeo] Empieza la grabación: {}x{} (visor {}x{}), hasta {} s, {} KB por fotograma", w, h, vw, vh, maxMs / 1000, presupuesto / 1024);
        return true;
    }

    /**
     * Lo llama la cámara en cada fotograma mientras graba, al empezar a dibujar el móvil (el mundo ya está dibujado,
     * sin HUD ni móvil). {@code visor}: dónde está ahora el visor en la ventana.
     */
    static void fotograma(int[] visor) {
        if (!grabando) return;
        fotogramas++;
        long t0 = System.nanoTime();
        if (inicioNs == 0) inicioNs = t0;
        recoger(false);
        int ms = (int) ((t0 - inicioNs) / 1_000_000L);
        if (ms >= maxMs) {
            parar();
            return;
        }
        int hueco = ms / MS;
        if (hueco <= ultimoHueco) return;
        if (BYTES.get() > limiteBytes) {
            // ya no cabe más: se para con lo que hay
            CamaraCliente.avisar("movil.nova3.camara.video_lleno", false);
            parar();
            return;
        }
        int libre = -1;
        for (int k = 0; k < BUFERES && libre < 0; k++)
            if (!PBO_LLENO[k]) libre = k;
        if (libre < 0 || PENDIENTES.get() >= MAX_PENDIENTES) {
            // el ordenador no da para más: este hueco se queda sin imagen (la anterior dura más)
            saltados++;
            return;
        }
        long c0 = System.nanoTime();
        if (copiar(libre, visor, hueco * MS)) {
            ultimoHueco = hueco;
            double t = (System.nanoTime() - c0) / 1e6;
            copias++;
            copiaTotal += t;
            copiaMax = Math.max(copiaMax, t);
        }
    }

    /** Copia el visor (reducido) al búfer {@code k}, sin esperar a la tarjeta gráfica. @return si se ha podido */
    private static boolean copiar(int k, int[] visor, int tiempo) {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        int H = main.height;
        int x0 = Math.max(0, visor[0]), y0 = Math.max(0, visor[1]), x1 = Math.min(main.width, visor[2]), y1 = Math.min(H, visor[3]);
        if (x1 - x0 < Imagenes.MIN_LADO || y1 - y0 < Imagenes.MIN_LADO) return false;
        // la copia respeta el recorte (scissor): se quita (en Miscelánea, con él puesto salía negra). Esto se llama al
        // empezar a dibujar la pantalla del móvil, donde nadie lo tiene puesto, así que se quita con el estado que lleva
        // el juego (sin preguntar a la tarjeta) y no hace falta volver a ponerlo
        RenderSystem.disableScissor();
        try {
            // se lee por un framebuffer propio con la textura de la pantalla: siempre su primer adjunto de color, aunque
            // un pack de shaders deje la pantalla leyendo de otro, y sin preguntar ni cambiar nada de la pantalla
            int textura = main.getColorTextureId();
            if (lector == 0) lector = GL30.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, lector);
            if (lectorTextura != textura) {
                GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, textura, 0);
                lectorTextura = textura;
            }
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, destino.frameBufferId);
            // en la tarjeta gráfica, la y va de abajo arriba
            GlStateManager._glBlitFrameBuffer(x0, H - y1, x1, H - y0, 0, 0, ancho, alto, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, destino.frameBufferId);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, PBO[k]);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            GL11.glReadPixels(0, 0, ancho, alto, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            main.bindWrite(false);
        }
        PBO_LLENO[k] = true;
        PBO_TIEMPO[k] = tiempo;
        PBO_FOTOGRAMA[k] = fotogramas;
        PBO_FILTRO[k] = CamaraCliente.filtro;
        return true;
    }

    /** Lee los búferes que ya están (o todos, al parar) y manda sus fotogramas a comprimir, en orden. */
    private static void recoger(boolean todos) {
        while (true) {
            int k = -1;
            for (int i = 0; i < BUFERES; i++)
                if (PBO_LLENO[i] && (todos || fotogramas - PBO_FOTOGRAMA[i] >= ESPERA_FOTOGRAMAS) && (k < 0 || PBO_TIEMPO[i] < PBO_TIEMPO[k])) k = i;
            if (k < 0) return;
            long t0 = System.nanoTime();
            int[] px = null;
            try {
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, PBO[k]);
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
                Nova3.LOG.warn("[Vídeo] No se ha podido leer un fotograma", e);
                px = null;
            } finally {
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            }
            PBO_LLENO[k] = false;
            double t = (System.nanoTime() - t0) / 1e6;
            lecturas++;
            lecturaTotal += t;
            lecturaMax = Math.max(lecturaMax, t);
            if (px != null) comprimir(px, PBO_TIEMPO[k], PBO_FILTRO[k]);
        }
    }

    /** Filtro y JPEG, fuera del hilo del juego. */
    private static void comprimir(int[] abgr, int tiempo, Filtro filtro) {
        PENDIENTES.incrementAndGet();
        int gen = generacion, w = ancho, h = alto, tope = presupuesto;
        FONDO.execute(() -> {
            try {
                int[] px = new int[abgr.length];
                for (int i = 0; i < px.length; i++) {
                    int c = abgr[i];
                    px[i] = ((c & 0xFF) << 16) | (c & 0xFF00) | ((c >> 16) & 0xFF);
                }
                filtro.aplicar(px, w, h);
                byte[] jpeg = Imagenes.jpegQueQuepa(Imagenes.deEnteros(px, w, h), CALIDAD, tope);
                int[] m = CamaraCliente.medir(px);
                if (jpeg != null && gen == generacion) {
                    synchronized (HECHOS) {
                        HECHOS.put(tiempo, jpeg);
                        if (tiempo == 0 || primero == null) primero = px;
                        coloresMin = Math.min(coloresMin, m[0]);
                        brilloSuma += m[1];
                        brillos++;
                    }
                    BYTES.addAndGet(jpeg.length);
                }
            } catch (Throwable e) {
                Nova3.LOG.warn("[Vídeo] No se ha podido comprimir un fotograma", e);
            } finally {
                PENDIENTES.decrementAndGet();
            }
        });
    }

    /** Para y guarda lo grabado (se prepara en otro hilo y se sube por trozos). */
    public static void parar() {
        if (!grabando) return;
        grabando = false;
        int duracion = inicioNs == 0 ? 0 : (int) Math.min(maxMs, (System.nanoTime() - inicioNs) / 1_000_000L);
        long fotogramasJuego = fotogramas;
        recoger(true);
        // ya está todo leído: la tarjeta gráfica no tiene que guardar nada más
        liberar();
        int gen = generacion, w = ancho, h = alto, maxSegundos = Math.max(1, maxMs / 1000);
        double cMedia = copias == 0 ? 0 : copiaTotal / copias, lMedia = lecturas == 0 ? 0 : lecturaTotal / lecturas;
        double cMax = copiaMax, lMax = lecturaMax;
        int saltos = saltados;
        int fps = duracion <= 0 ? 0 : (int) Math.round(fotogramasJuego * 1000.0D / duracion);
        guardando = true;
        CamaraCliente.avisar("movil.nova3.camara.guardando", false);
        CamaraCliente.avisoTics = 20 * 30;
        Minecraft mc = Minecraft.getInstance();
        CamaraCliente.FONDO.execute(() -> {
            // se esperan los fotogramas que aún se estén comprimiendo
            long limite = System.currentTimeMillis() + 10_000L;
            while (PENDIENTES.get() > 0 && System.currentTimeMillis() < limite) {
                try {
                    Thread.sleep(5);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            List<byte[]> lista = new ArrayList<>();
            int[] tiempos;
            int[] px1;
            int cMin, brillo;
            synchronized (HECHOS) {
                tiempos = new int[HECHOS.size()];
                int i = 0;
                for (Map.Entry<Integer, byte[]> e : HECHOS.entrySet()) {
                    tiempos[i++] = e.getKey();
                    lista.add(e.getValue());
                }
                px1 = primero;
                cMin = coloresMin == Integer.MAX_VALUE ? 0 : coloresMin;
                brillo = brillos == 0 ? 0 : brilloSuma / brillos;
            }
            String error = null;
            byte[] video = null;
            int dur = duracion, n = tiempos.length;
            if (gen != generacion) return;
            if (lista.isEmpty() || px1 == null) error = "movil.nova3.camara.error";
            else if (duracion < Videos.MIN_DURACION_MS) error = "movil.nova3.camara.video_corto";
            else {
                // los parones, rellenos; y se mira con las reglas del servidor antes de subir nada
                VideoArchivo.Limites l = Videos.limites(maxSegundos);
                VideoArchivo.Armado a = VideoArchivo.armar(w, h, tiempos, lista, duracion, MS, FotosCliente.maxVideoBytes, l);
                if (a == null) error = "movil.nova3.camara.error";
                else {
                    try {
                        VideoArchivo.leer(a.datos(), l);
                        video = a.datos();
                        dur = a.duracion();
                        n = a.tiempos().length;
                        if (n != tiempos.length)
                            Nova3.LOG.info("[Vídeo] {} fotogramas repetidos para rellenar parones (o quitados para que quepa)", n - tiempos.length);
                    } catch (Imagenes.NoVale e) {
                        Nova3.LOG.warn("[Vídeo] Lo grabado no vale ({}): no se sube", e.getMessage());
                        error = "movil.nova3.camara.error." + e.getMessage();
                    }
                }
            }
            String mini = error == null ? FotosCliente.prepararLocal(px1, w, h) : null;
            Resultado res = video == null ? null : new Resultado(w, h, n, dur, video.length, saltos, cMin, brillo, cMedia, cMax, lMedia, lMax, fps);
            String fallo = error;
            byte[] listo = video;
            mc.execute(() -> {
                if (gen != generacion) return;
                if (fallo != null) {
                    guardando = false;
                    CamaraCliente.avisar(fallo, true);
                    return;
                }
                ultimo = res;
                CamaraCliente.ultimaMiniatura = mini;
                Nova3.LOG.info("[Vídeo] Grabado: {}x{}, {} fotogramas en {} ms ({} huecos saltados), {} KB; juego a {} FPS; copia en la tarjeta {} ms de media ({} máx), lectura {} ms ({} máx)",
                        res.ancho(), res.alto(), res.fotogramas(), res.duracion(), res.saltados(), res.bytes() / 1024, res.fpsJuego(),
                        String.format("%.2f", res.msCopiaMedia()), String.format("%.2f", res.msCopiaMax()),
                        String.format("%.2f", res.msLecturaMedia()), String.format("%.2f", res.msLecturaMax()));
                SubidasCliente.subir(Fotos.CAMARA.id(), Videos.TIPO, listo, motivo -> {
                    guardando = false;
                    if (motivo == null) {
                        guardados++;
                        CamaraCliente.avisar("movil.nova3.camara.video_guardado", false);
                    } else CamaraCliente.avisar("movil.nova3.camara.error." + motivo, true);
                });
            });
        });
    }

    /** Tira la grabación (al salir del servidor). */
    static void cancelar() {
        grabando = false;
        guardando = false;
        generacion++;
        liberar();
        synchronized (HECHOS) {
            HECHOS.clear();
        }
    }

    /** Suelta lo de la tarjeta gráfica (búferes de lectura, la imagen pequeña y el framebuffer de leer). En el hilo del juego. */
    static void liberar() {
        for (int k = 0; k < BUFERES; k++) {
            if (PBO[k] != 0) GL15.glDeleteBuffers(PBO[k]);
            PBO[k] = 0;
            PBO_LLENO[k] = false;
        }
        if (destino != null) destino.destroyBuffers();
        destino = null;
        if (lector != 0) GL30.glDeleteFramebuffers(lector);
        lector = 0;
        lectorTextura = -1;
    }

    /** Si tiene algo puesto en la tarjeta gráfica (para la prueba en el juego). */
    public static boolean tieneRecursos() {
        if (destino != null || lector != 0) return true;
        for (int p : PBO)
            if (p != 0) return true;
        return false;
    }
}
