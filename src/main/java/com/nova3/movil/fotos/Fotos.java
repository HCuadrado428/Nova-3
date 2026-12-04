package com.nova3.movil.fotos;

import com.nova3.Nova3;
import com.nova3.config.Config;
import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Chat;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.chats.DatosChats;
import com.nova3.movil.chats.Mensaje;
import com.nova3.movil.datos.ArchivoSeguro;
import com.nova3.movil.red.Bajadas;
import com.nova3.movil.red.MovilRed;
import com.nova3.movil.red.Subidas;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/**
 * La cámara y la galería del móvil, en el servidor: guarda las fotos que llegan, las reparte a quien puede verlas,
 * las borra y las manda a los chats.
 *
 * <p><b>Dos apps.</b> {@code camara} (hace fotos y las sube por {@link Subidas}, tipo {@code foto}) y {@code fotos} (la
 * galería: {@code pagina}, {@code mini}, {@code ver}, {@code borrar} y {@code mandar}). {@code mini} y {@code ver} se
 * pueden pedir también desde la app {@code chats}, para ver las fotos de un chat con la galería apagada. Las respuestas
 * van siempre como app {@code fotos}: {@code estado} (cuántas, el tope y lo que puede ocupar cada una; también como
 * {@code camara}), {@code pagina}, {@code nueva}, {@code borrada}, {@code mandada}, {@code no_hay} y la foto en sí por
 * {@link Bajadas} (clave {@code m:<id>} la miniatura, {@code f:<id>} la entera).
 *
 * <p><b>Dónde.</b> Cada foto es un archivo aparte: {@code <mundo>/nova3/fotos/<id>.jpg}, y su miniatura
 * {@code <id>.min.jpg}, que hace el servidor al guardarla. El {@code id} lo pone el servidor (16 cifras hexadecimales
 * al azar): no se puede adivinar. El índice está en {@link DatosFotos}. Validar, hacer la miniatura y leer o escribir
 * archivos se hace fuera del hilo del servidor ({@link #fondo}); lo demás, en él.
 *
 * <p><b>Quién ve qué.</b> {@link #puedeVer}: su dueño y la gente que está AHORA en algún chat donde se mandó (y lo que
 * añada {@link #verTambien}). A quien no puede se le contesta lo mismo que si la foto no existiera.
 */
public final class Fotos {

    private Fotos() {}

    public static final AppMovil CAMARA = Apps.registrar(new AppMovil("camara", 6));
    public static final AppMovil APP = Apps.registrar(new AppMovil("fotos", 7));

    /** Lo que mide el id de una foto (cifras hexadecimales). */
    public static final int LARGO_ID = 16;
    /** El lado más largo de una foto, como mucho. */
    public static final int MAX_LADO = 1280;
    /** La miniatura cabe en un cuadro de este lado, y ocupa como mucho esto (va en un solo trozo). */
    public static final int MINI_LADO = 320, MINI_BYTES = 28 * 1024;
    /** Cuántas fotos van en cada página de la galería. */
    public static final int POR_PAGINA = 24;
    /** El tipo de adjunto de un mensaje con foto. */
    public static final String TIPO = "foto";
    /** Motivos de rechazo propios (además de los de {@link Subidas}). */
    public static final String LLENO = "lleno", DISCO = "disco";

    // las opciones de la configuración
    public static final String POR_JUGADOR = "movil.fotos.por_jugador", MAX_KB = "movil.fotos.max_kb";

    /** Dónde se hace el trabajo pesado (validar, miniaturas, disco). Solo se cambia en las pruebas. */
    public static Executor fondo = Util.backgroundExecutor();

    /**
     * Quién más puede ver una foto aparte de su dueño y los de sus chats. Por defecto, nadie. Es la puerta para el
     * panel de admins (moderación): quien la cambie debe encadenar con la que hubiera,
     * {@code Fotos.verTambien = Fotos.verTambien.or(...)}.
     */
    public static BiPredicate<ServerPlayer, DatosFotos.Foto> verTambien = (j, f) -> false;

    private static final SecureRandom AZAR = new SecureRandom();
    /** Cuántas fotos se están leyendo del disco para cada jugador, y cuántas puede tener a la vez. */
    private static final java.util.Map<UUID, Integer> LEYENDO = new java.util.HashMap<>();
    private static final int LECTURAS_A_LA_VEZ = 4;

