package com.nova3.client.movil.fotos;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.nova3.Nova3;
import com.nova3.client.movil.MovilScreen;
import com.nova3.client.movil.red.SubidasCliente;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.fotos.Imagenes;
import com.nova3.registro.Sonidos;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;

/**
 * La cámara del móvil en el cliente: el visor, el zoom, el selfie y cómo se saca la foto.
 *
 * <p><b>El visor no copia nada.</b> Mientras la app Cámara está a la vista, el móvil deja un hueco por el que se ve el
 * mundo que el juego ya está dibujando (a sus FPS, con su calidad y sus shaders), sin el HUD, sin la mano ni el
 * recuadro del bloque ({@code options.hideGui}). El ratón mueve la cabeza como una mira. Al salir de la cámara, todo
 * vuelve a como estaba.
 *
 * <p><b>El selfie</b> sale del móvil que el jugador sostiene: la cámara se pone delante de su cara, a la distancia del
 * brazo ({@link #DIST_MANO}) o del palo ({@link #DIST_PALO}), mirándole ({@link EncuadreSelfie}), con un gran angular
 * fijo ({@link #FOV_SELFIE}), y el jugador se dibuja con el brazo levantado y el móvil en la mano
 * ({@link SelfiesCliente}). La rueda acerca o aleja el móvil; P salta entre mano y palo. El palo hay que llevarlo
 * encima ({@link com.nova3.movil.fotos.PaloSelfie}): sin él la rueda no pasa de {@link #DIST_MAX_MANO} y, si se suelta
 * con el palo puesto, se vuelve a la mano. Por debajo es la vista frontal en tercera persona de vanilla, con la cámara
 * cambiada de sitio.
 *
 * <p><b>La foto</b> se hace con el mismo mecanismo que F2: la imagen final del fotograma
 * ({@link Screenshot#takeScreenshot}). Al disparar se marca que el fotograma siguiente es «de foto»: en él el móvil no
 * se dibuja, el HUD tampoco, y el mundo se dibuja con más zoom ({@link #fovDelMundo}), justo el que hace que lo
 * que se veía por el visor ocupe todo el alto de la ventana. Así la foto es exactamente el encuadre del visor, pero a
 * toda la resolución de la pantalla. Ese zoom se mantiene {@link #FOTOGRAMAS_CAPTURA} fotogramas, tapados por el
 * destello blanco, y se lee en el último, al empezar a dibujar el móvil (el mundo, y con shaders su última pasada, ya
 * están; los avisos de logros aún no). Con Iris no hay zoom: se recorta el visor a la resolución que tiene en pantalla
 * ({@link #SIN_ZOOM_DE_FOTO}). Recortar,
 * reescalar, el filtro y el JPEG se hacen fuera del hilo del juego; después la foto se sube por trozos.
 */
public final class CamaraCliente {

    private CamaraCliente() {}

    public static final float ZOOM_MAX = 4F;
    /** Lo que dura el destello al disparar, en tics. */
    public static final int FLASH = 6;
    /** Calidad del JPEG con que se empieza (baja sola si la foto no cabe en el tope del servidor). */
    public static final float CALIDAD = 0.92F;
    /**
     * Fotogramas que se dibujan con el zoom de la foto (bajo el destello) antes de leerla: con shaders que mezclan
     * fotogramas (TAA, desenfoque de movimiento) el primero después del salto de zoom saldría borroso.
     */
    public static final int FOTOGRAMAS_CAPTURA = 3;
    /** Tiempo mínimo entre dos fotos (el servidor admite una cada 1,5 s). */
    public static final long MS_ENTRE_FOTOS = 2_000L;
    /** Hilos propios para preparar fotos y texturas (no los del juego). */
    static final java.util.concurrent.ExecutorService FONDO = com.nova3.movil.fotos.Hilos.grupo("Nova3-Fotos-Cliente", 2);
    /**
     * Con Iris (shaders) no se hace el zoom de la foto: se recorta el visor tal cual, a la resolución que tiene en
     * pantalla. Así nada cambia de un fotograma a otro y los efectos temporales del pack no la emborronan.
     */
    public static final boolean SIN_ZOOM_DE_FOTO = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris");

