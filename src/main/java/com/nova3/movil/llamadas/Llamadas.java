package com.nova3.movil.llamadas;

import com.nova3.Nova3;
import com.nova3.config.Config;
import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.Chat;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.chats.DatosChats;
import com.nova3.movil.datos.DatosMovil;
import com.nova3.movil.red.MovilRed;
import com.nova3.mixin.CanalAccessor;
import com.nova3.mixin.ConexionJuegoAccessor;
import com.nova3.registro.Sonidos;
import io.netty.channel.Channel;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * La app Teléfono: llamadas y videollamadas, entre dos o de un grupo de chat. Todo lo decide el servidor: quién está en
 * llamada con quién, a quién le suena, a quién le llega la voz ({@link Voz}) y el vídeo. El cliente solo pide.
 *
 * <p>Lo que puede pedir un cliente (app {@code llamadas}): {@code llamar} a alguien, {@code llamar_grupo} a un chat de
 * grupo, {@code coger}, {@code colgar} (o rechazar, si le está sonando), silenciar su {@code micro}, cambiar su
 * {@code camara}, mandar un {@code fotograma} de su cámara de atrás y marcar las perdidas como {@code visto}.
 *
 * <p>Lo que recibe: el {@code estado} de su llamada cada vez que cambia, el {@code fin} con su motivo, unas veces por
 * segundo las {@code caras} de los demás (giro de cabeza, si hablan, lo que llevan en la cabeza y el color de su cielo:
 * con eso su móvil dibuja a cada uno en local, sin vídeo) y los {@code fotograma} de quien tiene la cámara de atrás.
 * El historial va en sus datos guardados del móvil ({@code h}: lista, la más nueva primero; {@code sin_ver}).
 *
 * <p><b>Para otros sistemas</b> (la moderación): {@link #puedeUsar}, {@link #permisoLlamar} y {@link #apunte}.
 */
public final class Llamadas {

    private Llamadas() {}

    public static final AppMovil APP = Apps.registrar(new AppMovil("llamadas", 2));

    // la configuración (el interruptor de la app es movil.llamadas.activa, como el de todas)
    public static final String MAX_GRUPO = "movil.llamadas.max_grupo", KBPS_LLAMADA = "movil.llamadas.kbps_video",
            KBPS_TOTAL = "movil.llamadas.kbps_total", SEGUNDOS_TONO = "movil.llamadas.segundos_tono",
            POR_MINUTO = "movil.llamadas.por_minuto";

    /** Por qué acaba una llamada (o por qué no empieza), como se le dice a cada uno. */
    public static final int FIN_COLGADA = 0, FIN_RECHAZADA = 1, FIN_SIN_RESPUESTA = 2, FIN_OCUPADO = 3, FIN_NO_DISPONIBLE = 4,
            FIN_CORTADA = 5, FIN_PERDIDA = 6, FIN_ESPERA = 7, FIN_NO_PUEDES = 8;
    /** Los tipos del historial. */
    public static final int PERDIDA = 0, HECHA = 1, RECIBIDA = 2;
    /** Cuántas llamadas guarda el historial de cada uno. */
    public static final int HISTORIAL_MAX = 50;

    /** Un fotograma de la cámara de atrás: lo que puede ocupar y medir, y cuántos por segundo se reenvían de cada uno. */
    public static final int MAX_FOTOGRAMA = 24 * 1024, MIN_FOTOGRAMA = 100, MAX_LADO_VIDEO = 320, MIN_LADO_VIDEO = 16, MAX_FPS = 10;
    /** Cada cuántos tics se mandan las caras y suena el tono. */
    public static final int TICS_CARAS = 5, TICS_TONO = 50;
    /**
     * Contra el spam: lo que espera quien llama para volver a llamar a la misma persona (o grupo) después de una llamada
     * (se dobla con cada una seguida que no se coge, hasta {@link #ESPERA_MAX_MS}), lo que tiene que pasar entre dos
     * «Llamada perdida» en el mismo chat y lo que tiene que pasar entre dos envíos del historial a un jugador.
     */
    public static final long ESPERA_MS = 5_000L, ESPERA_MAX_MS = 120_000L, PERDIDA_EN_CHAT_MS = 60_000L, HISTORIAL_CADA_MS = 1_000L;
    /** Si una pareja lleva este tiempo sin llamarse, las seguidas vuelven a cero. */
    private static final long SEGUIDAS_OLVIDO_MS = 600_000L;
    /** El color de cielo que se manda de un admin en vanish: no dice ni la dimensión ni el bioma. */
    public static final int CIELO_NEUTRO = 0xFF7BA4D8;

    // ------------------------------------------------------------------ los enganches para otros sistemas

    /**
     * Quién puede usar el teléfono (llamar, recibir llamadas y seguir en una). Por defecto, todos. La moderación lo
     * usará para quien está silenciado o tiene el móvil retenido: no llama, a quien le llama le sale «no disponible»
     * y, si ya estaba en una llamada, se le corta en el siguiente repaso (cada segundo). Quien lo cambie debe encadenar
     * con el que hubiera: {@code Llamadas.puedeUsar = Llamadas.puedeUsar.and(...)}.
     */
    public static Predicate<ServerPlayer> puedeUsar = j -> true;

    /**
     * Una regla más para llamar a alguien (además de las de los chats: el vanish). Por defecto, sí. Quien lo cambie
     * debe encadenar con el que hubiera.
     */
    public static BiPredicate<ServerPlayer, UUID> permisoLlamar = (quien, aQuien) -> true;

    /**
     * Quién puede EMPEZAR una llamada ahora (además de {@link #puedeUsar}). Por defecto, todos. La moderación lo usa
     * para el congelado, que sigue en la suya y puede coger las que le lleguen (así un admin puede llamarle), pero no
     * empieza ninguna; y para decirle al silenciado por qué no puede. Se mira antes que {@link #puedeUsar}, así que
     * puede avisar al jugador. Si dice que no, a quien llama le llega {@link #FIN_NO_PUEDES}. Quien lo cambie debe
     * encadenar con el que hubiera.
     */
    public static Predicate<ServerPlayer> puedeLlamar = j -> true;

    /** Lo que se apunta de cada llamada al acabar: quién llamó a quién y cuánto duró. Nunca lo que se dijo o se vio. */
    public interface Apunte {
        /** @param ms lo que duró desde que la cogió el primero, o -1 si nadie la cogió */
        void apuntar(MinecraftServer servidor, String quien, List<String> aQuien, boolean video, long ms);
    }

    /** Por defecto, al registro del servidor con el prefijo de la moderación. La moderación puede cambiarlo por el suyo. */
    public static Apunte apunte = (s, quien, aQuien, video, ms) -> Nova3.LOG.info("[Moderación] {} de {} a {}: {}",
            video ? "Videollamada" : "Llamada", quien, String.join(", ", aQuien), ms < 0 ? "sin respuesta" : duracion(ms));

    /** La hora (ms). Solo se cambia en las pruebas. */
    public static LongSupplier reloj = System::currentTimeMillis;

    /** El tono: solo a quien recibe la llamada (no al mundo, que delataría dónde está). Solo se cambia en las pruebas. */
    public static Consumer<ServerPlayer> tono = j -> j.playNotifySound(Sonidos.MOVIL_TONO, SoundSource.PLAYERS, 0.9F, 1.0F);

    /**
     * Si a ese jugador se le puede mandar vídeo ahora: su canal de red no va atascado. Si va lleno, el fotograma se tira
     * (y sigue viendo el anterior) en vez de acumularse. Solo se cambia en las pruebas.
     */
    public static Predicate<ServerPlayer> canalLibre = j -> {
        if (j.connection == null) return false;
        Connection c = ((ConexionJuegoAccessor) j.connection).getNova3Conexion();
        Channel canal = c == null ? null : ((CanalAccessor) c).getNova3Canal();
        // sin canal (un jugador de mentira) no hay nada que se pueda atascar
        return canal == null || canal.isWritable();
    };

    // ------------------------------------------------------------------ el estado

    private static final Map<Integer, Llamada> LLAMADAS = new LinkedHashMap<>();
    /** La llamada de cada uno (como mucho una: a quien está en otra se le da «ocupado»). */
    private static final Map<UUID, Llamada> DE = new HashMap<>();
    private static int siguiente = 1;
    private static final TopeBytes TOPE = new TopeBytes();
    private static final Object TOTAL = "total";
    /** De cada pareja «quien llama → a quién» (una persona o un grupo): {hasta cuándo espera, seguidas sin coger, cuándo acabó}. */
    private static final Map<String, long[]> ESPERAS = new HashMap<>();
    /** Cuándo ha intentado llamar cada uno en el último minuto. */
    private static final Map<UUID, ArrayDeque<Long>> INTENTOS = new HashMap<>();
    /** Cuándo se escribió la última «Llamada perdida» en cada chat. */
    private static final Map<Integer, Long> PERDIDA_EN_CHAT = new HashMap<>();
    /** Cuándo se le mandó el historial a cada uno, y a quién hay que mandárselo en cuanto se pueda. */
    private static final Map<UUID, Long> HISTORIAL_ENVIADO = new HashMap<>();
    private static final Set<UUID> HISTORIAL_PENDIENTE = new HashSet<>();

    public static void registrar() {
        Config.SERVIDOR.definirEntero(MAX_GRUPO, 6, 2, 8, "Llamadas: cuánta gente cabe en una llamada de grupo, contando a quien llama.");
        Config.SERVIDOR.definirEntero(KBPS_LLAMADA, 640, 64, 8192, "Llamadas: kilobits por segundo de vídeo (cámara de atrás) que se reenvían en cada llamada, sumando todo lo que sale hacia todos.");
        Config.SERVIDOR.definirEntero(KBPS_TOTAL, 8192, 256, 262144, "Llamadas: kilobits por segundo de vídeo que reenvía el servidor entre todas las llamadas.");
        Config.SERVIDOR.definirEntero(SEGUNDOS_TONO, 30, 5, 120, "Llamadas: segundos que suena una llamada antes de darla por perdida.");
        Config.SERVIDOR.definirEntero(POR_MINUTO, 6, 1, 60, "Llamadas: cuántas llamadas puede intentar cada jugador por minuto (contra el spam).");

        String app = APP.id();
        MovilRed.alRecibir(app, "llamar", (j, b) -> llamar(j, b.readUUID(), b.readBoolean()));
        MovilRed.alRecibir(app, "llamar_grupo", (j, b) -> llamarGrupo(j, b.readVarInt(), b.readBoolean()));
        MovilRed.alRecibir(app, "coger", (j, b) -> coger(j));
        MovilRed.alRecibir(app, "colgar", (j, b) -> colgar(j));
        MovilRed.alRecibir(app, "micro", (j, b) -> silenciar(j, b.readBoolean()));
        MovilRed.alRecibir(app, "camara", (j, b) -> camara(j, b.readVarInt()));
        MovilRed.alRecibir(app, "fotograma", (j, b) -> fotograma(j, b.readByteArray(MAX_FOTOGRAMA)));
        MovilRed.alRecibir(app, "visto", (j, b) -> visto(j));
        MovilRed.alRecibir(app, "estado", (j, b) -> {
            Llamada l = DE.get(j.getUUID());
            if (l != null) enviarEstado(j.server, l, j.getUUID());
        });

        // quien sale de un grupo (o le quitan, o se borra) sale al momento de la llamada de ese grupo
        Chats.alSalirDeGrupo = Chats.alSalirDeGrupo.andThen(Llamadas::revisarGrupo);

        ServerTickEvents.END_SERVER_TICK.register(Llamadas::tic);
        ServerPlayConnectionEvents.DISCONNECT.register((conexion, servidor) -> {
            UUID id = conexion.player.getUUID();
            servidor.execute(() -> alDesconectar(servidor, id));
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            LLAMADAS.clear();
            DE.clear();
            TOPE.vaciar();
            ESPERAS.clear();
            INTENTOS.clear();
            PERDIDA_EN_CHAT.clear();
            HISTORIAL_ENVIADO.clear();
            HISTORIAL_PENDIENTE.clear();
            Voz.fijar(Map.of());
        });
    }

    /** Ese jugador ha salido del servidor: se le saca de su llamada y se olvida todo lo suyo que hay en memoria. */
    public static void alDesconectar(MinecraftServer s, UUID id) {
        salir(s, id, FIN_CORTADA);
        TOPE.olvidar(claveFps(id));
        Voz.olvidar(id);
        INTENTOS.remove(id);
        HISTORIAL_ENVIADO.remove(id);
        HISTORIAL_PENDIENTE.remove(id);
    }

    private static String claveFps(UUID id) {
        return "fps:" + id;
    }

    /** Si lleva cuenta de lo que manda por segundo (para las pruebas: al salir del servidor se olvida). */
    public static boolean conCuentaDeVideo(UUID id) {
        return TOPE.tiene(claveFps(id));
    }

    /** «1:05» o «1:02:03». */
    public static String duracion(long ms) {
        long s = Math.max(0, ms / 1000L);
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }

    /** La llamada de ese jugador (le esté sonando o esté dentro), o null. */
    public static Llamada de(UUID quien) {
        return DE.get(quien);
    }

    /** Si ese jugador está en una llamada (o le está sonando una). */
    public static boolean ocupado(UUID quien) {
        return DE.containsKey(quien);
    }

    // ------------------------------------------------------------------ las reglas

    /**
     * Si {@code a} puede llamar a {@code b} por las reglas de los chats: a un admin en vanish solo si él tiene chat
     * contigo (las mismas que {@link Chats#permisoAbrir}, que ya lleva el vanish, o que ya haya un chat entre los dos).
     */
    public static boolean permitido(ServerPlayer a, UUID b) {
        if (!permisoLlamar.test(a, b)) return false;
        return Chats.permisoAbrir.test(a, b) || DatosChats.de(a.server).privado(a.getUUID(), b) != null;
    }

    /** Si ese jugador puede estar en una llamada ahora: lleva el móvil y nada se lo impide. */
    public static boolean puedeEstar(ServerPlayer j) {
        return j != null && !j.hasDisconnected() && Movil.tieneMovil(j) && puedeUsar.test(j);
    }

    /**
     * Ese jugador si se le puede llamar ahora desde {@code a}: está, lleva móvil, nada se lo impide y {@link #permitido}.
     * Si no, null: desde fuera no se distingue por qué (de un admin en vanish no se sabe ni que está conectado).
     */
    static ServerPlayer alcanzable(ServerPlayer a, UUID b) {
        if (!permitido(a, b)) return null;
        ServerPlayer jb = Agenda.conectado(b);
        return puedeEstar(jb) ? jb : null;
    }

    /** Si ese jugador sigue en el grupo de esa llamada (en una entre dos, siempre). */
    static boolean sigueEnGrupo(MinecraftServer s, Llamada l, UUID quien) {
        if (!l.esGrupo()) return true;
        Chat c = DatosChats.de(s).chat(l.chat);
        return c != null && c.grupo && c.es(quien);
    }

    /**
     * Si ese jugador sigue teniendo permiso para estar en esa llamada ({@link #permisoLlamar}, que puede cambiar en
     * mitad de una): quien recibe, si quien llamó aún podría llamarle; quien llamó, en una entre dos, si aún podría
     * llamar al otro.
     */
    private static boolean sigueConPermiso(ServerPlayer j, Llamada l) {
        if (j.getUUID().equals(l.quien)) {
            if (l.esGrupo() || l.llamadosIds.isEmpty()) return true;
            return permisoLlamar.test(j, l.llamadosIds.get(0));
        }
        ServerPlayer q = Agenda.conectado(l.quien);
        return q == null || permisoLlamar.test(q, j.getUUID());
    }

    // ------------------------------------------------------------------ contra el spam

    private static String pareja(UUID quien, UUID aQuien) {
        return quien + ">" + aQuien;
    }

    private static String pareja(UUID quien, int grupo) {
        return quien + ">g" + grupo;
    }

    /**
     * Si {@code quien} puede intentar ahora esa llamada: no está esperando tras la última a esa misma pareja y no ha
     * pasado de {@link #POR_MINUTO} intentos en el último minuto. Si puede, se le cuenta el intento.
     */
    private static boolean dejaIntentar(UUID quien, String pareja, long ahora) {
        long[] e = ESPERAS.get(pareja);
        if (e != null && ahora < e[0]) return false;
        ArrayDeque<Long> q = INTENTOS.computeIfAbsent(quien, u -> new ArrayDeque<>());
        while (!q.isEmpty() && ahora - q.peekFirst() >= 60_000L) q.pollFirst();
        if (q.size() >= Config.SERVIDOR.entero(POR_MINUTO)) return false;
        q.addLast(ahora);
        return true;
    }

    /** Acaba una llamada de esa pareja: espera 5 s (o el doble con cada una seguida que no se ha cogido). */
    private static void esperaTras(String pareja, boolean cogida, long ahora) {
        long[] e = ESPERAS.computeIfAbsent(pareja, k -> new long[3]);
        if (cogida || ahora - e[2] > SEGUIDAS_OLVIDO_MS) e[1] = 0;
        if (!cogida) e[1]++;
        long ms = ESPERA_MS << Math.min(10, Math.max(0, e[1] - 1));
        e[0] = ahora + Math.min(ESPERA_MAX_MS, ms);
        e[2] = ahora;
    }

    /** Hasta cuándo (ms) espera {@code quien} para volver a llamar a {@code aQuien}, o 0 si no espera. */
    public static long esperaHasta(UUID quien, UUID aQuien) {
        long[] e = ESPERAS.get(pareja(quien, aQuien));
        return e == null ? 0 : e[0];
    }

    // ------------------------------------------------------------------ llamar

    /**
     * {@code a} llama a {@code b}. Si no se puede, a {@code a} le llega el {@code fin} con el motivo (ocupado o no
     * disponible) y se apunta en su historial.
     *
     * @return la llamada, o null si no ha empezado a sonar
     */
    public static Llamada llamar(ServerPlayer a, UUID b, boolean video) {
        if (!Apps.activa(APP.id()) || DE.containsKey(a.getUUID()) || b == null || b.equals(a.getUUID())) return null;
        MinecraftServer s = a.server;
        if (!puedeEmpezar(a, DatosChats.de(s).nombre(b))) return null;
        long ahora = reloj.getAsLong();
        String nombreB = DatosChats.de(s).nombre(b);
        if (!dejaIntentar(a.getUUID(), pareja(a.getUUID(), b), ahora)) {
            fin(s, a.getUUID(), FIN_ESPERA, nombreB);
            return null;
        }
        ServerPlayer jb = alcanzable(a, b);
        if (jb == null) {
            apuntar(s, a.getUUID(), b, -1, nombreB, HECHA, video, 0, ahora, false);
            fin(s, a.getUUID(), FIN_NO_DISPONIBLE, nombreB);
            return null;
        }
        Llamada suya = DE.get(b);
        if (suya != null) {
            apuntar(s, a.getUUID(), b, -1, nombreB, HECHA, video, 0, ahora, false);
            // mientras siga en esa llamada, solo la primera vez que le llama cada uno le queda como perdida
            if (suya.ocupadoAvisado.add(a.getUUID()))
                apuntar(s, b, a.getUUID(), -1, a.getGameProfile().getName(), PERDIDA, video, 0, ahora, true);
            fin(s, a.getUUID(), FIN_OCUPADO, nombreB);
            return null;
        }
        Llamada l = nueva(a, -1, "", video, ahora);
        meter(l, jb, Llamada.SONANDO);
        empezar(s, l);
        return l;
    }

    /**
     * {@code a} llama a un chat de grupo suyo: suena a los del grupo que estén conectados, con móvil y libres, hasta
     * {@link #MAX_GRUPO} contándole a él.
     *
     * @return la llamada, o null si no ha empezado a sonar
     */
    public static Llamada llamarGrupo(ServerPlayer a, int chat, boolean video) {
        if (!Apps.activa(APP.id()) || DE.containsKey(a.getUUID())) return null;
        MinecraftServer s = a.server;
        Chat c = DatosChats.de(s).chat(chat);
        if (c == null || !c.grupo || !c.es(a.getUUID())) return null;
        if (!puedeEmpezar(a, c.nombre)) return null;
        long ahora = reloj.getAsLong();
        if (!dejaIntentar(a.getUUID(), pareja(a.getUUID(), c.id), ahora)) {
            fin(s, a.getUUID(), FIN_ESPERA, c.nombre);
            return null;
        }
        int max = Config.SERVIDOR.entero(MAX_GRUPO);
        List<ServerPlayer> invitados = new ArrayList<>();
        for (UUID m : c.miembros.keySet()) {
            if (invitados.size() >= max - 1) break;
            // a un admin en vanish no le suena (para quien no puede verle, no está conectado)
            if (m.equals(a.getUUID()) || DE.containsKey(m) || !permisoLlamar.test(a, m) || !Agenda.seVeConectado(a, m)) continue;
            ServerPlayer jm = Agenda.conectado(m);
            if (puedeEstar(jm)) invitados.add(jm);
        }
        if (invitados.isEmpty()) {
            apuntar(s, a.getUUID(), null, c.id, c.nombre, HECHA, video, 0, ahora, false);
            fin(s, a.getUUID(), FIN_NO_DISPONIBLE, c.nombre);
            return null;
        }
        Llamada l = nueva(a, c.id, c.nombre, video, ahora);
        for (ServerPlayer j : invitados) meter(l, j, Llamada.SONANDO);
        empezar(s, l);
        return l;
    }

    /**
     * Si {@code a} puede empezar una llamada ahora ({@link #puedeLlamar} y {@link #puedeEstar}). Si no, y lleva el
     * móvil, le llega {@link #FIN_NO_PUEDES} (sin móvil no hay pantalla de llamada que cerrar).
     */
    private static boolean puedeEmpezar(ServerPlayer a, String nombre) {
        if (puedeLlamar.test(a) && puedeEstar(a)) return true;
        if (!a.hasDisconnected() && Movil.tieneMovil(a)) fin(a.server, a.getUUID(), FIN_NO_PUEDES, nombre);
        return false;
    }

    private static Llamada nueva(ServerPlayer a, int chat,
 String grupo, boolean video, long ahora) {
        Llamada l = new Llamada(siguiente++, a.getUUID(), chat, grupo, video, ahora);
        Llamada.Miembro yo = meter(l, a, Llamada.DENTRO);
        yo.entro = ahora;
        yo.camara = video ? Llamada.CAM_DELANTERA : Llamada.CAM_NO;
        LLAMADAS.put(l.id, l);
        return l;
    }

    private static Llamada.Miembro meter(Llamada l, ServerPlayer j, int estado) {
        Llamada.Miembro m = new Llamada.Miembro(j.getUUID(), j.getGameProfile().getName(), estado);
        l.miembros.put(j.getUUID(), m);
        if (!j.getUUID().equals(l.quien)) {
            l.llamados.add(m.nombre);
            l.llamadosIds.add(m.id);
        }
        DE.put(j.getUUID(), l);
        return m;
    }

    private static void empezar(MinecraftServer s, Llamada l) {
        enviarATodos(s, l);
        // el primer timbrazo, ya
        for (Llamada.Miembro m : l.miembros.values())
            if (m.estado == Llamada.SONANDO) sonar(Agenda.conectado(m.id));
    }

    // ------------------------------------------------------------------ coger, colgar, salir

    /** A ese jugador le está sonando una llamada y la coge. @return si la ha cogido */
    public static boolean coger(ServerPlayer j) {
        Llamada l = DE.get(j.getUUID());
        if (l == null || !puedeEstar(j)) return false;
        Llamada.Miembro m = l.miembro(j.getUUID());
        if (m == null || m.estado != Llamada.SONANDO) return false;
        if (!sigueEnGrupo(j.server, l, j.getUUID())) {
            // ya no está en el grupo: ni la coge ni le sigue sonando
            salir(j.server, j.getUUID(), FIN_CORTADA);
            return false;
        }
        long ahora = reloj.getAsLong();
        m.estado = Llamada.DENTRO;
        m.entro = ahora;
        if (l.inicio < 0) l.inicio = ahora;
        if (l.video) m.camara = Llamada.CAM_DELANTERA;
        cambiada(j.server, l);
        return true;
    }

    /**
     * Ese jugador cuelga. Si le estaba sonando, la rechaza; si es quien llama y nadie la ha cogido aún, se cancela para
     * todos (y a ellos les queda como perdida). @return si estaba en una llamada
     */
    public static boolean colgar(ServerPlayer j) {
        Llamada l = DE.get(j.getUUID());
        if (l == null) return false;
        MinecraftServer s = j.server;
        Llamada.Miembro m = l.miembro(j.getUUID());
        long ahora = reloj.getAsLong();
        if (m.estado == Llamada.SONANDO) {
            quitar(s, l, m, ahora, false, FIN_COLGADA);
            comprobar(s, l, FIN_RECHAZADA);
        } else if (l.inicio < 0) {
            terminar(s, l, FIN_COLGADA, FIN_PERDIDA);
        } else {
            quitar(s, l, m, ahora, false, FIN_COLGADA);
            comprobar(s, l, FIN_COLGADA);
        }
        return true;
    }

    /** Ese jugador se va de su llamada sin colgar (ha salido del servidor, ha perdido el móvil...). */
    public static void salir(MinecraftServer s, UUID quien, int motivo) {
        Llamada l = DE.get(quien);
        if (l == null) return;
        Llamada.Miembro m = l.miembro(quien);
        long ahora = reloj.getAsLong();
        if (m.estado == Llamada.DENTRO && l.inicio < 0) {
            // quien llamaba se ha ido antes de que nadie la cogiera: a los demás les queda como perdida
            terminar(s, l, motivo, FIN_PERDIDA);
            return;
        }
        quitar(s, l, m, ahora, m.estado == Llamada.SONANDO, motivo);
        comprobar(s, l, motivo);
    }

    /**
     * Mira si ese jugador puede seguir en su llamada (lleva el móvil, nada se lo impide, sigue teniendo permiso y, si es
     * de grupo, sigue en el grupo); si no, le saca. Se hace cada segundo con todos los que están en una llamada.
     * @return si se le ha sacado
     */
    public static boolean revisar(ServerPlayer j) {
        Llamada l = DE.get(j.getUUID());
        if (l == null) return false;
        if (puedeEstar(j) && sigueEnGrupo(j.server, l, j.getUUID()) && sigueConPermiso(j, l)) return false;
        salir(j.server, j.getUUID(), FIN_CORTADA);
        return true;
    }

    /** Alguien ha dejado de estar en ese grupo de chat: se saca de su llamada a quien ya no está en él. */
    public static void revisarGrupo(MinecraftServer s, int chat) {
        for (Llamada l : new ArrayList<>(LLAMADAS.values())) {
            if (l.chat != chat) continue;
            for (Llamada.Miembro m : l.miembros())
                if (LLAMADAS.containsKey(l.id) && DE.get(m.id) == l && !sigueEnGrupo(s, l, m.id)) salir(s, m.id, FIN_CORTADA);
        }
    }

    /**
     * A los que les está sonando esa llamada desde hace más de {@link #SEGUNDOS_TONO} se les apunta como perdida; si ya
     * no queda nadie a quien le suene ni con quien hablar, se acaba.
     */
    public static void caducar(MinecraftServer s, Llamada l, long ahora) {
        if (!LLAMADAS.containsKey(l.id) || ahora - l.creada < Config.SERVIDOR.entero(SEGUNDOS_TONO) * 1000L) return;
        boolean alguno = false;
        for (Llamada.Miembro m : l.miembros()) {
            if (m.estado != Llamada.SONANDO) continue;
            quitar(s, l, m, ahora, true, FIN_PERDIDA);
            alguno = true;
        }
        if (alguno) comprobar(s, l, FIN_SIN_RESPUESTA);
    }

    /**
     * Saca a uno de la llamada: se apunta en su historial y se le dice que ha acabado para él.
     *
     * @param perdida si le estaba sonando y no la ha cogido (no la ha rechazado él): cuenta como perdida sin ver y, si es
     *                entre dos, se escribe en el chat
     */
    private static void quitar(MinecraftServer s, Llamada l, Llamada.Miembro m, long ahora, boolean perdida, int motivo) {
        l.miembros.remove(m.id);
        DE.remove(m.id);
        Voz.olvidar(m.id);
        historialDe(s, l, m, ahora, perdida);
        fin(s, m.id, motivo, nombrePara(s, l, m.id));
    }

    /** Si ya no queda llamada (nadie dentro, o menos de dos entre dentro y sonando), se acaba; si no, todos al día. */
    private static void comprobar(MinecraftServer s, Llamada l, int motivo) {
        int dentro = l.cuantos(Llamada.DENTRO), sonando = l.cuantos(Llamada.SONANDO);
        if (dentro == 0 || dentro + sonando < 2) terminar(s, l, motivo, FIN_PERDIDA);
        else cambiada(s, l);
    }

    /**
     * Acaba la llamada para todos los que quedan. {@code motivo} es lo que se les dice a los que estaban dentro y
     * {@code motivoSonando} a los que les estaba sonando (a ellos les queda como perdida).
     */
    private static void terminar(MinecraftServer s, Llamada l, int motivo, int motivoSonando) {
        long ahora = reloj.getAsLong();
        for (Llamada.Miembro m : l.miembros()) {
            boolean sonando = m.estado == Llamada.SONANDO;
            quitar(s, l, m, ahora, sonando, sonando ? motivoSonando : motivo);
        }
        LLAMADAS.remove(l.id);
        TOPE.olvidar(l);
        recalcularVoz(l);
        if (l.esGrupo()) esperaTras(pareja(l.quien, l.chat), l.inicio >= 0, ahora);
        else if (!l.llamadosIds.isEmpty()) esperaTras(pareja(l.quien, l.llamadosIds.get(0)), l.inicio >= 0, ahora);
        String quien = DatosChats.de(s).nombre(l.quien);
        apunte.apuntar(s, quien, List.copyOf(l.llamados), l.video, l.inicio < 0 ? -1 : ahora - l.inicio);
    }

    /** Ha cambiado algo de la llamada: la voz se recalcula y todos reciben el estado nuevo. */
    private static void cambiada(MinecraftServer s, Llamada l) {
        recalcularVoz(l);
        enviarATodos(s, l);
    }

    // ------------------------------------------------------------------ micro y cámara

    /** Silencia (o no) el micro de ese jugador en su llamada. @return si estaba en una */
    public static boolean silenciar(ServerPlayer j, boolean silenciado) {
        Llamada l = DE.get(j.getUUID());
        if (l == null || !puedeEstar(j)) return false;
        l.miembro(j.getUUID()).silenciado = silenciado;
        cambiada(j.server, l);
        return true;
    }

    /** Cambia la cámara de ese jugador ({@link Llamada#CAM_NO}, delantera o trasera). @return si ha cambiado */
    public static boolean camara(ServerPlayer j, int camara) {
        Llamada l = DE.get(j.getUUID());
        if (l == null || !puedeEstar(j) || camara < Llamada.CAM_NO || camara > Llamada.CAM_TRASERA) return false;
        Llamada.Miembro m = l.miembro(j.getUUID());
        if (m.estado != Llamada.DENTRO) return false;
        m.camara = camara;
        if (camara != Llamada.CAM_TRASERA) m.ultimoFotograma = null;
        if (camara != Llamada.CAM_NO) l.video = true;
        cambiada(j.server, l);
        return true;
    }

    /** Lo que le toca por segundo (bytes) a cada uno que manda vídeo en esa llamada, para que su móvil elija calidad. */
    public static int presupuesto(Llamada l) {
        int emisores = 0, dentro = 0;
        for (Llamada.Miembro m : l.miembros.values()) {
            if (m.estado != Llamada.DENTRO) continue;
            dentro++;
            if (m.camara == Llamada.CAM_TRASERA) emisores++;
        }
        long limite = Config.SERVIDOR.entero(KBPS_LLAMADA) * 125L;
        return (int) (limite / Math.max(1, emisores) / Math.max(1, dentro - 1));
    }

    /**
     * Un fotograma de la cámara de atrás de ese jugador: se reenvía a los demás que están dentro de su llamada, y a nadie
     * más. Se tira (y el otro sigue viendo el anterior) si no es un JPEG de un tamaño que vale, si manda más de
     * {@link #MAX_FPS} por segundo o si no cabe en lo que se puede reenviar por segundo en su llamada
     * ({@link #KBPS_LLAMADA}) o en todo el servidor ({@link #KBPS_TOTAL}).
     *
     * @return si se ha reenviado
     */
    public static boolean fotograma(ServerPlayer j, byte[] jpeg) {
        Llamada l = DE.get(j.getUUID());
        if (l == null || !puedeEstar(j) || jpeg == null || jpeg.length < MIN_FOTOGRAMA || jpeg.length > MAX_FOTOGRAMA) return false;
        Llamada.Miembro m = l.miembro(j.getUUID());
        if (m.estado != Llamada.DENTRO || m.camara != Llamada.CAM_TRASERA) return false;
        int[] medida = Jpeg.medida(jpeg);
        if (medida == null || medida[0] < MIN_LADO_VIDEO || medida[1] < MIN_LADO_VIDEO || medida[0] > MAX_LADO_VIDEO || medida[1] > MAX_LADO_VIDEO)
            return false;
        long ahora = reloj.getAsLong();
        // a quien tiene el canal atascado no se le manda: se le tira (y sigue viendo el anterior)
        List<ServerPlayer> otros = new ArrayList<>();
        for (Llamada.Miembro o : l.miembros.values()) {
            if (o.estado != Llamada.DENTRO || o == m) continue;
            ServerPlayer jo = Agenda.conectado(o.id);
            if (jo != null && canalLibre.test(jo)) otros.add(jo);
        }
        if (otros.isEmpty()) return false;
        if (!TOPE.gastar(claveFps(j.getUUID()), 1, MAX_FPS, ahora)) return false;
        long coste = (long) jpeg.length * otros.size();
        if (TOPE.usado(l, ahora) + coste > Config.SERVIDOR.entero(KBPS_LLAMADA) * 125L
                || TOPE.usado(TOTAL, ahora) + coste > Config.SERVIDOR.entero(KBPS_TOTAL) * 125L) return false;
        TOPE.sumar(l, coste, ahora);
        TOPE.sumar(TOTAL, coste, ahora);
        m.ultimoFotograma = jpeg;
        for (ServerPlayer jo : otros) {
            MovilRed.enviar(jo, APP.id(), "fotograma", b -> {
                b.writeUUID(m.id);
                b.writeByteArray(jpeg);
            });
        }
        return true;
    }

    /** El último fotograma de la cámara de atrás que se ha reenviado de ese jugador, o null. */
    public static byte[] ultimoFotograma(UUID quien) {
        Llamada l = DE.get(quien);
        Llamada.Miembro m = l == null ? null : l.miembro(quien);
        return m == null ? null : m.ultimoFotograma;
    }

    // ------------------------------------------------------------------ la voz

    /**
     * Rehace la parte de esa llamada en la regla de quién oye a quién (las demás llamadas no se tocan): cada uno de los
     * que están dentro, a los demás de dentro (si no está silenciado). Si la llamada ya ha acabado, se quita su parte.
     */
    private static void recalcularVoz(Llamada l) {
        Map<UUID, Set<UUID>> socios = new HashMap<>();
        if (LLAMADAS.containsKey(l.id)) {
            List<Llamada.Miembro> dentro = l.dentro();
            for (Llamada.Miembro m : dentro) {
                if (m.silenciado) continue;
                Set<UUID> oyen = new HashSet<>();
                for (Llamada.Miembro o : dentro)
                    if (o != m) oyen.add(o.id);
                if (!oyen.isEmpty()) socios.put(m.id, oyen);
            }
        }
        Voz.cambiar(l.vozPuesta, socios);
        l.vozPuesta = new HashSet<>(socios.keySet());
    }

    // ------------------------------------------------------------------ cada tic

    private static void tic(MinecraftServer s) {
        long ahora = reloj.getAsLong();
        if (!HISTORIAL_PENDIENTE.isEmpty()) enviarHistoriales(s, ahora);
        if (s.getTickCount() % 1200 == 0) olvidarViejo(ahora);
        if (LLAMADAS.isEmpty()) return;
        for (Llamada l : new ArrayList<>(LLAMADAS.values())) caducar(s, l, ahora);
        int t = s.getTickCount();
        if (t % 20 == 0) {
            for (UUID u : new ArrayList<>(DE.keySet())) {
                ServerPlayer j = Agenda.conectado(u);
                if (j == null) salir(s, u, FIN_CORTADA);
                else revisar(j);
            }
        }
        if (t % TICS_TONO == 0)
            for (Llamada l : LLAMADAS.values())
                for (Llamada.Miembro m : l.miembros.values())
                    if (m.estado == Llamada.SONANDO) sonar(Agenda.conectado(m.id));
        if (t % TICS_CARAS == 0) for (Llamada l : LLAMADAS.values()) enviarCaras(s, l, ahora);
    }

    /** El tono, solo para quien recibe la llamada (si se oyera alrededor, delataría dónde está, por ejemplo en vanish). */
    private static void sonar(ServerPlayer j) {
        if (j != null) tono.accept(j);
    }

    /** Lo del spam que ya no hace falta recordar (cada minuto). */
    private static void olvidarViejo(long ahora) {
        ESPERAS.values().removeIf(e -> ahora >= e[0] && ahora - e[2] > SEGUIDAS_OLVIDO_MS);
        INTENTOS.values().removeIf(q -> q.isEmpty() || ahora - q.peekLast() >= 60_000L);
        PERDIDA_EN_CHAT.values().removeIf(t -> ahora - t >= PERDIDA_EN_CHAT_MS);
    }

    // ------------------------------------------------------------------ lo que se manda

    /** A qué nombre ve la llamada ese jugador: el del grupo o el de la otra persona. */
    private static String nombrePara(MinecraftServer s, Llamada l, UUID para) {
        if (l.esGrupo()) return l.grupo;
        if (!para.equals(l.quien)) return DatosChats.de(s).nombre(l.quien);
        for (Llamada.Miembro m : l.miembros.values())
            if (!m.id.equals(para)) return m.nombre;
        return l.llamados.isEmpty() ? "" : l.llamados.get(0);
    }

    private static void enviarATodos(MinecraftServer s, Llamada l) {
        for (UUID u : new ArrayList<>(l.miembros.keySet())) enviarEstado(s, l, u);
    }

    /** El estado de su llamada, como lo ve ese jugador. */
    static void enviarEstado(MinecraftServer s, Llamada l, UUID para) {
        ServerPlayer j = Agenda.conectado(para);
        Llamada.Miembro yo = l.miembro(para);
        if (j == null || yo == null) return;
        long ahora = reloj.getAsLong();
        int tono = Config.SERVIDOR.entero(SEGUNDOS_TONO);
        int queda = (int) Math.max(0, tono - (ahora - l.creada) / 1000L);
        String nombre = nombrePara(s, l, para);
        int presupuesto = presupuesto(l);
        List<EstadoLlamada.Persona> gente = new ArrayList<>();
        for (Llamada.Miembro m : l.miembros.values()) {
            // en una de grupo, de un admin en vanish no se sabe nada (salvo que llame él)
            if (l.esGrupo() && !m.id.equals(para) && !m.id.equals(l.quien) && !Agenda.seVeConectado(j, m.id)) continue;
            gente.add(new EstadoLlamada.Persona(m.id, m.nombre, m.estado, m.camara, m.silenciado, Voz.conectado(m.id)));
        }
        EstadoLlamada e = new EstadoLlamada(l.id, l.video, l.chat, nombre, l.quien,
                l.inicio < 0 ? -1 : (int) Math.min(Integer.MAX_VALUE, ahora - l.inicio), queda, Voz.disponible(), presupuesto, gente);
        MovilRed.enviar(j, APP.id(), "estado", e::escribir);
    }

    /** Se acabó (o no empezó) para ese jugador: por qué, y con quién era. */
    private static void fin(MinecraftServer s, UUID para, int motivo, String nombre) {
        ServerPlayer j = Agenda.conectado(para);
        if (j == null) return;
        MovilRed.enviar(j, APP.id(), "fin", b -> {
            b.writeVarInt(motivo);
            b.writeUtf(nombre);
        });
    }

    /**
     * Lo que cada uno de los de dentro necesita para dibujar a los demás sin vídeo: si hablan y, de los que tienen la
     * cámara de delante, el giro de la cabeza, lo que llevan puesto en ella y el color de su cielo.
     */
    private static void enviarCaras(MinecraftServer s, Llamada l, long ahora) {
        List<Llamada.Miembro> dentro = l.dentro();
        if (dentro.size() < 2) return;
        List<Cara> caras = new ArrayList<>();
        for (Llamada.Miembro m : dentro) {
            ServerPlayer p = Agenda.conectado(m.id);
            if (p == null) continue;
            boolean delante = m.camara == Llamada.CAM_DELANTERA;
            caras.add(new Cara(m.id, delante ? Mth.wrapDegrees(p.getYHeadRot() - p.yBodyRot) : 0F, delante ? p.getXRot() : 0F,
                    Voz.habla(m.id, ahora) && !m.silenciado, delante ? casco(p) : ItemStack.EMPTY, delante ? cielo(p) : 0));
        }
        for (Llamada.Miembro para : dentro) {
            ServerPlayer j = Agenda.conectado(para.id);
            if (j != null) MovilRed.enviar(j, APP.id(), "caras", b -> b.writeCollection(caras, (x, c) -> c.escribir(x)));
        }
    }

    /** Lo que lleva en la cabeza, sin sus datos (que pueden ser enormes): de una cabeza de jugador, solo de quién es. */
    private static ItemStack casco(ServerPlayer p) {
        ItemStack puesto = p.getItemBySlot(EquipmentSlot.HEAD);
        if (puesto.isEmpty()) return ItemStack.EMPTY;
        ItemStack c = new ItemStack(puesto.getItem());
        CompoundTag tag = puesto.getTag();
        if (puesto.is(Items.PLAYER_HEAD) && tag != null && tag.contains("SkullOwner"))
            c.getOrCreateTag().put("SkullOwner", tag.get("SkullOwner").copy());
        return c;
    }

    /**
     * El color aproximado del cielo que tiene encima ese jugador: el de su bioma, según la hora y si llueve. De un admin
     * en vanish, uno neutro: no se sabe ni en qué dimensión ni en qué bioma está.
     */
    public static int cielo(ServerPlayer p) {
        if (Agenda.comoDesconectado.test(p.getUUID())) return CIELO_NEUTRO;
        Level l = p.level();
        if (l.dimension() == Level.NETHER) return 0xFF3A1410;
        if (l.dimension() == Level.END) return 0xFF181024;
        int base = l.getBiome(p.blockPosition()).value().getSkyColor();
        float luz = Mth.clamp(Mth.cos(l.getTimeOfDay(1.0F) * Mth.TWO_PI) * 2.0F + 0.5F, 0.0F, 1.0F);
        if (l.isRaining()) luz *= 0.6F;
        int noche = 0x0B1020;
        int r = Math.round(((base >> 16) & 0xFF) * luz + ((noche >> 16) & 0xFF) * (1 - luz));
        int g = Math.round(((base >> 8) & 0xFF) * luz + ((noche >> 8) & 0xFF) * (1 - luz));
        int bl = Math.round((base & 0xFF) * luz + (noche & 0xFF) * (1 - luz));
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    // ------------------------------------------------------------------ el historial

    /** Lo que se apunta en el historial de uno al salir de una llamada. */
    private static void historialDe(MinecraftServer s, Llamada l, Llamada.Miembro m, long ahora, boolean perdida) {
        // con quién: en una entre dos, el otro (aunque ya haya colgado); en una de grupo, nadie (se apunta el grupo)
        UUID otro = l.esGrupo() ? null : m.id.equals(l.quien) ? (l.llamadosIds.isEmpty() ? null : l.llamadosIds.get(0)) : l.quien;
        String nombre = nombrePara(s, l, m.id);
        if (m.estado == Llamada.SONANDO) {
            apuntar(s, m.id, l.esGrupo() ? null : l.quien, l.chat, nombre, PERDIDA, l.video, 0, ahora, perdida);
            if (perdida && !l.esGrupo()) escribirPerdida(s, l, m.id, ahora);
            return;
        }
        long desde = Math.max(m.entro, l.inicio);
        long ms = l.inicio < 0 || desde < 0 ? 0 : ahora - desde;
        apuntar(s, m.id, otro, l.chat, nombre, m.id.equals(l.quien) ? HECHA : RECIBIDA, l.video, ms, ahora, false);
    }

    /**
     * En el chat entre los dos queda «Llamada perdida», de parte de quien llamó (y a él le llega como un mensaje). Solo
     * si ese chat ya existía (si se abriera uno, quedaría abierta una vía para llamar a un admin en vanish) y si no hay
     * otra de hace menos de {@link #PERDIDA_EN_CHAT_MS} (contra el spam).
     */
    private static void escribirPerdida(MinecraftServer s, Llamada l, UUID quien, long ahora) {
        if (!Apps.activa(Chats.APP.id())) return;
        DatosChats d = DatosChats.de(s);
        Chat c = d.privado(l.quien, quien);
        if (c == null) return;
        Long antes = PERDIDA_EN_CHAT.get(c.id);
        if (antes != null && ahora - antes < PERDIDA_EN_CHAT_MS) return;
        PERDIDA_EN_CHAT.put(c.id, ahora);
        CompoundTag adjunto = new CompoundTag();
        adjunto.putString("tipo", "llamada");
        adjunto.putBoolean("video", l.video);
        Chats.escribir(s, c, l.quien, d.nombre(l.quien), l.video ? "Videollamada perdida" : "Llamada perdida", adjunto);
    }

    /**
     * Apunta una llamada en el historial de un jugador (la más nueva primero, como mucho {@link #HISTORIAL_MAX}).
     *
     * @param otro  con quién (en una de grupo, null)
     * @param chat  el chat de grupo, o -1
     * @param nueva si cuenta como perdida sin ver (el número sobre el icono)
     */
    static void apuntar(MinecraftServer s, UUID para, UUID otro, int chat, String nombre, int tipo, boolean video, long ms,
                        long cuando, boolean nueva) {
        DatosMovil d = DatosMovil.de(s);
        CompoundTag suyo = d.app(para, APP.id());
        ListTag h = suyo.getList("h", Tag.TAG_COMPOUND);
        CompoundTag e = new CompoundTag();
        if (otro != null) e.putUUID("o", otro);
        e.putInt("g", chat);
        e.putString("n", nombre);
        e.putByte("t", (byte) tipo);
        e.putBoolean("v", video);
        e.putLong("c", cuando);
        e.putLong("d", Math.max(0, ms));
        h.add(0, e);
        while (h.size() > HISTORIAL_MAX) h.remove(h.size() - 1);
        suyo.put("h", h);
        if (nueva) suyo.putInt("sin_ver", Math.min(99, suyo.getInt("sin_ver") + 1));
        d.cambiado();
        enviarHistorial(s, para, reloj.getAsLong());
    }

    /**
     * Le manda a ese jugador su historial, pero como mucho una vez cada {@link #HISTORIAL_CADA_MS}: si ya se le mandó
     * hace menos, queda pendiente y se le manda en cuanto toque ({@link #enviarHistoriales}).
     */
    private static void enviarHistorial(MinecraftServer s, UUID para, long ahora) {
        Long antes = HISTORIAL_ENVIADO.get(para);
        if (antes != null && ahora - antes < HISTORIAL_CADA_MS && ahora >= antes) {
            HISTORIAL_PENDIENTE.add(para);
            return;
        }
        HISTORIAL_PENDIENTE.remove(para);
        ServerPlayer j = Agenda.conectado(para);
        if (j == null) return;
        HISTORIAL_ENVIADO.put(para, ahora);
        Movil.enviarDatos(j, APP.id());
    }

    /** Manda los historiales pendientes a los que ya les toca. Cada tic (y en las pruebas, a mano). */
    public static void enviarHistoriales(MinecraftServer s, long ahora) {
        for (UUID u : new ArrayList<>(HISTORIAL_PENDIENTE)) {
            Long antes = HISTORIAL_ENVIADO.get(u);
            if (antes == null || ahora - antes >= HISTORIAL_CADA_MS || ahora < antes) enviarHistorial(s, u, ahora);
        }
    }

    /** El historial de ese jugador (para las pruebas): la más nueva primero. */
    public static ListTag historial(MinecraftServer s, UUID quien) {
        return DatosMovil.de(s).app(quien, APP.id()).getList("h", Tag.TAG_COMPOUND);
    }

    /** Cuántas perdidas tiene sin ver. */
    public static int sinVer(MinecraftServer s, UUID quien) {
        return DatosMovil.de(s).app(quien, APP.id()).getInt("sin_ver");
    }

    /** Ha mirado el historial: las perdidas ya no cuentan como sin ver. */
    public static void visto(ServerPlayer j) {
        DatosMovil d = DatosMovil.de(j.server);
        CompoundTag suyo = d.app(j.getUUID(), APP.id());
        if (suyo.getInt("sin_ver") == 0) return;
        suyo.putInt("sin_ver", 0);
        d.cambiado();
        Movil.enviarDatos(j, APP.id());
    }
}
