package com.nova3.client.movil.fotos;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.nova3.Nova3;
import com.nova3.client.movil.AppCliente;
import com.nova3.client.movil.AppsCliente;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.red.BajadasCliente;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.fotos.FotoInfo;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.fotos.Imagenes;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Las fotos en el cliente: el registro de las apps Cámara y Fotos, lo que el servidor ha contado (cuántas hay, las
 * páginas de la galería) y la caché de imágenes.
 *
 * <p><b>La caché.</b> Los bytes que llegan (miniaturas y fotos enteras) se guardan en memoria con tope (cuántas
 * miniaturas y cuántos MB de fotos enteras), para no bajarlos cada vez. De ellos salen, fuera del hilo del juego, las
 * texturas que se dibujan ({@link Forma}: el cuadrado de la galería, la miniatura de los chats y la foto para verla
 * grande), ya reescaladas con buena calidad. Una textura que lleva un rato sin dibujarse se libera de la tarjeta
 * gráfica; al salir del servidor se libera todo.
 */
public final class FotosCliente {

    private FotosCliente() {}

    /** Las texturas que se hacen de cada foto, y cuánto mide su lado más largo. */
    public enum Forma {
        /** Recortada a cuadrado: la cuadrícula de la galería. */
        CUADRADO(128),
        /** La miniatura de un mensaje de chat. */
        MINI(240),
        /** Para verla a pantalla completa dentro del móvil. */
        GRANDE(640),
        /** Una publicación de Minegram (sale de la miniatura, a su tamaño). */
        PUBLICACION(320);

        final int lado;

        Forma(int lado) {
            this.lado = lado;
        }
    }

    /** Una textura lista para dibujar. */
    public static final class Imagen {
        public final ResourceLocation textura;
        public final int ancho, alto;
        final DynamicTexture tex;
        long usada = Util.getMillis();

        Imagen(ResourceLocation textura, DynamicTexture tex, int ancho, int alto) {
            this.textura = textura;
            this.tex = tex;
            this.ancho = ancho;
            this.alto = alto;
        }

        /** La dibuja rellenando ese rectángulo sin deformarla (lo que sobra por los lados se recorta). */
        public void llenar(GuiGraphics g, int x, int y, int w, int h) {
            usada = Util.getMillis();
            float escala = Math.max((float) w / ancho, (float) h / alto);
            float uw = w / escala, vh = h / escala;
            RenderSystem.enableBlend();
            g.blit(textura, x, y, w, h, (ancho - uw) / 2F, (alto - vh) / 2F, Math.round(uw), Math.round(vh), ancho, alto);
        }

        /** La dibuja entera dentro de ese rectángulo, centrada y sin deformarla. @return dónde ha quedado: x, y, w, h */
        public int[] caber(GuiGraphics g, int x, int y, int w, int h) {
            usada = Util.getMillis();
            float escala = Math.min((float) w / ancho, (float) h / alto);
            int dw = Math.max(1, Math.round(ancho * escala)), dh = Math.max(1, Math.round(alto * escala));
            int dx = x + (w - dw) / 2, dy = y + (h - dh) / 2;
            RenderSystem.enableBlend();
            g.blit(textura, dx, dy, dw, dh, 0, 0, ancho, alto, ancho, alto);
            return new int[]{dx, dy, dw, dh};
        }
    }

    // lo que ha contado el servidor
    public static int cuantas, tope = 200, maxBytes = 600 * 1024;
    /** Los vídeos: cuántos tengo, cuántos puedo tener, lo que puede ocupar cada uno y lo que puede durar (s). */
    public static int videos, topeVideos = 30, maxVideoBytes = 4096 * 1024, maxSegundosVideo = 15;
    public static boolean estadoRecibido;
    /** Mis fotos que se tienen, de la más nueva a la más vieja (por número). */
    public static final TreeMap<Long, FotoInfo> GALERIA = new TreeMap<>(Comparator.reverseOrder());
    public static boolean hayMas, galeriaRecibida;
    private static boolean pidiendoPagina;
    /** Cómo acabó el último «mandar a un chat»: la foto, el chat y si salió bien; {@code mandadas} cuenta respuestas. */
    public static String mandadaId = "";
    public static int mandadaChat = -1, mandadas;
    public static boolean mandadaBien;