    /** Lo que se ha sacado en la última foto (para la prueba en el juego y la vista previa). */
    public record Resultado(byte[] jpeg, int ancho, int alto, int colores, int brillo, Filtro filtro) {}

    // lo que elige el jugador
    public static boolean selfie;
    /** Si el disparador graba vídeo (y no hace fotos). */
    public static boolean video;
    public static float zoom = 1F;
    /** Distancias del selfie: la más corta, con la mano, desde la que cuenta como palo, con el palo y la más larga. */
    public static final double DIST_MIN = 0.7D, DIST_MANO = 1.0D, DIST_CAMBIO = 1.45D, DIST_PALO = 2.1D, DIST_MAX = 2.65D;
    /** Lo más lejos que llega el móvil sin palo selfie (antes de {@link #DIST_CAMBIO}). */
    public static final double DIST_MAX_MANO = 1.3D;
    /** Lo que se acerca o aleja el móvil con cada paso de la rueda. */
    public static final double PASO_DISTANCIA = 0.15D;
    /** Lo que se ve de alto por el visor en el selfie (grados): la cámara de delante es un gran angular. */
    public static final double FOV_SELFIE = 70.0D;

    /** En el selfie: lo lejos que está el móvil de los ojos (bloques). */
    public static double distancia = DIST_MANO;
    public static Filtro filtro = Filtro.NORMAL;

    // el modo cámara (lo que se cambia del juego mientras se usa, y cómo estaba)
    private static boolean aplicado, hideGuiAntes;
    private static CameraType camaraAntes = CameraType.FIRST_PERSON;

    // la foto
    private static boolean disparando;
    private static int fotogramasQuedan;
    private static long ultimoDisparo;
    /** Lo que ocupa el visor del alto de la ventana (para el gran angular del selfie). */
    private static double fraccionVisor = 0.5D;
    private static double zoomCaptura = 1;
    private static int[] recorte;
    private static int procesando;
    /** Tics que le quedan al destello, y a los mensajitos de estado. */
    public static int flash, avisoTics;
    public static String aviso = "";
    public static boolean avisoMalo;
    /** La miniatura de la última foto (clave de {@link FotosCliente#local}) y lo que salió. */
    public static String ultimaMiniatura;
    public static volatile Resultado ultima;
    /** Cuántas fotos se han hecho y cuántas ha guardado el servidor en esta sesión. */
    public static int hechas, guardadas;
    private static byte[] recienSubida;

