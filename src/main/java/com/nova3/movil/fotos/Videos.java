package com.nova3.movil.fotos;

import com.nova3.Nova3;
import com.nova3.config.Config;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.red.Bajadas;
import com.nova3.movil.red.MovilRed;
import com.nova3.movil.red.Subidas;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Los vídeos cortos de la cámara, en el servidor. Un vídeo es un elemento más de la galería ({@link DatosFotos}, con su
 * duración): el mismo id, el mismo índice, la misma miniatura ({@code <id>.min.jpg}, su primer fotograma), las mismas
 * reglas para verlo ({@link Fotos#puedeVerSinAdmin}: el de otro, un admin solo lo ve desde el panel), para borrarlo y para mandarlo a un chat o publicarlo en Minegram. Lo que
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
 * su duración ({@code movil.videos.max_segundos}) y el tope total de disco de las fotos, en el que cuentan. Todo eso se
 * mira <b>al empezar</b> la subida ({@link #admite}), antes de recibir nada, y otra vez al guardar. Cada jugador empieza
 * uno cada {@link #MS_ENTRE_VIDEOS} ms y tiene como mucho uno subiéndose o validándose; entre todos, como mucho
 * {@link #A_LA_VEZ} se validan a la vez y {@link #EN_COLA} esperan su turno (una subida que no cabría se rechaza al
 * empezar con {@code ocupado}). Cada vídeo tiene un presupuesto de compresiones ({@link #codificacionesPorFotograma}) y
 * de tiempo ({@link #plazoMs}): si se pasa, se rechaza con {@link #LENTO}.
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
    public static final int A_LA_VEZ = 1, EN_COLA = 5;
    /** El motivo de un vídeo que cuesta demasiado preparar. */
    public static final String LENTO = "lento";
    /**
     * El presupuesto de cada vídeo: compresiones por fotograma (más unas pocas de sobra) y tiempo. Solo se cambian en
     * las pruebas.
     */
    public static int codificacionesPorFotograma = 3, codificacionesExtra = 8;
    public static long plazoMs = 20_000L;
    /** La clave de la bajada de un vídeo: {@code v:<id>}. */
    public static final String CLAVE = "v:";

    public static final String POR_JUGADOR = "movil.videos.por_jugador", MAX_KB = "movil.videos.max_kb",
            MAX_SEGUNDOS = "movil.videos.max_segundos";

    /** Donde se valida y se vuelve a comprimir (un hilo: es lo más pesado). Solo se cambia en las pruebas. */
    public static Executor fondo = Hilos.grupo("Nova3-Videos", 1);
    /** Cuántos se están validando, los que esperan turno y quién tiene uno validándose o esperando. */
    private static int validando;
    private record Tarea(UUID quien, Consumer<String> fin, Runnable trabajo) {}
    private static final ArrayDeque<Tarea> COLA = new ArrayDeque<>();
    private static final Set<UUID> EN_MARCHA = new HashSet<>();
    /**
     * De quién se estaba validando un vídeo cuando le quitaron el móvil: ese vídeo ya no se guarda, aunque al acabar se
     * lo hayan devuelto (un castigo corto). Se olvida al acabar la validación.
     */
    private static final Set<UUID> CORTADOS = new HashSet<>();

    static void registrar() {
        Config.SERVIDOR.definirEntero(POR_JUGADOR, 30, 0, 500, "Vídeos: cuántos vídeos puede tener guardados cada jugador (aparte de las fotos). 0 = no se pueden grabar.");
        Config.SERVIDOR.definirEntero(MAX_KB, 4096, 256, 8192, "Vídeos: lo que puede ocupar cada vídeo, en KB. Cuentan en el tope total de las fotos.");
        Config.SERVIDOR.definirEntero(MAX_SEGUNDOS, 15, 3, 30, "Vídeos: lo más que puede durar cada vídeo, en segundos.");

        Subidas.registrar(Fotos.CAMARA.id(), TIPO, Videos::maxBytes, MS_ENTRE_VIDEOS, Videos::admite, Videos::recibir);
        for (String app : new String[]{Fotos.APP.id(), Chats.APP.id()})
            MovilRed.alRecibir(app, "video", (j, b) -> pedir(j, b.readUtf(Fotos.LARGO_ID)));
        // quien se va no deja su vídeo esperando turno (ni en memoria)
        ServerPlayConnectionEvents.DISCONNECT.register((conexion, s) -> {
            UUID quien = conexion.player.getUUID();
            Fotos.alHilo(s, () -> olvidar(quien));
        });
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
        return limites(maxSegundos());
    }

    /** Lo que se admite de un vídeo que puede durar esos segundos (el cliente lo usa con lo que le ha dicho el servidor). */
    public static VideoArchivo.Limites limites(int maxSegundos) {
        return new VideoArchivo.Limites(MAX_LADO, MAX_FOTOGRAMA, maxSegundos * 1000 + MARGEN_MS, MAX_FPS, MAX_HUECO_MS, MIN_DURACION_MS);
    }

    /**
     * Al empezar una subida de vídeo, antes de recibir nada: si cabe (sus topes y el disco), si no tiene ya otro
     * subiéndose o validándose, y si entre todos queda sitio en la cola de validar.
     */
    static String admite(ServerPlayer j, int total) {
        UUID quien = j.getUUID();
        String motivo = cabe(DatosFotos.de(j.server), quien, total);
        if (motivo != null) return motivo;
        String app = Fotos.CAMARA.id();
        // las subidas de vídeo que hay (subiéndose, esperando o validándose) siguen ahí hasta que acaban
        if (EN_MARCHA.contains(quien) || Subidas.aMedias(quien, app, TIPO) > 0) return Fotos.OCUPADO;
        if (Subidas.aMediasTotal(app, TIPO) >= A_LA_VEZ + EN_COLA) return Fotos.OCUPADO;
        return null;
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
        long t0 = System.nanoTime(), plazo = plazoMs * 1_000_000L;
        int quedan = n * codificacionesPorFotograma + codificacionesExtra;
        float q = CALIDAD;
        for (int i = 0; i < n; i++) {
            BufferedImage img = Imagenes.leerJpeg(ix.fotograma(datos, i), l.maxLado());
            if (img.getWidth() != ix.ancho || img.getHeight() != ix.alto) throw new Imagenes.NoVale(VideoArchivo.MEDIDAS);
            // se empieza por la calidad que le valió al anterior (un poco más, por si este es más sencillo)
            byte[] jpeg = null;
            for (float c = Math.min(CALIDAD, q + 0.07F); c >= 0.3F && jpeg == null; c -= 0.07F) {
                if (--quedan < 0) throw new Imagenes.NoVale(LENTO);
                byte[] b = Imagenes.jpeg(img, c);
                if (b.length <= presupuesto) {
                    jpeg = b;
                    q = c;
                }
            }
            if (jpeg == null) throw new Imagenes.NoVale(VideoArchivo.GRANDE);
            if (i == 0) mini = Imagenes.miniatura(img, Fotos.MINI_LADO, Fotos.MINI_BYTES);
            total += jpeg.length;
            fuera.add(jpeg);
            if (System.nanoTime() - t0 > plazo) throw new Imagenes.NoVale(LENTO);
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
        // sin móvil por castigo no se guarda nada (lo que llegó entero justo antes de quitárselo, tampoco)
        String motivo = MovilRed.retenido.test(j) ? Subidas.CADUCADA : cabe(d, dueno, datos.length);
        if (motivo != null) {
            fin.accept(motivo);
            return;
        }
        // uno por jugador a la vez; entre todos, unos pocos esperan turno (admite ya lo ha mirado al empezar)
        if (EN_MARCHA.contains(dueno) || (validando >= A_LA_VEZ && COLA.size() >= EN_COLA)) {
            fin.accept(Fotos.OCUPADO);
            return;
        }
        EN_MARCHA.add(dueno);
        Tarea t = new Tarea(dueno, fin, () -> validar(j, datos, fin));
        if (validando < A_LA_VEZ) arrancar(t);
        else COLA.add(t);
    }

    private static void arrancar(Tarea t) {
        validando++;
        t.trabajo().run();
    }

    /** Ha acabado (bien o mal) la validación de ese jugador: le toca al siguiente de la cola. En el hilo del servidor. */
    private static void acabada(UUID quien) {
        validando = Math.max(0, validando - 1);
        EN_MARCHA.remove(quien);
        CORTADOS.remove(quien);
        Tarea sig = COLA.poll();
        if (sig != null) arrancar(sig);
    }

    /** Un jugador se ha ido: lo que tenía esperando turno se tira. El que ya se está validando acaba y se guarda. */
    public static void olvidar(UUID quien) {
        List<Tarea> fuera = new ArrayList<>();
        COLA.removeIf(t -> t.quien().equals(quien) && fuera.add(t));
        for (Tarea t : fuera) {
            EN_MARCHA.remove(quien);
            t.fin().accept(Subidas.CADUCADA);
        }
    }

    /**
     * Un admin le ha quitado el móvil: lo que tenía esperando turno se tira ({@link #olvidar}) y el que se está
     * validando acaba, pero queda marcado y no se guarda ({@link #guardado}), aunque se lo devuelvan antes de acabar.
     */
    public static void cortar(UUID quien) {
        olvidar(quien);
        // lo que queda en marcha después de olvidar es el que se está validando
        if (EN_MARCHA.contains(quien)) CORTADOS.add(quien);
    }

    /** Cuántos vídeos esperan turno para validarse y cuántos se están validando (para las pruebas). */
    public static int enCola() {
        return COLA.size();
    }

    public static int validando() {
        return validando;
    }

    private static void validar(ServerPlayer j, byte[] datos, Consumer<String> fin) {
        MinecraftServer s = j.server;
        UUID dueno = j.getUUID();
        DatosFotos d = DatosFotos.de(s);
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
                    Nova3.LOG.info("[Vídeos] Rechazado un vídeo de {}: {}", nombre, noVale);
                    try {
                        fin.accept(noVale);
                    } finally {
                        acabada(dueno);
                    }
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
                    try {
                        guardado(j, s, id, dueno, nombre, v, ms, bien, fin);
                    } finally {
                        // le toca al siguiente de la cola
                        acabada(dueno);
                    }
                });
            });
        });
    }

    /** Ya está escrito (o no se ha podido): se apunta en el índice si aún cabe. En el hilo del servidor. */
    private static void guardado(ServerPlayer j, MinecraftServer s, String id, UUID dueno, String nombre, Limpio v, long ms,
                                 boolean bien, Consumer<String> fin) {
        DatosFotos d2 = DatosFotos.de(s);
        // mientras se preparaba ha podido entrar otro: los topes se miran otra vez
        // y si mientras tanto le han quitado el móvil (aunque ya se lo hayan devuelto), tampoco se guarda
        boolean cortado = CORTADOS.contains(dueno) || MovilRed.retenido.test(j);
        String falla = !bien ? Fotos.DISCO : cortado ? Subidas.CADUCADA : cabe(d2, dueno, v.video().length);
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
     * Ese jugador pide un vídeo entero por el móvil. Si lo ve sin ser admin ({@link Fotos#puedeVerSinAdmin}), sale
     * leído del disco a trozos; si no (o no existe), {@code no_hay}, como con las fotos. Un admin ve los vídeos de
     * otros solo desde el panel ({@code ver_video}, que lo apunta como tal), nunca por aquí. Lo que ya está en camino no
     * se pide dos veces.
     */
    public static void pedir(ServerPlayer j, String id) {
        DatosFotos.Foto f = Fotos.idValido(id) ? DatosFotos.de(j.server).foto(id) : null;
        if (f == null || !Fotos.puedeVerSinAdmin(j, f)) {
            Fotos.noHay(j, id);
            return;
        }
        if (!f.video()) return;
        // mientras sale se vuelve a mirar si lo puede ver (se ha salido del chat, se ha borrado...): si no, se corta
        mandar(j, f, () -> DatosFotos.de(j.server).foto(id) == f && Fotos.puedeVerSinAdmin(j, f));
    }

    /**
     * Pone en cola ese vídeo para ese jugador, leído del disco a trozos (clave {@code v:<id>}, app fotos), sin mirar si
     * puede verlo: eso lo mira quien llama, y {@code sigue} cada pocos trozos mientras sale. Si se corta porque ya no
     * puede, {@code no_hay}; si no cabe o no se puede leer, {@code sin_video}. Lo que ya está en camino no se pone dos
     * veces. Lo usan el móvil ({@link #pedir}) y el panel de admins.
     *
     * @return si está en camino
     */
    public static boolean mandar(ServerPlayer j, DatosFotos.Foto f, java.util.function.BooleanSupplier sigue) {
        return mandar(j, f.id, f.bytes, sigue);
    }

    /**
     * Lo mismo con el id y lo que ocupa el archivo, esté o no en el índice (un vídeo adjunto a un reporte que su autor
     * borró de la galería, y que se conserva). Si el archivo no mide eso, no sale ({@code sin_video}).
     */
    public static boolean mandar(ServerPlayer j, String id, int bytes, java.util.function.BooleanSupplier sigue) {
        String clave = CLAVE + id;
        if (Bajadas.pendiente(j.getUUID(), Fotos.APP.id(), clave)) return true;
        boolean puesto = Bajadas.mandarArchivo(j, Fotos.APP.id(), clave, Fotos.archivoVideo(j.server, id), bytes,

                sigue, motivo -> {
                    if (motivo.equals(Bajadas.SIN_PERMISO)) Fotos.noHay(j, id);
                    else sinVideo(j, id);
                });
        if (!puesto) sinVideo(j, id);
        return puesto;
    }

    /** Ahora no se le puede mandar ese vídeo (demasiados en camino, o el archivo no se puede leer): que no lo espere. */
    public static void sinVideo(ServerPlayer j, String id) {
        if (!j.hasDisconnected()) MovilRed.enviar(j, Fotos.APP.id(), "sin_video", b -> b.writeUtf(id, Fotos.LARGO_ID));
    }

    /** Pone a cero lo que se está preparando (para las pruebas y al parar). */
    static void reiniciar() {
        validando = 0;
        COLA.clear();
        EN_MARCHA.clear();
        CORTADOS.clear();
    }
}