    // la caché
    private static final int MAX_MINIS = 300, MAX_ENTERAS = 16 * 1024 * 1024, MAX_TEXTURAS = 96;
    private static final long TEXTURA_SIN_USAR_MS = 15_000L, PEDIDA_MS = 8_000L;
    /** Una textura usada hace menos de esto no se suelta aunque haya demasiadas (se está dibujando). */
    private static final long EN_USO_MS = 1_000L;
    /** Los nombres de las texturas, que se reutilizan; al soltar una se cierra de verdad (ver {@link com.nova3.client.movil.ui.RanurasTextura}). */
    private static final com.nova3.client.movil.ui.RanurasTextura RANURAS = new com.nova3.client.movil.ui.RanurasTextura("foto/t");
    /** Fotos pedidas a la vez (por debajo de las que el servidor lee a la vez por jugador: si no, alguna se queda sin contestar). */
    private static final int PEDIDAS_A_LA_VEZ = 4;
    private static final LinkedHashMap<String, byte[]> MINIS = new LinkedHashMap<>(16, 0.75F, true);
    private static final LinkedHashMap<String, byte[]> ENTERAS = new LinkedHashMap<>(16, 0.75F, true);
    private static int bytesEnteras;
    /** Los vídeos bajados (enteros: se reproducen de aquí), con su tope. */
    private static final int MAX_VIDEOS = 24 * 1024 * 1024;
    private static final LinkedHashMap<String, byte[]> VIDEOS = new LinkedHashMap<>(16, 0.75F, true);
    private static int bytesVideos;
    private static final Map<String, Imagen> IMAGENES = new HashMap<>();
    private static final Set<String> HACIENDO = new HashSet<>();
    private static final Set<String> NO_HAY = new HashSet<>();
    /** Los vídeos que el servidor ha dicho que no puede mandar, y cuándo: no se piden otra vez hasta {@link #SIN_VIDEO_MS} después. */
    private static final Map<String, Long> SIN_VIDEO = new HashMap<>();
    private static final long SIN_VIDEO_MS = 15_000L;
    private static final Map<String, Long> PEDIDAS = new HashMap<>();
    private static final java.util.concurrent.atomic.AtomicInteger LOCALES = new java.util.concurrent.atomic.AtomicInteger();
    /** Sube al salir del servidor: una textura que se termina de preparar después ya no vale y se tira. */
    private static volatile int generacion;