    static void registrar() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (flash > 0) flash--;
            if (avisoTics > 0) avisoTics--;
            // se ha soltado el palo con el palo puesto: con la mano
            if (aplicado && selfie && palo() && !tienePalo()) {
                distancia = DIST_MANO;
                avisar("movil.nova3.camara.sin_palo", true);
            }
            // la cámara ya no está a la vista: todo como estaba
            if (aplicado && !(mc.screen instanceof MovilScreen m && m.vista() instanceof VistaCamara)) restaurar();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(() -> {
            GrabadoraCliente.cancelar();
            restaurar();
            disparando = false;
            ultimaMiniatura = null;
        }));
        SelfiesCliente.registrar();
    }

    /**
     * Lo llama el visor en cada fotograma: pone el juego en modo cámara si no lo estaba. {@code visor} es dónde está el
     * visor en la ventana ({@code {x0, y0, x1, y1}}).
     */
    static void mantener(int[] visor) {
        Minecraft mc = Minecraft.getInstance();
        int alto = mc.getMainRenderTarget().height;
        if (alto > 0) fraccionVisor = Math.max(0.2D, Math.min(1.0D, (visor[3] - visor[1]) / (double) alto));
        if (!aplicado) {
            aplicado = true;
            hideGuiAntes = mc.options.hideGui;
            camaraAntes = mc.options.getCameraType();
        }
        mc.options.hideGui = true;
        CameraType quiero = selfie ? CameraType.THIRD_PERSON_FRONT : CameraType.FIRST_PERSON;
        if (mc.options.getCameraType() != quiero) mc.options.setCameraType(quiero);
    }

    /** Deja el juego como estaba antes de abrir la cámara. */
    public static void restaurar() {
        // si se estaba grabando, se guarda lo grabado
        GrabadoraCliente.parar();
        // un disparo que no llegó a su fotograma (se cerró el móvil justo entonces) no se queda pendiente
        disparando = false;
        fotogramasQuedan = 0;
        if (!aplicado) return;
        aplicado = false;
        Minecraft mc = Minecraft.getInstance();
        mc.options.hideGui = hideGuiAntes;
        mc.options.setCameraType(camaraAntes);
        distancia = DIST_MANO;
    }

    /** Si el juego está ahora en modo cámara. */
    public static boolean enUso() {
        return aplicado;
    }

    /** Si ahora mismo la cámara está en selfie (la de delante, a la vista). */
    public static boolean selfieActivo() {
        return aplicado && selfie;
    }

    /** Si el selfie es con el palo (lejos) y no con la mano. */
    public static boolean palo() {
        return distancia >= DIST_CAMBIO;
    }

    /** Si llevo un palo selfie encima (sin él, el selfie es solo con la mano). */
    public static boolean tienePalo() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && com.nova3.movil.fotos.PaloSelfie.lleva(mc.player);
    }

    /** Cómo me estoy haciendo un selfie ahora: nada, con la mano o con el palo ({@link com.nova3.movil.fotos.Selfies}). */
    public static int modoSelfie() {
        if (!selfieActivo()) return com.nova3.movil.fotos.Selfies.NADA;
        return palo() ? com.nova3.movil.fotos.Selfies.PALO : com.nova3.movil.fotos.Selfies.MANO;
    }

    /**
     * El campo de visión (grados) con que se dibuja el mundo en este fotograma: el del juego con el zoom de la cámara
     * o, en el selfie, el gran angular fijo; y en el fotograma de la foto, con el zoom que hace que el visor llene la
     * ventana.
     */
    public static double fovDelMundo(double fov) {
        if (!aplicado) return fov;
        double base = selfie ? fovSelfie() : conZoom(fov, zoom);
        return disparando ? conZoom(base, zoomCaptura) : base;
    }

    /** El campo de visión de toda la ventana con el que por el visor se ven {@link #FOV_SELFIE} grados de alto. */
    static double fovSelfie() {
        return Math.min(150.0D, Math.toDegrees(2.0D * Math.atan(Math.tan(Math.toRadians(FOV_SELFIE) / 2.0D) / fraccionVisor)));
    }

    /** El campo de visión (grados) con ese zoom: lo que se ve se amplía por {@code zoom} alrededor del centro. */
    public static double conZoom(double fov, double zoom) {
        return Math.toDegrees(2.0D * Math.atan(Math.tan(Math.toRadians(fov) / 2.0D) / zoom));
    }

    public static void cambiarZoom(double cuanto) {
        zoom = Math.max(1F, Math.min(ZOOM_MAX, zoom + (cuanto > 0 ? 0.5F : -0.5F)));
    }

    /** En el selfie, la rueda: hacia arriba acerca el móvil (como el zoom), hacia abajo lo aleja. */
    public static void cambiarDistancia(double cuanto) {
        double d = distancia + (cuanto > 0 ? -PASO_DISTANCIA : PASO_DISTANCIA);
        double max = tienePalo() ? DIST_MAX : DIST_MAX_MANO;
        distancia = Math.max(DIST_MIN, Math.min(max, Math.round(d * 100.0D) / 100.0D));
    }

    /** Salta entre el selfie con la mano y con el palo. Sin palo selfie encima, avisa de que hace falta. @return si ha cambiado */
    public static boolean alternarPalo() {
        if (!palo() && !tienePalo()) {
            avisar("movil.nova3.camara.sin_palo", true);
            return false;
        }
        distancia = palo() ? DIST_MANO : DIST_PALO;
        return true;
    }

    /** Cambia entre la cámara de atrás y la de delante (el selfie). */
    public static void alternarSelfie() {
        selfie = !selfie;
        zoom = 1F;
        distancia = DIST_MANO;
    }

    /** Gira la cabeza del jugador lo que se ha movido el ratón, como al jugar (más despacio con zoom). */
    static void girar(double dx, double dy) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        double s = mc.options.sensitivity().get() * 0.6D + 0.2D;
        double f = s * s * s * 8.0D / (selfie ? 1.0F : zoom);
        int invertir = mc.options.invertYMouse().get() ? -1 : 1;
        // en selfie el jugador se gira con el móvil delante: a la derecha, el encuadre va a la derecha; y para ver más
        // cielo (ratón hacia arriba) mira hacia abajo, así que baja el móvil y la cámara le mira desde abajo
        mc.player.turn(dx * f, dy * f * invertir * (selfie ? -1 : 1));
    }

    /** Si se puede disparar ahora. */
    public static boolean listo() {
        return aplicado && !disparando && procesando + SubidasCliente.enMarcha() < 2 && Util.getMillis() - ultimoDisparo >= MS_ENTRE_FOTOS;
    }

    /** Al abrir la cámara: sin zoom y, en el selfie, con la mano. */
    static void abrir() {
        zoom = 1F;
        distancia = DIST_MANO;
    }

    /**
     * Dispara: el fotograma siguiente será el de la foto. {@code hueco} es el visor, en píxeles de la ventana
     * ({@code {x0, y0, x1, y1}}): se calcula cuánto zoom hace falta para que ocupe todo lo que quepa de la ventana.
     *
     * @return si se ha disparado
     */
    public static boolean disparar(int[] hueco) {
        if (!listo()) return false;
        RenderTarget rt = Minecraft.getInstance().getMainRenderTarget();
        double w = rt.width, h = rt.height, cx = w / 2.0D, cy = h / 2.0D;
        double mitadX = Math.max(cx - hueco[0], hueco[2] - cx), mitadY = Math.max(cy - hueco[1], hueco[3] - cy);
        double k = Math.min(cx / Math.max(1, mitadX), cy / Math.max(1, mitadY));
        k = SIN_ZOOM_DE_FOTO ? 1.0D : Math.max(1.0D, Math.min(8.0D, k));
        int x0 = (int) Math.round(cx + (hueco[0] - cx) * k), y0 = (int) Math.round(cy + (hueco[1] - cy) * k);
        int x1 = (int) Math.round(cx + (hueco[2] - cx) * k), y1 = (int) Math.round(cy + (hueco[3] - cy) * k);
        recorte = new int[]{Math.max(0, x0), Math.max(0, y0), Math.min((int) w, x1), Math.min((int) h, y1)};
        zoomCaptura = k;
        disparando = true;
        fotogramasQuedan = FOTOGRAMAS_CAPTURA;
        ultimoDisparo = Util.getMillis();
        return true;
    }

    /** Si se está haciendo una foto (los fotogramas con su zoom, tapados por el destello). */
    public static boolean disparando() {
        return disparando;
    }

    /**
     * Lo llama la vista en cada fotograma de la foto, antes de dibujar el móvil: cuenta los fotogramas y, en el
     * último, lee la imagen. @return si este fotograma ya ha sido el de leerla
     */
    static boolean fotogramaDeFoto() {
        if (!disparando) return false;
        if (--fotogramasQuedan > 0) return false;
        capturar();
        return true;
    }

    /**
     * Lee la imagen del fotograma (ya dibujado el mundo, sin móvil ni HUD) y se la pasa al trabajo de fondo. Se
     * llama en el hilo de dibujado, al empezar a dibujar el móvil en el fotograma de la foto.
     */
    private static void capturar() {
        disparando = false;
        Minecraft mc = Minecraft.getInstance();
        int[] r = recorte;
        Filtro f = filtro;
        NativeImage img;
        try {
            img = Screenshot.takeScreenshot(mc.getMainRenderTarget());
        } catch (RuntimeException e) {
            Nova3.LOG.error("[Cámara] No se ha podido leer la imagen del juego", e);
            avisar("movil.nova3.camara.error", true);
            return;
        }
        flash = FLASH;
        hechas++;
        procesando++;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(Sonidos.MOVIL_FOTO, 1.0F));
        int maxBytes = FotosCliente.maxBytes;
        FONDO.execute(() -> procesar(img, r, f, maxBytes));
    }

    /** Recorta, reescala, filtra y comprime (fuera del hilo del juego). Luego, en él, la sube. */
    private static void procesar(NativeImage img, int[] r, Filtro f, int maxBytes) {
        Minecraft mc = Minecraft.getInstance();
        try {
            int w = Math.min(r[2], img.getWidth()) - r[0], h = Math.min(r[3], img.getHeight()) - r[1];
            if (w < Imagenes.MIN_LADO || h < Imagenes.MIN_LADO) throw new IllegalStateException("recorte vacío " + w + "x" + h);
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int c = img.getPixelRGBA(r[0] + x, r[1] + y);
                    // la imagen nativa es ABGR
                    px[y * w + x] = ((c & 0xFF) << 16) | (c & 0xFF00) | ((c >> 16) & 0xFF);
                }
            img.close();
            int[] m = Imagenes.caben(w, h, Fotos.MAX_LADO);
            if (m[0] != w || m[1] != h) {
                px = Imagenes.reescalar(px, w, h, m[0], m[1]);
                w = m[0];
                h = m[1];
            }
            f.aplicar(px, w, h);
            int[] cuenta = medir(px);
            byte[] jpeg = Imagenes.jpegQueQuepa(Imagenes.deEnteros(px, w, h), CALIDAD, maxBytes);
            if (jpeg == null) throw new IllegalStateException("la foto no cabe en " + maxBytes + " bytes");
            String mini = FotosCliente.prepararLocal(px, w, h);
            Resultado res = new Resultado(jpeg, w, h, cuenta[0], cuenta[1], f);
            mc.execute(() -> {
                procesando--;
                ultima = res;
                ultimaMiniatura = mini;
                subir(res);
            });
        } catch (Throwable e) {
            img.close();
            Nova3.LOG.error("[Cámara] No se ha podido preparar la foto", e);
            mc.execute(() -> {
                procesando--;
                avisar("movil.nova3.camara.error", true);
            });
        }
    }

    /** Cuántos colores distintos tiene (con 5 bits por canal) y su brillo medio (0 a 255): para ver que no es negra. */
    static int[] medir(int[] px) {
        boolean[] visto = new boolean[1 << 15];
        int distintos = 0;
        long brillo = 0;
        for (int c : px) {
            int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
            int k = ((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3);
            if (!visto[k]) {
                visto[k] = true;
                distintos++;
            }
            brillo += (299L * r + 587L * g + 114L * b) / 1000L;
        }
        return new int[]{distintos, px.length == 0 ? 0 : (int) (brillo / px.length)};
    }

    private static void subir(Resultado res) {
        avisar("movil.nova3.camara.guardando", false);
        avisoTics = 20 * 30;
        SubidasCliente.subir(Fotos.CAMARA.id(), Fotos.TIPO, res.jpeg(), motivo -> {
            if (motivo == null) {
                guardadas++;
                recienSubida = res.jpeg();
                avisar("movil.nova3.camara.guardada", false);
            } else avisar("movil.nova3.camara.error." + motivo, true);
        });
    }

    /** La foto que el servidor acaba de guardar (para no tener que bajarla otra vez), una sola vez. */
    static byte[] recienSubida() {
        byte[] r = recienSubida;
        recienSubida = null;
        return r;
    }

    static void avisar(String clave, boolean malo) {
        aviso = clave;
        avisoMalo = malo;
        avisoTics = 50;
    }
}
