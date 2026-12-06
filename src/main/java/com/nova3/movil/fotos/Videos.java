package com.nova3.movil.fotos;

import com.nova3.Nova3;
import com.nova3.config.Config;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.red.Bajadas;
import com.nova3.movil.red.MovilRed;
import com.nova3.movil.red.Subidas;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Los vídeos cortos de la cámara, en el servidor. Un vídeo es un elemento más de la galería ({@link DatosFotos}, con su
 * duración): el mismo id, el mismo índice, la misma miniatura ({@code <id>.min.jpg}, su primer fotograma), las mismas
 * reglas para verlo ({@link Fotos#puedeVer}), para borrarlo y para mandarlo a un chat o publicarlo en Minegram. Lo que
 * cambia es el archivo ({@code <id>.vid}, ver {@link VideoArchivo}) y cómo se baja: entero, leído del disco a trozos
 * ({@link Bajadas#mandarArchivo}), con la clave {@code v:<id>}, al pedir {@code video} (o {@code foto_video} desde
 * Minegram).
 *
 * <p><b>Lo que llega no se guarda tal cual.</b> La cámara lo sube por {@link Subidas} (tipo {@code video}, como mucho
 * {@code movil.videos.max_kb}). Aquí, fuera del hilo del servidor ({@link #fondo}): se comprueba la cabecera y el
 * índice sin descomprimir nada ({@link VideoArchivo#leer}: medidas, duración, fotogramas por segundo, tiempos que
 * avancen, lo que ocupa cada fotograma), cada fotograma se mira por su cabecera antes de descomprimirlo
 * ({@link Imagenes#leerJpeg}), tiene que medir lo que dice el vídeo, y se vuelve a comprimir con lo que le toca del
 * tope. Lo que sale se arma de nuevo, así que solo quedan imágenes y tiempos.
 *
 * <p><b>Topes.</b> Vídeos por jugador ({@code movil.videos.por_jugador}, aparte de las fotos), lo que ocupa cada uno,
 * su duración ({@code movil.videos.max_segundos}) y el tope total de disco de las fotos, en el que cuentan. Como mucho
 * {@link #A_LA_VEZ} se preparan a la vez entre todos, y cada jugador empieza uno cada {@link #MS_ENTRE_VIDEOS} ms.
 */
public final class Videos {

    private Videos() {}

    /** El tipo de subida. */
    public static final String TIPO = "video";
    /** A cuántos fotogramas por segundo graba la cámara, y cuántos se admiten como mucho. */
    public static final int FPS = 10, MAX_FPS = 12;
    /** El lado más largo de un fotograma, lo que puede ocupar cada uno al llegar y lo más que puede durar uno (ms). */
    public static final int MAX_LADO = 480, MAX_FOTOGRAMA = 96 * 1024, MAX_HUECO_MS = 3_000;
    /** Lo menos que puede durar un vídeo (ms). */
    public static final int MIN_DURACION_MS = 300;
    /** Lo que se deja de margen sobre la duración máxima (el último fotograma puede pasarse un poco). */
    public static final int MARGEN_MS = 250;
    /** Calidad con la que el servidor vuelve a comprimir cada fotograma (baja sola si no cabe). */
    public static final float CALIDAD = 0.8F;
    /** Cada cuánto puede empezar a subir un vídeo cada jugador, y cuántos se preparan a la vez entre todos. */
    public static final long MS_ENTRE_VIDEOS = 3_000L;
    public static final int A_LA_VEZ = 2;
    /** La clave de la bajada de un vídeo: {@code v:<id>}. */
    public static final String CLAVE = "v:";

    public static final String POR_JUGADOR = "movil.videos.por_jugador", MAX_KB = "movil.videos.max_kb",
            MAX_SEGUNDOS = "movil.videos.max_segundos";

    /** Donde se valida y se vuelve a comprimir (un hilo: es lo más pesado). Solo se cambia en las pruebas. */
    public static Executor fondo = Hilos.grupo("Nova3-Videos", 1);
    private static int validando;

    static void registrar() {
        Config.SERVIDOR.definirEntero(POR_JUGADOR, 30, 0, 500, "Vídeos: cuántos vídeos puede tener guardados cada jugador (aparte de las fotos). 0 = no se pueden grabar.");
        Config.SERVIDOR.definirEntero(MAX_KB, 4096, 256, 8192, "Vídeos: lo que puede ocupar cada vídeo, en KB. Cuentan en el tope total de las fotos.");
        Config.SERVIDOR.definirEntero(MAX_SEGUNDOS, 15, 3, 30, "Vídeos: lo más que puede durar cada vídeo, en segundos.");

        Subidas.registrar(Fotos.CAMARA.id(), TIPO, Videos::maxBytes, MS_ENTRE_VIDEOS, Videos::recibir);
        for (String app : new String[]{Fotos.APP.id(), Chats.APP.id()})
            MovilRed.alRecibir(app, "video", (j, b) -> pedir(j, b.readUtf(Fotos.LARGO_ID)));
    }

    public static int porJugador() {
        return Config.SERVIDOR.entero(POR_JUGADOR);
    }

    public static int maxBytes() {
        return Config.SERVIDOR.entero(MAX_KB) * 1024;
    }

    public static int maxSegundos() {
        return Config.SERVIDOR.entero(MAX_SEGUNDOS);
    }

    /** Lo que se admite de un vídeo, según la configuración. */
    public static VideoArchivo.Limites limites() {
        return new VideoArchivo.Limites(MAX_LADO, MAX_FOTOGRAMA, maxSegundos() * 1000 + MARGEN_MS, MAX_FPS, MAX_HUECO_MS, MIN_DURACION_MS);
    }

    /** Si cabe un vídeo más de ese jugador, de ese tamaño: null si sí, o el motivo. */
    private static String cabe(DatosFotos d, UUID dueno, long bytes) {
        if (d.videos(dueno) >= porJugador() || d.totalBytes() + bytes > Fotos.maxTotal()) return Fotos.LLENO;
        return null;
    }

    /** Lo que se guarda de un vídeo: el archivo vuelto a armar, su miniatura y lo que se apunta en el índice. */
    record Limpio(byte[] video, byte[] mini, int ancho, int alto, int duracion, int fotogramas) {}

    /**
     * Valida y vuelve a comprimir un vídeo entero (fuera del hilo del servidor).
     *
     * @throws Imagenes.NoVale con el motivo si no vale
     */
    static Limpio limpiar(byte[] datos, int maxBytes, VideoArchivo.Limites l) throws Imagenes.NoVale {
        VideoArchivo.Indice ix = VideoArchivo.leer(datos, l);
        int n = ix.n();
        // lo que le toca a cada fotograma del tope
        int presupuesto = Math.max(2048, (maxBytes - VideoArchivo.cabecera(n)) / n);
        List<byte[]> fuera = new ArrayList<>(n);
        byte[] mini = null;
        long total = VideoArchivo.cabecera(n);
        for (int i = 0; i < n; i++) {
            BufferedImage img = Imagenes.leerJpeg(ix.fotograma(datos, i), l.maxLado());
            if (img.getWidth() != ix.ancho || img.getHeight() != ix.alto) throw new Imagenes.NoVale(VideoArchivo.MEDIDAS);
            byte[] jpeg = Imagenes.jpegQueQuepa(img, CALIDAD, presupuesto);
            if (jpeg == null) throw new Imagenes.NoVale(VideoArchivo.GRANDE);
            if (i == 0) mini = Imagenes.miniatura(img, Fotos.MINI_LADO, Fotos.MINI_BYTES);
            total += jpeg.length;
            fuera.add(jpeg);
        }
        if (total > maxBytes) throw new Imagenes.NoVale(VideoArchivo.GRANDE);
        byte[] video = VideoArchivo.escribir(ix.ancho, ix.alto, ix.duracion, ix.tiempos, fuera);
        return new Limpio(video, mini, ix.ancho, ix.alto, ix.duracion, n);
    }

    /** Ha llegado un vídeo entero de la cámara: se valida, se limpia, se guarda y se apunta. */
    static void recibir(ServerPlayer j, byte[] datos, Consumer<String> fin) {
        MinecraftServer s = j.server;
        UUID dueno = j.getUUID();
        DatosFotos d = DatosFotos.de(s);
        String motivo = cabe(d, dueno, datos.length);
        if (motivo != null) {
            fin.accept(motivo);
            return;
        }
        if (validando >= A_LA_VEZ) {
            fin.accept(Fotos.OCUPADO);
            return;
        }
        validando++;
        String id = Fotos.nuevoId(s, d);
        int max = maxBytes();
        VideoArchivo.Limites l = limites();
        String nombre = j.getGameProfile().getName();
        fondo.execute(() -> {
            Limpio limpio = null;
            String porQue = null;
            long t0 = System.nanoTime();
            try {
                limpio = limpiar(datos, max, l);
            } catch (Imagenes.NoVale e) {
                porQue = e.getMessage();
            } catch (Throwable e) {
                Nova3.LOG.error("[Vídeos] No se ha podido preparar un vídeo de {}", nombre, e);
                porQue = Subidas.NO_VALE;
            }
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            Limpio v = limpio;
            String noVale = porQue;
            if (v == null) {
                Fotos.alHilo(s, () -> {
                    validando--;
                    Nova3.LOG.info("[Vídeos] Rechazado un vídeo de {}: {}", nombre, noVale);
                    fin.accept(noVale);
                });
                return;
            }
            Fotos.disco.execute(() -> {
                boolean escrito;
                try {
                    Files.createDirectories(DatosFotos.carpeta(s));
                    Fotos.escribir(Fotos.archivo(s, id, true), v.mini());
                    Fotos.escribir(Fotos.archivoVideo(s, id), v.video());
                    escrito = true;
                } catch (Throwable e) {
                    Nova3.LOG.error("[Vídeos] No se ha podido guardar un vídeo de {}", nombre, e);
                    escrito = false;
                }
                boolean bien = escrito;
                Fotos.alHilo(s, () -> {
                    validando--;
                    DatosFotos d2 = DatosFotos.de(s);
                    // mientras se preparaba ha podido entrar otro: los topes se miran otra vez
                    String falla = !bien ? Fotos.DISCO : cabe(d2, dueno, v.video().length);
                    if (falla != null) {
                        Fotos.borrarArchivos(s, id);
                        fin.accept(falla);
                        return;
                    }
                    DatosFotos.Foto f = d2.nueva(id, dueno, Fotos.ahora.getAsLong(), v.video().length, v.ancho(), v.alto(), v.duracion());
                    Fotos.recordarMini(id, v.mini());
                    Nova3.LOG.info("[Vídeos] {} ha guardado el vídeo {} ({}x{}, {} fotogramas, {} ms, {} KB; preparado en {} ms)", nombre, id,
                            v.ancho(), v.alto(), v.fotogramas(), v.duracion(), v.video().length / 1024, ms);
                    fin.accept(null);
                    if (!j.hasDisconnected()) {
                        MovilRed.enviar(j, Fotos.APP.id(), "nueva", f.info()::escribir);
                        Fotos.enviarEstado(j, Fotos.APP.id());
                        Fotos.enviarEstado(j, Fotos.CAMARA.id());
                    }
                });
            });
        });
    }

    /**
     * Guarda un vídeo ya, en este hilo y sin mirar topes (para preparar datos: pruebas, herramientas). Lo que llega de
     * un cliente pasa por {@link #recibir}, nunca por aquí. También se valida y se vuelve a comprimir.
     */
    public static DatosFotos.Foto guardarYa(MinecraftServer s, UUID dueno, byte[] video) throws Imagenes.NoVale, IOException {
        Limpio v = limpiar(video, maxBytes(), limites());
        DatosFotos d = DatosFotos.de(s);
        String id = Fotos.nuevoId(s, d);
        Files.createDirectories(DatosFotos.carpeta(s));
        Fotos.escribir(Fotos.archivo(s, id, true), v.mini());
        Fotos.escribir(Fotos.archivoVideo(s, id), v.video());
        Fotos.recordarMini(id, v.mini());
        return d.nueva(id, dueno, Fotos.ahora.getAsLong(), v.video().length, v.ancho(), v.alto(), v.duracion());
    }

    /**
     * Ese jugador pide un vídeo entero. Si puede verlo, sale leído del disco a trozos; si no (o no existe),
     * {@code no_hay}, como con las fotos. Lo que ya está en camino no se pide dos veces.
     */
    public static void pedir(ServerPlayer j, String id) {
        DatosFotos.Foto f = Fotos.idValido(id) ? DatosFotos.de(j.server).foto(id) : null;
        if (f == null || !Fotos.puedeVer(j, id)) {
            Fotos.noHay(j, id);
            return;
        }
        if (!f.video()) return;
        String clave = CLAVE + id;
        if (Bajadas.pendiente(j.getUUID(), Fotos.APP.id(), clave)) return;
        Bajadas.mandarArchivo(j, Fotos.APP.id(), clave, Fotos.archivoVideo(j.server, id), f.bytes);
    }

    /** Pone a cero lo que se está preparando (para las pruebas y al parar). */
    static void reiniciar() {
        validando = 0;
    }
}
