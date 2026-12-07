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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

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
 * al azar): no se puede adivinar. Lo que llega del cliente no se guarda tal cual: se descomprime (eso ya lo valida) y
 * se vuelve a comprimir, así que solo queda la imagen (nada de comentarios ni datos pegados). El índice está en
 * {@link DatosFotos}. Validar y comprimir se hace en {@link #fondo}; leer y escribir archivos, en {@link #disco}: hilos
 * propios, nunca el del servidor ni el que genera los chunks.
 *
 * <p><b>El disco no se llena.</b> Hay tope de fotos por jugador, de lo que ocupa cada una y de lo que ocupan entre
 * todas ({@code movil.fotos.max_total_mb}); al arrancar se borran los archivos que no están en el índice (solo si el
 * índice se ha leído bien) y, si se configura, las fotos de quien lleva muchos días sin entrar.
 *
 * <p><b>Vídeos.</b> Un vídeo corto es un elemento más de la galería, con su duración: ver {@link Videos}.
 *
 * <p><b>Quién ve qué.</b> {@link #puedeVerSinAdmin}: su dueño y la gente que está AHORA en algún chat donde se mandó (y
 * lo que añada {@link #verTambien}: Minegram deja ver a cualquiera con móvil las fotos publicadas, mientras lo estén).
 * {@link #puedeVer} añade los admins ({@link #verComoAdmin}, que lo apunta). A quien no puede se le contesta lo mismo que
 * si la foto no existiera. Los vídeos ajenos solo se ven sin ser admin: un admin los reproduce desde el panel.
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
    /** Calidad con la que el servidor vuelve a comprimir lo que llega. */
    public static final float CALIDAD = 0.9F;
    /** Cuántas fotos van en cada página de la galería. */
    public static final int POR_PAGINA = 24;
    /** Cada cuánto puede empezar a subir una foto cada jugador. */
    public static final long MS_ENTRE_FOTOS = 1_500L;
    /** El tipo de adjunto de un mensaje con foto. */
    public static final String TIPO = "foto";
    /** Motivos de rechazo propios (además de los de {@link Subidas}). */
    public static final String LLENO = "lleno", DISCO = "disco", OCUPADO = "ocupado";

    // las opciones de la configuración
    public static final String POR_JUGADOR = "movil.fotos.por_jugador", MAX_KB = "movil.fotos.max_kb",
            MAX_TOTAL_MB = "movil.fotos.max_total_mb", DIAS_SIN_ENTRAR = "movil.fotos.dias_sin_entrar";

    /** Donde se valida y se comprime (pocos hilos: es trabajo pesado). Solo se cambia en las pruebas. */
    public static Executor fondo = Hilos.grupo("Nova3-Fotos", 2);
    /** Donde se leen y escriben los archivos (uno solo: las escrituras van en orden). Solo se cambia en las pruebas. */
    public static Executor disco = Hilos.grupo("Nova3-Fotos-Disco", 1);
    /** La hora de verdad (ms). Solo se cambia en las pruebas. */
    public static LongSupplier ahora = System::currentTimeMillis;

    /**
     * Quién más puede ver una foto aparte de su dueño y los de sus chats, sin ser admin (Minegram: las publicadas). Por
     * defecto, nadie. Quien la cambie debe encadenar con la que hubiera, {@code Fotos.verTambien = Fotos.verTambien.or(...)}.
     */
    public static BiPredicate<ServerPlayer, DatosFotos.Foto> verTambien = (j, f) -> false;

    /**
     * La puerta de los admins (moderación): si puede ver una foto que no vería de otra manera. Quien la cambie la apunta
     * como lectura y encadena con la que hubiera. Solo la usa {@link #puedeVer} (fotos y miniaturas), nunca los vídeos.
     */
    public static BiPredicate<ServerPlayer, DatosFotos.Foto> verComoAdmin = (j, f) -> false;

    /**
     * Su dueño borra esa foto: si esto dice que sí (un reporte sin cerrar la lleva adjunta), sale de su galería como
     * siempre pero sus archivos se quedan en el disco, y es cosa de quien ha dicho que sí borrarlos con
     * {@link #borrarConservada} cuando ya no hagan falta. Quien la cambie debe encadenar con la que hubiera. Un admin o
     * la limpieza de quien no entra la siguen borrando de verdad.
     */
    public static BiPredicate<MinecraftServer, String> conservarAlBorrar = (s, id) -> false;
    /** Las fotos que ya no están en el índice pero cuyos archivos se conservan: la limpieza de la carpeta no las toca. */
    public static java.util.function.Function<MinecraftServer, java.util.Collection<String>> conservadas = s -> List.of();

    /** Lo que hay que hacer cuando se borra una foto (Minegram quita sus publicaciones): servidor e id de la foto. */
    private static final List<java.util.function.BiConsumer<MinecraftServer, String>> AL_BORRAR = new java.util.ArrayList<>();

    /** Otro sistema quiere enterarse de cada foto que se borra (por su dueño, por un admin o por la limpieza). */
    public static void alBorrar(java.util.function.BiConsumer<MinecraftServer, String> que) {
        AL_BORRAR.add(que);
    }

    private static void avisarBorrada(MinecraftServer s, String id) {
        for (java.util.function.BiConsumer<MinecraftServer, String> que : AL_BORRAR) que.accept(s, id);
    }

    private static final SecureRandom AZAR = new SecureRandom();
    /** Fotos que se están validando ahora entre todos, y cuántas puede haber a la vez. */
    private static int validando;
    public static final int VALIDACIONES_A_LA_VEZ = 6;
    /** Lecturas del disco en marcha: cuántas por jugador, y cuáles (jugador + clave), para no leer dos veces lo mismo. */
    private static final Map<UUID, Integer> LEYENDO = new HashMap<>();
    private static final Set<String> LEYENDO_CLAVES = new HashSet<>();
    private static final int LECTURAS_A_LA_VEZ = 8;
    /** Las últimas miniaturas leídas o hechas (se piden mucho: la galería y los chats). */
    private static final int MINIS_EN_MEMORIA = 256;
    private static final LinkedHashMap<String, byte[]> MINIS = new LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> e) {
            return size() > MINIS_EN_MEMORIA;
        }
    };

    public static void registrar() {
        Config.SERVIDOR.definirEntero(POR_JUGADOR, 200, 1, 2000, "Fotos: cuántas fotos puede tener guardadas cada jugador. Al llegar, tiene que borrar alguna para hacer más.");
        Config.SERVIDOR.definirEntero(MAX_KB, 600, 100, 1500, "Fotos: lo que puede ocupar cada foto, en KB.");
        Config.SERVIDOR.definirEntero(MAX_TOTAL_MB, 2048, 1, 1000000, "Fotos: lo que pueden ocupar entre todas las fotos del servidor, en MB. Al llegar, nadie puede hacer más hasta que se borren.");
        Config.SERVIDOR.definirEntero(DIAS_SIN_ENTRAR, 0, 0, 3650, "Fotos: al arrancar, se borran las fotos de quien lleve más de estos días sin entrar. 0 = nunca.");

        Subidas.registrar(CAMARA.id(), TIPO, Fotos::maxBytes, MS_ENTRE_FOTOS, Fotos::recibir);
        Videos.registrar();
        Selfies.registrar();
        PaloSelfie.registrar();
        Movil.alEntrar(CAMARA.id(), j -> enviarEstado(j, CAMARA.id()));
        Movil.alEntrar(APP.id(), j -> enviarEstado(j, APP.id()));
        MovilRed.alRecibir(APP.id(), "pagina", (j, b) -> enviarPagina(j, b.readLong()));
        for (String app : new String[]{APP.id(), Chats.APP.id()}) {
            MovilRed.alRecibir(app, "mini", (j, b) -> pedir(j, b.readUtf(LARGO_ID), false));
            MovilRed.alRecibir(app, "ver", (j, b) -> pedir(j, b.readUtf(LARGO_ID), true));
        }
        MovilRed.alRecibir(APP.id(), "borrar", (j, b) -> borrar(j, b.readUtf(LARGO_ID)));
        MovilRed.alRecibir(APP.id(), "mandar", (j, b) -> mandar(j, b.readUtf(LARGO_ID), b.readVarInt()));

        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            limpiarCarpeta(s, DatosFotos.leidoBien(s));
            limpiarViejas(s);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(DatosFotos::volcarYa);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            DatosFotos.cerrar();
            reiniciar();
            MINIS.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(s -> DatosFotos.volcarSiToca(s, disco));
    }

    public static int porJugador() {
        return Config.SERVIDOR.entero(POR_JUGADOR);
    }

    public static int maxBytes() {
        return Config.SERVIDOR.entero(MAX_KB) * 1024;
    }

    public static long maxTotal() {
        return Config.SERVIDOR.entero(MAX_TOTAL_MB) * 1024L * 1024L;
    }

    /** Si eso tiene forma de id de foto. */
    public static boolean idValido(String id) {
        return id != null && id.length() == LARGO_ID && id.chars().allMatch(c -> (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'));
    }

    static Path archivo(MinecraftServer s, String id, boolean mini) {
        return DatosFotos.carpeta(s).resolve(id + (mini ? ".min.jpg" : ".jpg"));
    }

    /** El archivo de un vídeo ({@code <id>.vid}; su miniatura es la de siempre). */
    public static Path archivoVideo(MinecraftServer s, String id) {
        return DatosFotos.carpeta(s).resolve(id + ".vid");
    }

    static void alHilo(MinecraftServer s, Runnable r) {
        if (s.isSameThread()) r.run();
        else s.execute(r);
    }

    // ------------------------------------------------------------------ permisos

    /**
     * Si ese jugador puede ver (bajar) esa foto: la ve sin ser admin ({@link #puedeVerSinAdmin}) o lo permite
     * {@link #verComoAdmin} (que lo apunta). Si la foto no existe, no.
     */
    public static boolean puedeVer(ServerPlayer j, String id) {
        DatosFotos.Foto f = DatosFotos.de(j.server).foto(id);
        if (f == null) return false;
        return puedeVerSinAdmin(j, f) || verComoAdmin.test(j, f);
    }

    /**
     * Si ese jugador ve esa foto (o vídeo) sin ser admin: es suya, está ahora en algún chat al que se mandó, o lo permite
     * {@link #verTambien} (publicada en Minegram). No apunta nada.
     */
    public static boolean puedeVerSinAdmin(ServerPlayer j, DatosFotos.Foto f) {
        if (f.dueno.equals(j.getUUID())) return true;
        DatosChats dc = DatosChats.de(j.server);
        for (int chat : f.chats) {
            Chat c = dc.chat(chat);
            if (c != null && c.es(j.getUUID())) return true;
        }
        return verTambien.test(j, f);
    }

    // ------------------------------------------------------------------ guardar

    static String nuevoId(MinecraftServer s, DatosFotos d) {
        while (true) {
            byte[] b = new byte[LARGO_ID / 2];
            AZAR.nextBytes(b);
            String id = HexFormat.of().formatHex(b);
            if (d.foto(id) == null && !Files.exists(archivo(s, id, false)) && !Files.exists(archivoVideo(s, id))) return id;
        }
    }

    static void escribir(Path destino, byte[] datos) throws IOException {
        Path temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
        Files.write(temporal, datos);
        ArchivoSeguro.mover(temporal, destino);
    }

    /** Si cabe una foto más de ese jugador, de ese tamaño: null si sí, o el motivo. */
    private static String cabe(DatosFotos d, UUID dueno, long bytes) {
        if (d.soloFotos(dueno) >= porJugador() || d.totalBytes() + bytes > maxTotal()) return LLENO;
        return null;
    }

    /** Lo que se guarda de una foto: la imagen vuelta a comprimir (sin nada pegado) y su miniatura. */
    private record Limpia(byte[] foto, byte[] mini, int ancho, int alto) {}

    /** Valida y vuelve a comprimir (fuera del hilo del servidor). */
    private static Limpia limpiar(byte[] datos) throws Imagenes.NoVale {
        BufferedImage img = Imagenes.leerJpeg(datos, MAX_LADO);
        byte[] foto = Imagenes.jpegQueQuepa(img, CALIDAD, maxBytes());
        if (foto == null) throw new Imagenes.NoVale(Subidas.GRANDE);
        return new Limpia(foto, Imagenes.miniatura(img, MINI_LADO, MINI_BYTES), img.getWidth(), img.getHeight());
    }

    /** Ha llegado una foto entera de la cámara: se valida, se limpia, se guarda en su archivo y se apunta en el índice. */
    static void recibir(ServerPlayer j, byte[] datos, Consumer<String> fin) {
        MinecraftServer s = j.server;
        UUID dueno = j.getUUID();
        DatosFotos d = DatosFotos.de(s);
        String motivo = cabe(d, dueno, datos.length);
        if (motivo != null) {
            fin.accept(motivo);
            return;
        }
        if (validando >= VALIDACIONES_A_LA_VEZ) {
            fin.accept(OCUPADO);
            return;
        }
        validando++;
        String id = nuevoId(s, d);
        fondo.execute(() -> {
            Limpia limpia = null;
            String porQue = null;
            try {
                limpia = limpiar(datos);
            } catch (Imagenes.NoVale e) {
                porQue = e.getMessage();
            } catch (Throwable e) {
                Nova3.LOG.error("[Fotos] No se ha podido preparar una foto de {}", j.getGameProfile().getName(), e);
                porQue = Subidas.NO_VALE;
            }
            Limpia l = limpia;
            String noVale = porQue;
            if (l == null) {
                alHilo(s, () -> {
                    validando--;
                    fin.accept(noVale);
                });
                return;
            }
            disco.execute(() -> {
                boolean escrito;
                try {
                    Files.createDirectories(DatosFotos.carpeta(s));
                    escribir(archivo(s, id, true), l.mini());
                    escribir(archivo(s, id, false), l.foto());
                    escrito = true;
                } catch (Throwable e) {
                    Nova3.LOG.error("[Fotos] No se ha podido guardar una foto de {}", j.getGameProfile().getName(), e);
                    escrito = false;
                }
                boolean bien = escrito;
                alHilo(s, () -> {
                    validando--;
                    DatosFotos d2 = DatosFotos.de(s);
                    // mientras se validaba ha podido entrar otra: los topes se miran otra vez
                    String falla = !bien ? DISCO : cabe(d2, dueno, l.foto().length);
                    if (falla != null) {
                        borrarArchivos(s, id);
                        fin.accept(falla);
                        return;
                    }
                    DatosFotos.Foto f = d2.nueva(id, dueno, ahora.getAsLong(), l.foto().length, l.ancho(), l.alto());
                    MINIS.put(id, l.mini());
                    Nova3.LOG.info("[Fotos] {} ha guardado la foto {} ({}x{}, {} KB)", j.getGameProfile().getName(), id, l.ancho(), l.alto(), l.foto().length / 1024);
                    fin.accept(null);
                    if (!j.hasDisconnected()) {
                        MovilRed.enviar(j, APP.id(), "nueva", f.info()::escribir);
                        enviarEstado(j, APP.id());
                        enviarEstado(j, CAMARA.id());
                    }
                });
            });
        });
    }

    /**
     * Guarda una foto ya, en este hilo y sin mirar topes (para preparar datos: pruebas, herramientas de admins). Lo
     * que llega de un cliente pasa por {@link #recibir}, nunca por aquí. También se vuelve a comprimir.
     *
     * @throws Imagenes.NoVale si no es un JPEG que se pueda guardar
     */
    public static DatosFotos.Foto guardarYa(MinecraftServer s, UUID dueno, byte[] jpeg) throws Imagenes.NoVale, IOException {
        Limpia l = limpiar(jpeg);
        DatosFotos d = DatosFotos.de(s);
        String id = nuevoId(s, d);
        Files.createDirectories(DatosFotos.carpeta(s));
        escribir(archivo(s, id, true), l.mini());
        escribir(archivo(s, id, false), l.foto());
        MINIS.put(id, l.mini());
        return d.nueva(id, dueno, ahora.getAsLong(), l.foto().length, l.ancho(), l.alto());
    }

    /** Se acuerda de la miniatura recién hecha (se pide mucho). */
    static void recordarMini(String id, byte[] mini) {
        MINIS.put(id, mini);
    }

    static void borrarArchivos(MinecraftServer s, String id) {
        MINIS.remove(id);
        disco.execute(() -> {
            try {
                Files.deleteIfExists(archivo(s, id, false));
                Files.deleteIfExists(archivoVideo(s, id));
                Files.deleteIfExists(archivo(s, id, true));
            } catch (IOException e) {
                Nova3.LOG.warn("[Fotos] No se ha podido borrar el archivo de la foto {}", id, e);
            }
        });
    }

    // ------------------------------------------------------------------ limpieza y admins

    /**
     * Borra los archivos de una foto que se conservaba ({@link #conservarAlBorrar}) y ya no hace falta. Si la foto ha
     * vuelto al índice (no debería), no se toca. @return si se ha borrado
     */
    public static boolean borrarConservada(MinecraftServer s, String id) {
        if (!idValido(id) || DatosFotos.de(s).foto(id) != null) return false;
        borrarArchivos(s, id);
        Nova3.LOG.info("[Fotos] Borrado el archivo conservado de la foto {}", id);
        return true;
    }

    /**
     * Borra todas las fotos de una persona (sus archivos y su sitio en el índice). Para el panel de admins y la
     * limpieza de quien no entra. No comprueba quién lo pide: eso es cosa de quien llama.
     *
     * @return cuántas se han borrado
     */
    public static int borrarTodasDe(MinecraftServer s, UUID dueno) {
        DatosFotos d = DatosFotos.de(s);
        List<DatosFotos.Foto> suyas = d.pagina(dueno, Long.MAX_VALUE, Integer.MAX_VALUE);
        for (DatosFotos.Foto f : suyas) {
            d.quitar(f);
            borrarArchivos(s, f.id);
            avisarBorrada(s, f.id);
        }
        if (!suyas.isEmpty()) Nova3.LOG.info("[Fotos] Borradas las {} fotos de {}", suyas.size(), dueno);
        return suyas.size();
    }

    /**
     * Borra una foto de quien sea (moderación): sale del índice, se borran sus archivos y se avisa a quien se entere de
     * cada borrado (Minegram quita su publicación; en los chats donde se mandó deja de poder verse). Si su dueño está
     * conectado, su galería se entera. No comprueba quién lo pide: eso es cosa de quien llama.
     *
     * @return la foto borrada, o null si no existía
     */
    public static DatosFotos.Foto borrarPorModeracion(MinecraftServer s, String id) {
        DatosFotos d = DatosFotos.de(s);
        DatosFotos.Foto f = d.foto(id);
        if (f == null) return null;
        d.quitar(f);
        borrarArchivos(s, f.id);
        avisarBorrada(s, f.id);
        // y de los chats donde se mandó: ni el mensaje con ella (si no llevaba texto) ni su miniatura en la lista
        Chats.quitarFoto(s, f.chats, f.id);
        MINIS.remove(f.id);
        Nova3.LOG.info("[Fotos] Borrada la foto {} de {} (moderación)", f.id, f.dueno);
        ServerPlayer j = com.nova3.movil.chats.Agenda.conectado(f.dueno);
        if (j != null) {
            MovilRed.enviar(j, APP.id(), "borrada", b -> b.writeUtf(f.id, LARGO_ID));
            enviarEstado(j, APP.id());
            enviarEstado(j, CAMARA.id());
        }
        return f;
    }

    /**
     * Borra de la carpeta de fotos lo que no está en el índice: archivos de fotos que no llegaron a apuntarse (un
     * cierre brusco) y temporales a medias. Solo con el índice leído bien: si estaba roto o no estaba, no se toca nada
     * (las fotos se recuperan arreglando el índice).
     */
    public static void limpiarCarpeta(MinecraftServer s, boolean indiceBien) {
        if (!indiceBien) return;
        Set<String> conocidas = new HashSet<>();
        for (DatosFotos.Foto f : DatosFotos.de(s).todas()) conocidas.add(f.id);
        conocidas.addAll(conservadas.apply(s));
        Path carpeta = DatosFotos.carpeta(s);
        disco.execute(() -> {
            if (!Files.isDirectory(carpeta)) return;
            int borrados = 0;
            try (DirectoryStream<Path> archivos = Files.newDirectoryStream(carpeta)) {
                for (Path p : archivos) {
                    String nombre = p.getFileName().toString();
                    String id = nombre.endsWith(".min.jpg") ? nombre.substring(0, nombre.length() - 8)
                            : nombre.endsWith(".jpg") || nombre.endsWith(".vid") ? nombre.substring(0, nombre.length() - 4) : null;
                    if (!Files.isRegularFile(p) || (id != null && conocidas.contains(id))) continue;
                    if (id == null && !nombre.endsWith(".tmp")) continue;
                    Files.deleteIfExists(p);
                    borrados++;
                }
            } catch (IOException e) {
                Nova3.LOG.warn("[Fotos] No se ha podido repasar la carpeta de fotos {}", carpeta, e);
            }
            if (borrados > 0) Nova3.LOG.info("[Fotos] Borrados {} archivos sueltos de la carpeta de fotos", borrados);
        });
    }

    /** Borra las fotos de quien lleve más de {@code movil.fotos.dias_sin_entrar} días sin entrar (si no es 0). */
    public static int limpiarViejas(MinecraftServer s) {
        int dias = Config.SERVIDOR.entero(DIAS_SIN_ENTRAR);
        if (dias <= 0) return 0;
        long limite = ahora.getAsLong() - dias * 86_400_000L;
        DatosChats dc = DatosChats.de(s);
        int n = 0;
        for (UUID dueno : DatosFotos.de(s).duenos()) {
            DatosChats.Persona p = dc.persona(dueno);
            // de quien no se sabe cuándo entró, o está dentro, no se borra nada
            if (p == null || p.visto <= 0 || p.visto >= limite || s.getPlayerList().getPlayer(dueno) != null) continue;
            n += borrarTodasDe(s, dueno);
        }
        return n;
    }

    // ------------------------------------------------------------------ lo que se puede pedir

    public static void enviarEstado(ServerPlayer j, String app) {
        DatosFotos d = DatosFotos.de(j.server);
        int cuantas = d.soloFotos(j.getUUID()), tope = porJugador(), max = maxBytes();
        int videos = d.videos(j.getUUID()), topeVideos = Videos.porJugador(), maxVideo = Videos.maxBytes(), segundos = Videos.maxSegundos();
        MovilRed.enviar(j, app, "estado", b -> {
            b.writeVarInt(cuantas);
            b.writeVarInt(tope);
            b.writeVarInt(max);
            b.writeVarInt(videos);
            b.writeVarInt(topeVideos);
            b.writeVarInt(maxVideo);
            b.writeVarInt(segundos);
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

    static void noHay(ServerPlayer j, String id) {
        MovilRed.enviar(j, APP.id(), "no_hay", b -> b.writeUtf(id, LARGO_ID));
    }

    /**
     * Ese jugador pide una foto (la miniatura o la entera). Si puede verla se le manda por trozos; si no (o si no
     * existe), {@code no_hay}: desde fuera no se distingue una cosa de la otra. Lo que ya está en camino (en su cola o
     * leyéndose) no se pide dos veces.
     */
    public static void pedir(ServerPlayer j, String id, boolean entera) {
        if (!puedeVer(j, id)) {
            noHay(j, id);
            return;
        }
        mandarSinMirar(j, id, entera);
    }

    /**
     * Le manda esa foto, esté o no en el índice (una que su dueño borró pero se conserva, {@link #conservarAlBorrar}).
     * No comprueba quién lo pide: eso es cosa de quien llama. Si el archivo no está, {@code no_hay}.
     */
    public static void mandarSinMirar(ServerPlayer j, String id, boolean entera) {
        if (!idValido(id)) {
            noHay(j, id);
            return;
        }
        String clave = (entera ? "f:" : "m:") + id;
        UUID quien = j.getUUID();
        String enVuelo = quien + "/" + clave;
        if (Bajadas.pendiente(quien, APP.id(), clave) || LEYENDO_CLAVES.contains(enVuelo)) return;
        byte[] enMemoria = entera ? null : MINIS.get(id);
        if (enMemoria != null) {
            Bajadas.mandar(j, APP.id(), clave, enMemoria);
            return;
        }
        // ni se lee del disco lo que no va a caber en su cola, ni más de unas pocas lecturas a la vez por jugador
        // de un vídeo, «la entera» es su miniatura (el vídeo se pide aparte: Videos.pedir); una conservada que ya no
        // está en el índice se lee como foto (si era un vídeo no tiene .jpg, y se contesta no_hay)
        DatosFotos.Foto enIndice = DatosFotos.de(j.server).foto(id);
        boolean video = enIndice != null && enIndice.video();
        int tamano = !entera || video ? MINI_BYTES : enIndice != null ? enIndice.bytes : maxBytes();
        if (Bajadas.enCola(quien) + tamano > Bajadas.MAX_EN_COLA || LEYENDO.getOrDefault(quien, 0) >= LECTURAS_A_LA_VEZ) return;
        LEYENDO.merge(quien, 1, Integer::sum);
        LEYENDO_CLAVES.add(enVuelo);
        MinecraftServer s = j.server;
        Path ruta = archivo(s, id, !entera || video);
        disco.execute(() -> {
            byte[] datos;
            try {
                datos = Files.readAllBytes(ruta);
            } catch (IOException e) {
                datos = null;
            }
            byte[] leidos = datos;
            alHilo(s, () -> {
                LEYENDO.computeIfPresent(quien, (u, n) -> n <= 1 ? null : n - 1);
                LEYENDO_CLAVES.remove(enVuelo);
                if (leidos == null || leidos.length == 0) {
                    noHay(j, id);
                    return;
                }
                if (!entera && DatosFotos.de(s).foto(id) != null) MINIS.put(id, leidos);
                Bajadas.mandar(j, APP.id(), clave, leidos);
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
        if (conservarAlBorrar.test(j.server, f.id)) {
            MINIS.remove(f.id);
            Nova3.LOG.info("[Fotos] {} ha borrado la foto {}, pero su archivo se conserva (la lleva un reporte sin cerrar)", j.getGameProfile().getName(), f.id);
        } else borrarArchivos(j.server, f.id);
        avisarBorrada(j.server, f.id);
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
            if (f.video()) adjunto.putInt("duracion", f.duracion);
            m = Chats.enviarCon(j, chat, "", adjunto);
            if (m != null && f.chats.add(chat)) d.cambiado();
        }
        boolean bien = m != null;
        MovilRed.enviar(j, APP.id(), "mandada", b -> {
            b.writeUtf(id, LARGO_ID);
            b.writeVarInt(chat);
            b.writeBoolean(bien);
        });
        return bien;
    }

    /** Pone a cero lo que se está haciendo (para las pruebas y al parar). */
    public static void reiniciar() {
        validando = 0;
        Videos.reiniciar();
        LEYENDO.clear();
        LEYENDO_CLAVES.clear();
    }

    /** Cuántas lecturas del disco hay en marcha (para las pruebas). */
    public static int leyendo() {
        return LEYENDO_CLAVES.size();
    }
}