    public static void registrar() {
        Config.SERVIDOR.definirEntero(POR_JUGADOR, 200, 1, 2000, "Fotos: cuántas fotos puede tener guardadas cada jugador. Al llegar, tiene que borrar alguna para hacer más.");
        Config.SERVIDOR.definirEntero(MAX_KB, 600, 100, 1500, "Fotos: lo que puede ocupar cada foto, en KB.");

        Subidas.registrar(CAMARA.id(), TIPO, Fotos::maxBytes, Fotos::recibir);
        Movil.alEntrar(CAMARA.id(), j -> enviarEstado(j, CAMARA.id()));
        Movil.alEntrar(APP.id(), j -> enviarEstado(j, APP.id()));
        MovilRed.alRecibir(APP.id(), "pagina", (j, b) -> enviarPagina(j, b.readLong()));
        for (String app : new String[]{APP.id(), Chats.APP.id()}) {
            MovilRed.alRecibir(app, "mini", (j, b) -> pedir(j, b.readUtf(LARGO_ID), false));
            MovilRed.alRecibir(app, "ver", (j, b) -> pedir(j, b.readUtf(LARGO_ID), true));
        }
        MovilRed.alRecibir(APP.id(), "borrar", (j, b) -> borrar(j, b.readUtf(LARGO_ID)));
        MovilRed.alRecibir(APP.id(), "mandar", (j, b) -> mandar(j, b.readUtf(LARGO_ID), b.readVarInt()));

        ServerLifecycleEvents.SERVER_STARTED.register(DatosFotos::de);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            DatosFotos.cerrar();
            LEYENDO.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(DatosFotos::volcar);
    }

    public static int porJugador() {
        return Config.SERVIDOR.entero(POR_JUGADOR);
    }

    public static int maxBytes() {
        return Config.SERVIDOR.entero(MAX_KB) * 1024;
    }