    public static void registrar() {
        AppsCliente.registrar(new AppCliente(Fotos.CAMARA, Ui.APP_CAMARA, VistaCamara::new));
        AppsCliente.registrar(new AppCliente(Fotos.APP, Ui.APP_FOTOS, VistaGaleria::new));
        CamaraCliente.registrar();
        VideosCliente.registrar();
        // si un admin le quita el móvil: la grabación en curso se tira (no se guarda ni se sube) y las subidas se cortan
        MovilCliente.alQuitarMovil(() -> {
            GrabadoraCliente.cancelar();
            com.nova3.client.movil.red.SubidasCliente.tirar(Fotos.CAMARA.id());
        });

        String app = Fotos.APP.id();
        MovilCliente.alRecibir(app, "estado", FotosCliente::estado);
        MovilCliente.alRecibir(Fotos.CAMARA.id(), "estado", FotosCliente::estado);
        MovilCliente.alRecibir(app, "pagina", b -> {
            boolean primera = b.readBoolean();
            boolean mas = b.readBoolean();
            List<FotoInfo> l = b.readList(FotoInfo::leer);
            if (primera) GALERIA.clear();
            for (FotoInfo f : l) GALERIA.put(f.n(), f);
            // lo de «quedan más» solo vale si esta página es la más vieja que se tiene
            if (primera || l.isEmpty() || GALERIA.lastKey() >= l.get(l.size() - 1).n()) hayMas = mas;
            galeriaRecibida = true;
            pidiendoPagina = false;
        });
        MovilCliente.alRecibir(app, "nueva", b -> {
            FotoInfo f = FotoInfo.leer(b);
            if (galeriaRecibida) GALERIA.put(f.n(), f);
            // la foto que acabo de hacer ya la tengo: no hace falta bajarla (un vídeo, sí: el servidor lo vuelve a armar)
            if (!f.video()) {
                byte[] mia = CamaraCliente.recienSubida();
                if (mia != null) guardarEntera(f.id(), mia);
            }
        });
        MovilCliente.alRecibir(app, "borrada", b -> olvidar(b.readUtf(Fotos.LARGO_ID)));
        MovilCliente.alRecibir(app, "no_hay", b -> {
            String id = b.readUtf(Fotos.LARGO_ID);
            NO_HAY.add(id);
            PEDIDAS.remove("m:" + id);
            PEDIDAS.remove("f:" + id);
            PEDIDAS.remove(com.nova3.movil.fotos.Videos.CLAVE + id);
        });
        // el servidor no puede mandar ese vídeo ahora: se dice «no se puede ver» y no se vuelve a pedir en un rato
        MovilCliente.alRecibir(app, "sin_video", b -> {
            String id = b.readUtf(Fotos.LARGO_ID);
            SIN_VIDEO.put(id, Util.getMillis());
            PEDIDAS.remove(com.nova3.movil.fotos.Videos.CLAVE + id);
        });
        MovilCliente.alRecibir(app, "mandada", b -> {
            mandadaId = b.readUtf(Fotos.LARGO_ID);
            mandadaChat = b.readVarInt();
            mandadaBien = b.readBoolean();
            mandadas++;
        });
        BajadasCliente.alRecibir(app, (clave, datos) -> {
            PEDIDAS.remove(clave);
            if (clave.startsWith("m:")) {
                MINIS.put(clave.substring(2), datos);
                while (MINIS.size() > MAX_MINIS) MINIS.remove(MINIS.keySet().iterator().next());
            } else if (clave.startsWith("f:")) guardarEntera(clave.substring(2), datos);
            else if (clave.startsWith(com.nova3.movil.fotos.Videos.CLAVE)) guardarVideo(clave.substring(2), datos);
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != null && mc.level.getGameTime() % 20 == 0) limpiarTexturas(false);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(FotosCliente::vaciar));
    }

    private static void estado(net.minecraft.network.FriendlyByteBuf b) {
        cuantas = b.readVarInt();
        tope = b.readVarInt();
        maxBytes = b.readVarInt();
        videos = b.readVarInt();
        topeVideos = b.readVarInt();
        maxVideoBytes = b.readVarInt();
        maxSegundosVideo = b.readVarInt();
        estadoRecibido = true;
    }

    private static void guardarEntera(String id, byte[] datos) {
        byte[] antes = ENTERAS.put(id, datos);
        if (antes != null) bytesEnteras -= antes.length;
        bytesEnteras += datos.length;
        Iterator<Map.Entry<String, byte[]>> it = ENTERAS.entrySet().iterator();
        while (bytesEnteras > MAX_ENTERAS && it.hasNext()) {
            Map.Entry<String, byte[]> e = it.next();
            if (e.getKey().equals(id)) continue;
            bytesEnteras -= e.getValue().length;
            it.remove();
        }
    }

    private static void guardarVideo(String id, byte[] datos) {
        byte[] antes = VIDEOS.put(id, datos);
        if (antes != null) bytesVideos -= antes.length;
        bytesVideos += datos.length;
        Iterator<Map.Entry<String, byte[]>> it = VIDEOS.entrySet().iterator();
        while (bytesVideos > MAX_VIDEOS && it.hasNext()) {
            Map.Entry<String, byte[]> e = it.next();
            if (e.getKey().equals(id)) continue;
            bytesVideos -= e.getValue().length;
            it.remove();
        }
    }

    /**
     * Los bytes de un vídeo ({@link com.nova3.movil.fotos.VideoArchivo}), o null si aún no se tienen (entonces se
     * piden y estarán en un rato).
     */
    public static byte[] video(String id) {
        byte[] v = VIDEOS.get(id);
        if (v == null && !sinVideo(id)) pedirVideo(id);
        return v;
    }

    /** Si el servidor ha dicho hace poco que no puede mandar ese vídeo (entonces se enseña «no se puede ver»). */
    public static boolean sinVideo(String id) {
        Long cuando = SIN_VIDEO.get(id);
        if (cuando == null) return false;
        if (Util.getMillis() - cuando < SIN_VIDEO_MS) return true;
        SIN_VIDEO.remove(id);
        return false;
    }

    /** Una foto borrada: fuera de la galería y de la caché. */
    private static void olvidar(String id) {
        GALERIA.values().removeIf(f -> f.id().equals(id));
        MINIS.remove(id);
        byte[] e = ENTERAS.remove(id);
        if (e != null) bytesEnteras -= e.length;
        byte[] v = VIDEOS.remove(id);
        if (v != null) bytesVideos -= v.length;
        NO_HAY.add(id);
        for (Forma f : Forma.values()) liberar(clave(id, f));
    }

    /**
     * Suelta lo que se tenga de esa foto (bytes y texturas) sin darla por borrada: la próxima vez que se dibuje se pide
     * otra vez al servidor. El panel lo usa con la foto de un reporte, para que cada vez que un admin la abre el
     * servidor lo sepa (y lo apunte).
     */
    public static void olvidarCopia(String id) {
        MINIS.remove(id);
        byte[] e = ENTERAS.remove(id);
        if (e != null) bytesEnteras -= e.length;
        NO_HAY.remove(id);
        PEDIDAS.remove("m:" + id);
        PEDIDAS.remove("f:" + id);
        for (Forma f : Forma.values()) liberar(clave(id, f));
    }

    private static void vaciar() {
        GALERIA.clear();
        galeriaRecibida = false;
        hayMas = false;
        pidiendoPagina = false;
        estadoRecibido = false;
        MINIS.clear();
        ENTERAS.clear();
        bytesEnteras = 0;
        VIDEOS.clear();
        bytesVideos = 0;
        NO_HAY.clear();
        SIN_VIDEO.clear();
        PEDIDAS.clear();
        HACIENDO.clear();
        generacion++;
        limpiarTexturas(true);
    }

    // ------------------------------------------------------------------ pedir cosas

    /** La app por la que se piden las fotos: la galería si está activa; si no, los chats; si no, Minegram. */
    private static String appParaPedir() {
        if (MovilCliente.APPS_ACTIVAS.contains(Fotos.APP.id())) return Fotos.APP.id();
        if (MovilCliente.APPS_ACTIVAS.contains(Chats.APP.id())) return Chats.APP.id();
        return MovilCliente.APPS_ACTIVAS.contains(MINEGRAM) ? MINEGRAM : Fotos.APP.id();
    }

    private static final String MINEGRAM = "minegram";

    /** Pide la primera página de la galería (la más nueva). */
    public static void pedirGaleria() {
        pidiendoPagina = true;
        MovilCliente.accion(Fotos.APP.id(), "pagina", b -> b.writeLong(Long.MAX_VALUE));
    }

    /** Pide la página siguiente si la hay y no se está pidiendo ya. */
    public static void pedirMas() {
        if (pidiendoPagina || !hayMas || GALERIA.isEmpty()) return;
        pidiendoPagina = true;
        long antes = GALERIA.lastKey();
        MovilCliente.accion(Fotos.APP.id(), "pagina", b -> b.writeLong(antes));
    }

    public static void borrar(String id) {
        MovilCliente.accion(Fotos.APP.id(), "borrar", b -> b.writeUtf(id, Fotos.LARGO_ID));
    }

    public static void mandar(String id, int chat) {
        MovilCliente.accion(Fotos.APP.id(), "mandar", b -> {
            b.writeUtf(id, Fotos.LARGO_ID);
            b.writeVarInt(chat);
        });
    }

    /** Si el servidor ha dicho que esa foto no existe (o que no la puedo ver). */
    public static boolean noHay(String id) {
        return NO_HAY.contains(id);
    }

    /**
     * Otra forma de pedir algo de una foto que no es la del móvil (el panel de admins pide por el suyo las fotos y los
     * vídeos que está mirando): recibe el id y el tipo ({@code m:} la miniatura, {@code f:} la entera, {@code v:} el
     * vídeo). Si dice que sí, ya lo ha pedido; llega igual, a esta caché. Por defecto, nunca.
     */
    public static java.util.function.BiPredicate<String, String> pedirAparte = (id, tipo) -> false;

    private static void pedir(String id, boolean entera) {
        pedir(id, entera ? "f:" : "m:");
    }