    /** Si eso tiene forma de id de foto. */
    public static boolean idValido(String id) {
        return id != null && id.length() == LARGO_ID && id.chars().allMatch(c -> (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'));
    }

    private static Path archivo(MinecraftServer s, String id, boolean mini) {
        return DatosFotos.carpeta(s).resolve(id + (mini ? ".min.jpg" : ".jpg"));
    }

    private static void alHilo(MinecraftServer s, Runnable r) {
        if (s.isSameThread()) r.run();
        else s.execute(r);
    }

    // ------------------------------------------------------------------ permisos

    /**
     * Si ese jugador puede ver (bajar) esa foto: es suya, está ahora en algún chat al que se mandó, o lo permite
     * {@link #verTambien}. Si la foto no existe, no.
     */
    public static boolean puedeVer(ServerPlayer j, String id) {
        DatosFotos.Foto f = DatosFotos.de(j.server).foto(id);
        if (f == null) return false;
        if (f.dueno.equals(j.getUUID())) return true;
        DatosChats dc = DatosChats.de(j.server);
        for (int chat : f.chats) {
            Chat c = dc.chat(chat);
            if (c != null && c.es(j.getUUID())) return true;
        }
        return verTambien.test(j, f);
    }

    // ------------------------------------------------------------------ guardar

    private static String nuevoId(MinecraftServer s, DatosFotos d) {
        while (true) {
            byte[] b = new byte[LARGO_ID / 2];
            AZAR.nextBytes(b);
            String id = HexFormat.of().formatHex(b);
            if (d.foto(id) == null && !Files.exists(archivo(s, id, false))) return id;
        }
    }

    private static void escribir(Path destino, byte[] datos) throws IOException {
        Path temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
        Files.write(temporal, datos);
        ArchivoSeguro.mover(temporal, destino);
    }

    /** Ha llegado una foto entera de la cámara: se valida, se guarda en su archivo y se apunta en el índice. */
    static void recibir(ServerPlayer j, byte[] datos, Consumer<String> fin) {
        MinecraftServer s = j.server;
        UUID dueno = j.getUUID();
        DatosFotos d = DatosFotos.de(s);
        if (d.cuantas(dueno) >= porJugador()) {
            fin.accept(LLENO);
            return;
        }
        String id = nuevoId(s, d);
        fondo.execute(() -> {
            String motivo = null;
            int ancho = 0, alto = 0;
            try {
                BufferedImage img = Imagenes.leerJpeg(datos, MAX_LADO);
                ancho = img.getWidth();
                alto = img.getHeight();
                byte[] mini = Imagenes.miniatura(img, MINI_LADO, MINI_BYTES);
                Files.createDirectories(DatosFotos.carpeta(s));
                escribir(archivo(s, id, true), mini);
                escribir(archivo(s, id, false), datos);
            } catch (Imagenes.NoVale e) {
                motivo = e.getMessage();
            } catch (Throwable e) {
                Nova3.LOG.error("[Fotos] No se ha podido guardar una foto de {}", j.getGameProfile().getName(), e);
                motivo = DISCO;
            }
            String porQue = motivo;
            int w = ancho, h = alto;
            alHilo(s, () -> {
                if (porQue != null) {
                    if (porQue.equals(DISCO)) borrarArchivos(s, id);
                    fin.accept(porQue);
                    return;
                }
                DatosFotos d2 = DatosFotos.de(s);
                // mientras se validaba ha podido entrar otra: el tope se mira otra vez
                if (d2.cuantas(dueno) >= porJugador()) {
                    borrarArchivos(s, id);
                    fin.accept(LLENO);
                    return;
                }
                DatosFotos.Foto f = d2.nueva(id, dueno, System.currentTimeMillis(), datos.length, w, h);
                DatosFotos.volcar(s);
                Nova3.LOG.info("[Fotos] {} ha guardado la foto {} ({}x{}, {} KB)", j.getGameProfile().getName(), id, w, h, datos.length / 1024);
                fin.accept(null);
                if (!j.hasDisconnected()) {
                    MovilRed.enviar(j, APP.id(), "nueva", f.info()::escribir);
                    enviarEstado(j, APP.id());
                    enviarEstado(j, CAMARA.id());
                }
            });
        });
    }

    /**
     * Guarda una foto ya, en este hilo y sin mirar el tope (para preparar datos: pruebas, herramientas de admins). Lo
     * que llega de un cliente pasa por {@link #recibir}, nunca por aquí.
     *
     * @throws Imagenes.NoVale si no es un JPEG que se pueda guardar
     */
    public static DatosFotos.Foto guardarYa(MinecraftServer s, UUID dueno, byte[] jpeg) throws Imagenes.NoVale, IOException {
        BufferedImage img = Imagenes.leerJpeg(jpeg, MAX_LADO);
        DatosFotos d = DatosFotos.de(s);
        String id = nuevoId(s, d);
        Files.createDirectories(DatosFotos.carpeta(s));
        escribir(archivo(s, id, true), Imagenes.miniatura(img, MINI_LADO, MINI_BYTES));
        escribir(archivo(s, id, false), jpeg);
        DatosFotos.Foto f = d.nueva(id, dueno, System.currentTimeMillis(), jpeg.length, img.getWidth(), img.getHeight());
        DatosFotos.volcar(s);
        return f;
    }

    private static void borrarArchivos(MinecraftServer s, String id) {
        fondo.execute(() -> {
            try {
                Files.deleteIfExists(archivo(s, id, false));
                Files.deleteIfExists(archivo(s, id, true));
            } catch (IOException e) {
                Nova3.LOG.warn("[Fotos] No se ha podido borrar el archivo de la foto {}", id, e);
            }
        });
    }

    // ------------------------------------------------------------------ lo que se puede pedir

    public static void enviarEstado(ServerPlayer j, String app) {
        int cuantas = DatosFotos.de(j.server).cuantas(j.getUUID()), tope = porJugador(), max = maxBytes();
        MovilRed.enviar(j, app, "estado", b -> {
            b.writeVarInt(cuantas);
            b.writeVarInt(tope);
            b.writeVarInt(max);
        });
    }

    /** Una página de mis fotos: las {@link #POR_PAGINA} anteriores al número {@code antesDe}, de la más nueva a la más vieja. */
    public static void enviarPagina(ServerPlayer j, long antesDe) {
        DatosFotos d = DatosFotos.de(j.server);
        List<DatosFotos.Foto> pagina = d.pagina(j.getUUID(), antesDe, POR_PAGINA);
        boolean hayMas = !pagina.isEmpty() && d.hayAntes(j.getUUID(), pagina.get(pagina.size() - 1).n);
        boolean primera = antesDe == Long.MAX_VALUE;
        MovilRed.enviar(j, APP.id(), "pagina", b -> {
            b.writeBoolean(primera);
            b.writeBoolean(hayMas);
            b.writeCollection(pagina, (x, f) -> f.info().escribir(x));
        });
    }

    private static void noHay(ServerPlayer j, String id) {
        MovilRed.enviar(j, APP.id(), "no_hay", b -> b.writeUtf(id, LARGO_ID));
    }

    /**
     * Ese jugador pide una foto (la miniatura o la entera). Si puede verla se le manda por trozos; si no (o si no
     * existe), {@code no_hay}: desde fuera no se distingue una cosa de la otra.
     */
    public static void pedir(ServerPlayer j, String id, boolean entera) {
        if (!puedeVer(j, id)) {
            noHay(j, id);
            return;
        }
        String clave = (entera ? "f:" : "m:") + id;
        UUID quien = j.getUUID();
        if (Bajadas.pendiente(quien, APP.id(), clave)) return;
        // ni se lee del disco lo que no va a caber en su cola, ni más de unas pocas lecturas a la vez por jugador
        int tamano = entera ? DatosFotos.de(j.server).foto(id).bytes : MINI_BYTES;
        if (Bajadas.enCola(quien) + tamano > Bajadas.MAX_EN_COLA || LEYENDO.getOrDefault(quien, 0) >= LECTURAS_A_LA_VEZ) return;
        LEYENDO.merge(quien, 1, Integer::sum);
        MinecraftServer s = j.server;
        Path ruta = archivo(s, id, !entera);
        fondo.execute(() -> {
            byte[] datos;
            try {
                datos = Files.readAllBytes(ruta);
            } catch (IOException e) {
                datos = null;
            }
            byte[] leidos = datos;
            alHilo(s, () -> {
                LEYENDO.computeIfPresent(quien, (u, n) -> n <= 1 ? null : n - 1);
                if (leidos == null || leidos.length == 0) noHay(j, id);
                else Bajadas.mandar(j, APP.id(), clave, leidos);
            });
        });
    }

    /** El dueño borra una foto suya: sale del índice y se borran sus archivos. @return si se ha borrado */
    public static boolean borrar(ServerPlayer j, String id) {
        DatosFotos d = DatosFotos.de(j.server);
        DatosFotos.Foto f = d.foto(id);
        if (f == null || !f.dueno.equals(j.getUUID())) {
            noHay(j, id);
            return false;
        }
        d.quitar(f);
        DatosFotos.volcar(j.server);
        borrarArchivos(j.server, f.id);
        MovilRed.enviar(j, APP.id(), "borrada", b -> b.writeUtf(f.id, LARGO_ID));
        enviarEstado(j, APP.id());
        enviarEstado(j, CAMARA.id());
        return true;
    }

    /**
     * El dueño manda una foto suya a un chat, con las mismas reglas que un mensaje de texto ({@link Chats#enviarCon}).
     * Desde ese momento la gente de ese chat puede verla.
     *
     * @return si se ha mandado
     */
    public static boolean mandar(ServerPlayer j, String id, int chat) {
        DatosFotos d = DatosFotos.de(j.server);
        DatosFotos.Foto f = d.foto(id);
        Mensaje m = null;
        if (f != null && f.dueno.equals(j.getUUID())) {
            CompoundTag adjunto = new CompoundTag();
            adjunto.putString("tipo", TIPO);
            adjunto.putString("id", f.id);
            adjunto.putInt("ancho", f.ancho);
            adjunto.putInt("alto", f.alto);
            m = Chats.enviarCon(j, chat, "", adjunto);
            if (m != null && f.chats.add(chat)) {
                d.cambiado();
                DatosFotos.volcar(j.server);
            }
        }
        boolean bien = m != null;
        MovilRed.enviar(j, APP.id(), "mandada", b -> {
            b.writeUtf(id, LARGO_ID);
            b.writeVarInt(chat);
            b.writeBoolean(bien);
        });
        return bien;
    }
}