    private static void pedirVideo(String id) {
        pedir(id, com.nova3.movil.fotos.Videos.CLAVE);
    }

    /** Pide algo de una foto: {@code m:} la miniatura, {@code f:} la entera, {@code v:} el vídeo. */
    private static void pedir(String id, String tipo) {
        if (!Fotos.idValido(id) || NO_HAY.contains(id)) return;
        boolean entera = tipo.equals("f:"), video = tipo.equals(com.nova3.movil.fotos.Videos.CLAVE);
        String clave = tipo + id;
        long ahora = Util.getMillis();
        Long cuando = PEDIDAS.get(clave);
        if (cuando != null && ahora - cuando < PEDIDA_MS) return;
        PEDIDAS.values().removeIf(t -> ahora - t >= PEDIDA_MS);
        if (PEDIDAS.size() >= PEDIDAS_A_LA_VEZ) return;
        PEDIDAS.put(clave, ahora);
        if (pedirAparte.test(id, tipo)) return;
        String app = appParaPedir();
        // Minegram tiene sus propios nombres para esto («ver» es ver una publicación)
        String accion = app.equals(MINEGRAM) ? (video ? "foto_video" : entera ? "foto_entera" : "foto_mini") : video ? "video" : entera ? "ver" : "mini";
        MovilCliente.accion(app, accion, b -> b.writeUtf(id, Fotos.LARGO_ID));
    }

    // ------------------------------------------------------------------ texturas

    private static String clave(String id, Forma f) {
        return f.name().toLowerCase() + "_" + id;
    }

    /**
     * La textura de esa foto con esa forma, o null si todavía no está (entonces se pide al servidor o se prepara, y
     * estará en unos fotogramas). Llamarlo en cada fotograma en que se dibuja: así no se libera.
     */
    public static Imagen imagen(String id, Forma forma) {
        String k = clave(id, forma);
        Imagen im = IMAGENES.get(k);
        if (im != null) {
            im.usada = Util.getMillis();
            return im;
        }
        if (HACIENDO.contains(k) || NO_HAY.contains(id)) return null;
        // la grande sale de la foto entera; las pequeñas, de la miniatura (o de la entera, si ya se tiene)
        byte[] datos = forma == Forma.GRANDE ? ENTERAS.get(id) : MINIS.containsKey(id) ? MINIS.get(id) : ENTERAS.get(id);
        if (datos == null) {
            pedir(id, forma == Forma.GRANDE);
            return null;
        }
        HACIENDO.add(k);
        CamaraCliente.FONDO.execute(() -> {
            int[] px;
            int w, h;
            try {
                BufferedImage img = Imagenes.leerJpeg(datos, 4096);
                w = img.getWidth();
                h = img.getHeight();
                px = Imagenes.enteros(img);
            } catch (Imagenes.NoVale e) {
                Minecraft.getInstance().execute(() -> {
                    HACIENDO.remove(k);
                    NO_HAY.add(id);
                });
                return;
            }
            prepararTextura(k, px, w, h, forma);
        });
        return null;
    }

    /** La textura que ya se tenga con esa clave (sin pedir nada), o null. */
    public static Imagen local(String k) {
        Imagen im = IMAGENES.get(k);
        if (im != null) im.usada = Util.getMillis();
        return im;
    }

    /**
     * Prepara una textura a partir de píxeles que ya se tienen (la foto recién hecha). Se puede llamar desde
     * cualquier hilo: la textura estará en {@link #local} unos fotogramas después.
     *
     * @return la clave con la que se podrá pedir
     */
    public static String prepararLocal(int[] px, int w, int h) {
        String k = "local_" + LOCALES.getAndIncrement();
        prepararTextura(k, px, w, h, Forma.MINI);
        return k;
    }

    /** Reescala, pasa a una imagen nativa (fuera del hilo del juego) y la sube a la tarjeta gráfica (en él). */
    private static void prepararTextura(String k, int[] px, int w, int h, Forma forma) {
        Minecraft mc = Minecraft.getInstance();
        int gen = generacion;
        NativeImage nativa = null;
        try {
            nativa = hacerNativa(px, w, h, forma);
        } catch (Throwable e) {
            Nova3.LOG.warn("[Fotos] No se ha podido preparar una imagen", e);
            if (nativa != null) nativa.close();
            mc.execute(() -> HACIENDO.remove(k));
            return;
        }
        NativeImage lista = nativa;
        int ancho = lista.getWidth(), alto = lista.getHeight();
        mc.execute(() -> {
            // se ha salido del servidor mientras tanto: ya no hace falta
            if (gen != generacion) {
                lista.close();
                return;
            }
            HACIENDO.remove(k);
            try {
                // si ya había una con esa clave, fuera antes (la nueva se registra con el mismo nombre)
                liberar(k);
                DynamicTexture tex = new DynamicTexture(lista);
                tex.setFilter(true, false);
                // sin repetirse por los bordes: con el suavizado se colaría el borde de enfrente
                tex.bind();
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                ResourceLocation id = RANURAS.registrar(tex);
                IMAGENES.put(k, new Imagen(id, tex, ancho, alto));
            } catch (RuntimeException e) {
                Nova3.LOG.warn("[Fotos] No se ha podido subir una imagen a la tarjeta gráfica", e);
                lista.close();
            }
        });
    }

    /** La imagen nativa (ABGR) ya recortada y reescalada a su forma. */
    private static NativeImage hacerNativa(int[] px, int w, int h, Forma forma) {
        int[] fuente = px;
        int fw = w, fh = h;
        if (forma == Forma.CUADRADO) {
            // el centro, cuadrado
            int lado = Math.min(w, h), x0 = (w - lado) / 2, y0 = (h - lado) / 2;
            int[] c = new int[lado * lado];
            for (int y = 0; y < lado; y++) System.arraycopy(px, (y0 + y) * w + x0, c, y * lado, lado);
            fuente = c;
            fw = fh = lado;
        }
        int[] m = Imagenes.caben(fw, fh, forma.lado);
        int[] fin = Imagenes.reescalar(fuente, fw, fh, m[0], m[1]);
        NativeImage nativa = new NativeImage(m[0], m[1], false);
        try {
            for (int y = 0; y < m[1]; y++)
                for (int x = 0; x < m[0]; x++) {
                    int c = fin[y * m[0] + x];
                    // la imagen nativa es ABGR
                    nativa.setPixelRGBA(x, y, 0xFF000000 | ((c & 0xFF) << 16) | (c & 0xFF00) | ((c >> 16) & 0xFF));
                }
        } catch (RuntimeException e) {
            nativa.close();
            throw e;
        }
        return nativa;
    }

    private static void liberar(String k) {
        Imagen im = IMAGENES.remove(k);
        if (im != null) RANURAS.soltar(im.textura, im.tex);
    }

    /** Libera las texturas que llevan un rato sin dibujarse (o todas), y las más viejas si hay demasiadas. */
    private static void limpiarTexturas(boolean todas) {
        long limite = Util.getMillis() - TEXTURA_SIN_USAR_MS;
        for (String k : new ArrayList<>(IMAGENES.keySet()))
            if (todas || IMAGENES.get(k).usada < limite) liberar(k);
        if (IMAGENES.size() > MAX_TEXTURAS) {
            // las más viejas, pero nunca una que se está dibujando
            long enUso = Util.getMillis() - EN_USO_MS;
            List<Map.Entry<String, Imagen>> l = new ArrayList<>(IMAGENES.entrySet());
            l.sort(Comparator.comparingLong(e -> e.getValue().usada));
            int sobran = l.size() - MAX_TEXTURAS;
            for (int i = 0; i < l.size() && sobran > 0; i++) {
                if (l.get(i).getValue().usada >= enUso) break;
                liberar(l.get(i).getKey());
                sobran--;
            }
        }
    }

    /** Cuántas texturas de fotos hay vivas y cuántos nombres distintos se han usado (para la prueba). */
    public static String resumenTexturas() {
        return "vivas=" + RANURAS.vivas() + " hechas=" + RANURAS.registradas() + " nombres=" + RANURAS.nombres();
    }

    /** Cuántas texturas de fotos de esa forma hay ahora en la tarjeta gráfica (para la prueba). */
    public static int texturas(Forma forma) {
        String prefijo = forma.name().toLowerCase() + "_";
        return (int) IMAGENES.keySet().stream().filter(k -> k.startsWith(prefijo)).count();
    }
}
