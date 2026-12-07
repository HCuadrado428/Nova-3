package com.nova3.movil.chats;

import com.nova3.config.Config;
import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import com.nova3.movil.Movil;
import com.nova3.movil.red.MovilRed;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

/**
 * Los chats del móvil: entre dos personas y de grupo. Todo se guarda y se decide en el servidor ({@link DatosChats});
 * el cliente solo pide cosas, y aquí se comprueba cada vez que quien pide está en el chat y que lo que manda vale.
 *
 * <p>Lo que puede pedir un cliente (app {@code chats}): {@code abrir} un chat con alguien, crear un {@code grupo},
 * {@code enviar} un mensaje, una {@code pagina} de mensajes, marcar como {@code leido}, {@code salir} de un grupo,
 * {@code anadir} o {@code quitar} gente (solo quien lo creó), ver los {@code miembros} y la {@code agenda}.
 *
 * <p>Lo que recibe: al entrar, la {@code lista} de sus chats con el último mensaje de cada uno (nunca los mensajes);
 * después, cada {@code chat} que cambia, los {@code mensajes} por páginas cuando los pide, cada {@code mensaje} nuevo,
 * y {@code fuera} cuando deja de estar en un chat.
 */
public final class Chats {

    private Chats() {}

    public static final AppMovil APP = Apps.registrar(new AppMovil("chats", 1));

    /** Cuántos mensajes van en cada página. */
    public static final int POR_PAGINA = 25;
    /** Lo más que mide el nombre de un grupo. */
    public static final int MAX_NOMBRE_GRUPO = 24;
    /** Cuántas letras del último mensaje van en el resumen de un chat. */
    public static final int RESUMEN_TEXTO = 40;
    /** Cuántos chats van como mucho en cada paquete de la lista. */
    public static final int CHATS_POR_PAQUETE = 40;

    // las opciones de la configuración
    public static final String LARGO = "movil.chats.mensaje_largo", HISTORIAL = "movil.chats.mensajes_por_chat",
            GENTE = "movil.chats.gente_por_grupo", GRUPOS = "movil.chats.grupos_por_jugador";
    /** Lo más largo que puede ser un mensaje con la configuración al máximo: de ahí no pasa lo que se lee de la red. */
    private static final int LARGO_MAXIMO = 1000;

    /**
     * El enganche para otros sistemas: «¿puede {@code quien} abrir un chat NUEVO con {@code aQuien}?». Por defecto,
     * sí. Los admins lo usarán para el vanish: nadie abre chat con alguien en vanish (ni lo mete en un grupo), él sí
     * puede, y los chats que ya existían siguen funcionando porque esto solo se pregunta al crear.
     * Quien lo cambie debe encadenar con el que hubiera: {@code Chats.permisoAbrir = Chats.permisoAbrir.and(...)}.
     */
    public static BiPredicate<ServerPlayer, UUID> permisoAbrir = (quien, aQuien) -> true;

    /**
     * El enganche para otros sistemas: «¿puede {@code quien} escribir ahora en los chats?». Por defecto, sí. Los admins
     * lo usan para silenciar. Se pregunta en {@link #enviarCon}, por donde pasa todo lo que se escribe (texto, fotos...).
     * Quien lo cambie debe encadenar con el que hubiera: {@code Chats.puedeEscribir = Chats.puedeEscribir.and(...)}.
     */
    public static java.util.function.Predicate<ServerPlayer> puedeEscribir = quien -> true;

    /**
     * El enganche para otros sistemas: «alguien ha dejado de estar en ese grupo» (ha salido, le han quitado o el grupo
     * se ha borrado al quedarse vacío). Se llama al momento, ya fuera. Lo usan las llamadas para sacarle de la del grupo.
     * Quien lo cambie debe encadenar con el que hubiera: {@code Chats.alSalirDeGrupo = Chats.alSalirDeGrupo.andThen(...)}.
     */
    public static BiConsumer<MinecraftServer, Integer> alSalirDeGrupo = (servidor, chat) -> {};

    public static void registrar() {
        Config.SERVIDOR.definirEntero(LARGO, 256, 16, LARGO_MAXIMO, "Chats: cuántas letras puede tener un mensaje como mucho.");
        Config.SERVIDOR.definirEntero(HISTORIAL, 500, 10, 5000, "Chats: cuántos mensajes se guardan en cada chat. Al pasar de ahí se van borrando los más viejos.");
        Config.SERVIDOR.definirEntero(GENTE, 16, 2, 64, "Chats: cuánta gente cabe en un grupo, contando a quien lo crea.");
        Config.SERVIDOR.definirEntero(GRUPOS, 20, 0, 100, "Chats: en cuántos grupos puede estar un jugador a la vez.");

        Movil.alEntrar(APP.id(), Chats::alEntrar);
        MovilRed.alRecibir(APP.id(), "agenda", (j, b) -> Agenda.enviarLista(j));
        MovilRed.alRecibir(APP.id(), "abrir", (j, b) -> abrirPrivado(j, b.readUUID()));
        MovilRed.alRecibir(APP.id(), "grupo", (j, b) -> {
            String nombre = b.readUtf(MAX_NOMBRE_GRUPO * 4);
            int n = b.readVarInt();
            // ni se intenta leer una lista absurda
            if (n < 0 || n > 64) return;
            List<UUID> gente = new ArrayList<>();
            for (int i = 0; i < n; i++) gente.add(b.readUUID());
            crearGrupo(j, nombre, gente);
        });
        MovilRed.alRecibir(APP.id(), "enviar", (j, b) -> enviar(j, b.readVarInt(), b.readUtf(LARGO_MAXIMO * 2)));
        MovilRed.alRecibir(APP.id(), "pagina", (j, b) -> enviarPagina(j, b.readVarInt(), b.readLong()));
        MovilRed.alRecibir(APP.id(), "leido", (j, b) -> marcarLeido(j, b.readVarInt()));
        MovilRed.alRecibir(APP.id(), "salir", (j, b) -> salir(j, b.readVarInt()));
        MovilRed.alRecibir(APP.id(), "anadir", (j, b) -> anadir(j, b.readVarInt(), b.readUUID()));
        MovilRed.alRecibir(APP.id(), "quitar", (j, b) -> quitar(j, b.readVarInt(), b.readUUID()));
        MovilRed.alRecibir(APP.id(), "miembros", (j, b) -> enviarMiembros(j, b.readVarInt()));
    }

    // ------------------------------------------------------------------ las reglas

    /**
     * La única regla de «¿puede A abrir un chat NUEVO con B?» (o meterlo en un grupo). Hoy: que los dos lleven móvil
     * (B, si no está conectado, que lo llevara al salir) y lo que diga {@link #permisoAbrir}.
     */
    public static boolean puedeAbrirChat(ServerPlayer a, UUID b) {
        if (b == null || a.getUUID().equals(b)) return false;
        if (!Movil.tieneMovil(a) || !Agenda.conMovil(a.server, b)) return false;
        return permisoAbrir.test(a, b);
    }

    /** El chat con ese número si ese jugador está en él; si no, null (exista o no: desde fuera no se nota la diferencia). */
    private static Chat suyo(ServerPlayer j, int chat) {
        Chat c = DatosChats.de(j.server).chat(chat);
        return c != null && c.es(j.getUUID()) ? c : null;
    }

    /** Si en ese chat se puede escribir: en uno entre dos, solo mientras el otro lleve móvil. */
    private static boolean sePuedeEscribir(MinecraftServer servidor, Chat c, UUID quien) {
        if (c.grupo) return true;
        UUID otro = c.otro(quien);
        return otro != null && Agenda.conMovil(servidor, otro);
    }

    /** Un chat vacío entre dos solo lo ve quien lo abrió, hasta que alguien escribe. */
    private static boolean loVe(Chat c, UUID quien) {
        return c.grupo || !c.mensajes.isEmpty() || quien.equals(c.creador);
    }

    /** El texto como se guarda: sin caracteres de control ni «§» (las reglas del chat del juego) y sin espacios a los lados. */
    public static String limpiar(String texto) {
        return texto == null ? "" : SharedConstants.filterText(texto).trim();
    }

    // ------------------------------------------------------------------ lo que se manda

    /** Lo que ese jugador ve de ese chat en su lista. */
    public static Resumen resumen(MinecraftServer servidor, Chat c, UUID para) {
        DatosChats d = DatosChats.de(servidor);
        UUID otro = c.otro(para);
        String nombre = c.grupo ? c.nombre : otro == null ? "?" : d.nombre(otro);
        UUID quien = c.grupo ? (c.creador == null ? para : c.creador) : (otro == null ? para : otro);
        Mensaje u = c.ultimo();
        String texto = u == null ? "" : u.texto().length() > RESUMEN_TEXTO ? u.texto().substring(0, RESUMEN_TEXTO) + "…" : u.texto();
        return new Resumen(c.id, c.grupo, nombre, quien, c.miembros.size(), sePuedeEscribir(servidor, c, para), c.sinLeer(para),
                u == null ? c.creado : u.cuando(), u == null ? null : u.autor(), u == null ? "" : u.nombre(), texto,
                u == null ? "" : tipoEnResumen(u));
    }

    /** Lo que lleva pegado un mensaje, como sale en la lista de chats: una foto que dura algo es un vídeo ({@code "video"}). */
    private static String tipoEnResumen(Mensaje m) {
        String tipo = m.tipoAdjunto();
        return tipo.equals("foto") && m.adjunto().getInt("duracion") > 0 ? "video" : tipo;
    }

    private static void enviarResumen(ServerPlayer j, Chat c, String tipo) {
        Resumen r = resumen(j.server, c, j.getUUID());
        MovilRed.enviar(j, APP.id(), tipo, r::escribir);
    }

    /** Manda el resumen del chat a toda su gente que esté conectada (y lo vea). */
    private static void avisarATodos(Chat c) {
        for (UUID m : c.miembros.keySet()) {
            ServerPlayer j = Agenda.conectado(m);
            if (j != null && loVe(c, m)) enviarResumen(j, c, "chat");
        }
    }

    /** Al entrar: los límites del servidor y la lista de chats con su último mensaje. Los mensajes no: se piden al abrir. */
    public static void alEntrar(ServerPlayer j) {
        List<Resumen> todos = new ArrayList<>();
        for (Chat c : DatosChats.de(j.server).de(j.getUUID()))
            if (loVe(c, j.getUUID())) todos.add(resumen(j.server, c, j.getUUID()));
        int largo = Config.SERVIDOR.entero(LARGO), gente = Config.SERVIDOR.entero(GENTE);
        for (int i = 0; i == 0 || i < todos.size(); i += CHATS_POR_PAQUETE) {
            boolean primera = i == 0;
            List<Resumen> trozo = todos.subList(i, Math.min(todos.size(), i + CHATS_POR_PAQUETE));
            MovilRed.enviar(j, APP.id(), "lista", b -> {
                b.writeBoolean(primera);
                b.writeVarInt(largo);
                b.writeVarInt(gente);
                b.writeCollection(trozo, (x, r) -> r.escribir(x));
            });
        }
    }

    /** Alguien ha cogido o soltado el móvil: sus chats entre dos cambian de color para el otro. */
    static void alCambiarMovil(MinecraftServer servidor, UUID quien) {
        for (Chat c : DatosChats.de(servidor).de(quien)) {
            if (c.grupo) continue;
            UUID otro = c.otro(quien);
            ServerPlayer j = otro == null ? null : Agenda.conectado(otro);
            if (j != null && loVe(c, otro)) enviarResumen(j, c, "chat");
        }
    }

    // ------------------------------------------------------------------ lo que se puede pedir

    /**
     * Abre el chat entre ese jugador y otra persona: si ya existía, ese (aunque hoy no se pudiera crear); si no, se
     * crea si {@link #puedeAbrirChat} lo permite.
     *
     * @return el chat, o null si no existía y no se puede crear
     */
    public static Chat abrirPrivado(ServerPlayer a, UUID b) {
        DatosChats d = DatosChats.de(a.server);
        Chat c = d.privado(a.getUUID(), b);
        if (c == null) {
            if (!puedeAbrirChat(a, b)) return null;
            c = d.nuevoPrivado(a.getUUID(), b);
            d.cambiado();
        }
        enviarResumen(a, c, "abierto");
        return c;
    }

    /**
     * Crea un grupo. De la gente que se pide, entra quien se pueda meter ({@link #puedeAbrirChat} y que no esté ya
     * en demasiados grupos); a los demás se les salta. Hace falta que entre al menos una persona más.
     *
     * @return el grupo, o null si no se ha creado
     */
    public static Chat crearGrupo(ServerPlayer a, String nombre, List<UUID> gente) {
        DatosChats d = DatosChats.de(a.server);
        String limpio = limpiar(nombre);
        if (limpio.isEmpty() || limpio.length() > MAX_NOMBRE_GRUPO) return null;
        // el nombre del grupo lo ven los demás: un silenciado no crea grupos
        if (!puedeEscribir.test(a)) return null;
        int maxGrupos = Config.SERVIDOR.entero(GRUPOS);
        if (!Movil.tieneMovil(a) || d.grupos(a.getUUID()) >= maxGrupos) return null;
        Set<UUID> pedidos = new LinkedHashSet<>(gente);
        pedidos.remove(a.getUUID());
        if (pedidos.size() + 1 > Config.SERVIDOR.entero(GENTE)) return null;
        List<UUID> validos = new ArrayList<>();
        for (UUID quien : pedidos)
            if (puedeAbrirChat(a, quien) && d.grupos(quien) < maxGrupos) validos.add(quien);
        if (validos.isEmpty()) return null;

        Chat c = d.nuevoGrupo(limpio, a.getUUID());
        for (UUID quien : validos) d.meter(c, quien);
        d.cambiado();
        enviarResumen(a, c, "abierto");
        for (UUID quien : validos) {
            ServerPlayer j = Agenda.conectado(quien);
            if (j != null) enviarResumen(j, c, "chat");
        }
        return c;
    }

    /** Ese jugador escribe en un chat suyo. @return si el mensaje ha entrado */
    public static boolean enviar(ServerPlayer a, int chat, String texto) {
        return enviarCon(a, chat, texto, null) != null;
    }

    /**
     * Ese jugador manda a un chat suyo un mensaje con algo pegado (una foto...), con las mismas reglas que un mensaje
     * de texto: estar en el chat, llevar el móvil, que en el chat se pueda escribir (no en gris) y el tope de mensajes
     * por segundo, y que la app Chats esté activa. Con adjunto, el texto puede ir vacío. Quien lo llama ya ha comprobado que el adjunto es suyo.
     *
     * @return el mensaje, o null si no ha entrado
     */
    public static Mensaje enviarCon(ServerPlayer a, int chat, String texto, CompoundTag adjunto) {
        // si la app Chats está apagada, nadie escribe en los chats (tampoco desde otra app, como la galería)
        if (!Apps.activa(APP.id())) return null;
        Chat c = suyo(a, chat);
        if (c == null || !Movil.tieneMovil(a) || !sePuedeEscribir(a.server, c, a.getUUID())) return null;
        if (!puedeEscribir.test(a)) return null;
        String limpio = limpiar(texto);
        if ((limpio.isEmpty() && adjunto == null) || limpio.length() > Config.SERVIDOR.entero(LARGO)) return null;
        if (!dentroDelTope(a)) return null;
        return escribir(a.server, c, a.getUUID(), a.getGameProfile().getName(), limpio, adjunto);
    }

    /**
     * Quita de esos chats la foto (o el vídeo) con ese id: los mensajes que solo la llevaban a ella se van, y los que
     * además tenían texto se quedan con el texto. A la gente de esos chats que está conectada le llega la lista al día y,
     * para el chat que tenga abierto, cada mensaje quitado ({@code quitado}: chat y número) o cambiado ({@code mensaje},
     * sin avisar). Es para cuando un admin la borra; no comprueba permisos.
     *
     * @return cuántos mensajes se han cambiado o quitado
     */
    public static int quitarFoto(MinecraftServer servidor, java.util.Collection<Integer> chats, String id) {
        DatosChats d = DatosChats.de(servidor);
        int cuantos = 0;
        for (int n : chats) {
            Chat c = d.chat(n);
            if (c == null) continue;
            List<Long> quitados = new ArrayList<>();
            List<Mensaje> cambiados = new ArrayList<>();
            for (java.util.ListIterator<Mensaje> it = c.mensajes.listIterator(); it.hasNext(); ) {
                Mensaje m = it.next();
                if (!"foto".equals(m.tipoAdjunto()) || !id.equals(m.adjunto().getString("id"))) continue;
                if (m.texto().isEmpty()) {
                    it.remove();
                    quitados.add(m.n());
                } else {
                    Mensaje sin = new Mensaje(m.n(), m.autor(), m.nombre(), m.texto(), m.cuando(), null, m.otros());
                    it.set(sin);
                    cambiados.add(sin);
                }
            }
            if (quitados.isEmpty() && cambiados.isEmpty()) continue;
            cuantos += quitados.size() + cambiados.size();
            avisarATodos(c);
            for (UUID quien : c.miembros.keySet()) {
                ServerPlayer j = Agenda.conectado(quien);
                // con el móvil retenido no le llega nada: al devolvérselo recibe la lista entera y vuelve a pedir las páginas
                if (j == null || !loVe(c, quien) || MovilRed.retenido.test(j)) continue;
                for (long q : quitados)
                    MovilRed.enviar(j, APP.id(), "quitado", b -> {
                        b.writeVarInt(c.id);
                        b.writeLong(q);
                    });
                for (Mensaje m : cambiados)
                    MovilRed.enviar(j, APP.id(), "mensaje", b -> {
                        b.writeVarInt(c.id);
                        m.escribir(b);
                        b.writeBoolean(false);
                    });
            }
        }
        if (cuantos > 0) d.cambiado();
        return cuantos;
    }

    /** Cuántos mensajes por segundo se le aceptan a un jugador: cada uno suena y avisa a todos los del chat. */
    public static final int MENSAJES_POR_SEGUNDO = 5;
    /** Por jugador: en qué segundo del servidor escribió por última vez y cuántos mensajes lleva en él. */
    private static final Map<UUID, long[]> ESCRITOS = new HashMap<>();

    /** Pone a cero los topes de mensajes por segundo (para las pruebas, que escriben muchos seguidos). */
    public static void reiniciarTopes() {
        ESCRITOS.clear();
    }

    private static boolean dentroDelTope(ServerPlayer a) {
        long segundo = a.server.getTickCount() / 20;
        long[] suyo = ESCRITOS.computeIfAbsent(a.getUUID(), u -> new long[2]);
        if (suyo[0] != segundo) {
            suyo[0] = segundo;
            suyo[1] = 0;
        }
        return ++suyo[1] <= MENSAJES_POR_SEGUNDO;
    }

    /**
     * Apunta un mensaje en un chat y lo reparte a quien esté conectado. Es la puerta de dentro: no comprueba permisos
     * (eso lo hace {@link #enviar}), así que no se le pasa nada que venga de un cliente sin mirarlo antes.
     *
     * @return el mensaje, o null si el texto se queda vacío al limpiarlo
     */
    public static Mensaje escribir(MinecraftServer servidor, Chat c, UUID autor, String nombreAutor, String texto, CompoundTag adjunto) {
        String limpio = limpiar(texto);
        if (limpio.isEmpty() && adjunto == null) return null;
        DatosChats d = DatosChats.de(servidor);
        Mensaje m = c.anotar(autor, nombreAutor, limpio, System.currentTimeMillis(), adjunto, Config.SERVIDOR.entero(HISTORIAL));
        d.cambiado();
        for (UUID quien : c.miembros.keySet()) {
            ServerPlayer j = Agenda.conectado(quien);
            // con el móvil retenido no le llega nada: queda guardado y lo recibe al devolvérselo (Movil.sincronizar)
            if (j == null || MovilRed.retenido.test(j)) continue;
            enviarResumen(j, c, "chat");
            // solo se avisa (sonido y cartel) a los demás, y solo si llevan el móvil encima
            boolean avisar = !quien.equals(autor) && Movil.tieneMovil(j);
            MovilRed.enviar(j, APP.id(), "mensaje", b -> {
                b.writeVarInt(c.id);
                m.escribir(b);
                b.writeBoolean(avisar);
            });
        }
        return m;
    }

    /** Manda a ese jugador una página de un chat suyo: los {@link #POR_PAGINA} mensajes anteriores a {@code antesDe}. */
    public static boolean enviarPagina(ServerPlayer a, int chat, long antesDe) {
        Chat c = suyo(a, chat);
        if (c == null || !loVe(c, a.getUUID())) return false;
        List<Mensaje> pagina = c.pagina(antesDe, POR_PAGINA);
        boolean hayMas = !pagina.isEmpty() && c.hayAntes(pagina.get(0).n());
        MovilRed.enviar(a, APP.id(), "mensajes", b -> {
            b.writeVarInt(c.id);
            b.writeBoolean(hayMas);
            b.writeCollection(pagina, (x, m) -> m.escribir(x));
        });
        return true;
    }

    /** Una página de un chat leída desde fuera: los mensajes (del más viejo al más nuevo) y si hay más antiguos. */
    public record Lectura(List<Mensaje> mensajes, boolean hayMas) {}

    /**
     * La puerta de lectura para moderar: una página de cualquier chat (los {@link #POR_PAGINA} mensajes anteriores a
     * {@code antesDe}) sin ser de él, sin pasar por las reglas de miembro y sin que nadie del chat se entere (no cambia
     * lo leído de nadie ni manda nada). No comprueba quién lo pide: eso es cosa de quien llama. Por eso pide
     * {@code apuntar}, que se ejecuta siempre antes de devolver nada: una lectura sin registro no se puede hacer.
     *
     * @return la página (vacía si el chat no existe)
     */
    public static Lectura leerSinSerMiembro(MinecraftServer servidor, int chat, long antesDe, Runnable apuntar) {
        if (apuntar == null) throw new IllegalArgumentException("una lectura de moderación tiene que quedar apuntada");
        apuntar.run();
        Chat c = DatosChats.de(servidor).chat(chat);
        if (c == null) return new Lectura(List.of(), false);
        List<Mensaje> pagina = c.pagina(antesDe, POR_PAGINA);
        return new Lectura(pagina, !pagina.isEmpty() && c.hayAntes(pagina.get(0).n()));
    }

    /** Ese jugador ha visto todo lo que hay en un chat suyo. */
    public static boolean marcarLeido(ServerPlayer a, int chat) {
        Chat c = suyo(a, chat);
        if (c == null || !loVe(c, a.getUUID())) return false;
        long ultimo = c.siguiente - 1;
        if (c.miembros.get(a.getUUID()) != ultimo) {
            c.miembros.put(a.getUUID(), ultimo);
            DatosChats.de(a.server).cambiado();
        }
        enviarResumen(a, c, "chat");
        return true;
    }

    /** Manda a ese jugador la gente de un chat suyo (y quién lo creó). */
    public static boolean enviarMiembros(ServerPlayer a, int chat) {
        Chat c = suyo(a, chat);
        if (c == null || !loVe(c, a.getUUID())) return false;
        DatosChats d = DatosChats.de(a.server);
        List<Contacto> gente = new ArrayList<>();
        for (UUID m : c.miembros.keySet())
            gente.add(new Contacto(m, d.nombre(m), Agenda.seVeConectado(a, m), Agenda.conMovil(a.server, m)));
        UUID creador = c.creador == null ? a.getUUID() : c.creador;
        MovilRed.enviar(a, APP.id(), "miembros", b -> {
            b.writeVarInt(c.id);
            b.writeUUID(creador);
            b.writeCollection(gente, (x, p) -> p.escribir(x));
        });
        return true;
    }

    private static void decirFuera(UUID quien, int chat) {
        ServerPlayer j = Agenda.conectado(quien);
        if (j != null) MovilRed.enviar(j, APP.id(), "fuera", (FriendlyByteBuf b) -> b.writeVarInt(chat));
    }

    /** Ese jugador se sale de un grupo. De un chat entre dos no se sale. */
    public static boolean salir(ServerPlayer a, int chat) {
        Chat c = suyo(a, chat);
        if (c == null || !c.grupo) return false;
        DatosChats d = DatosChats.de(a.server);
        d.sacar(c, a.getUUID());
        d.cambiado();
        decirFuera(a.getUUID(), c.id);
        avisarATodos(c);
        alSalirDeGrupo.accept(a.server, c.id);
        return true;
    }

    /** Quien creó el grupo mete a alguien más (si cabe y {@link #puedeAbrirChat} lo permite). */
    public static boolean anadir(ServerPlayer a, int chat, UUID quien) {
        Chat c = suyo(a, chat);
        if (c == null || !c.grupo || !a.getUUID().equals(c.creador) || c.es(quien)) return false;
        DatosChats d = DatosChats.de(a.server);
        if (c.miembros.size() >= Config.SERVIDOR.entero(GENTE) || d.grupos(quien) >= Config.SERVIDOR.entero(GRUPOS)) return false;
        if (!puedeAbrirChat(a, quien)) return false;
        d.meter(c, quien);
        d.cambiado();
        avisarATodos(c);
        return true;
    }

    /** Quien creó el grupo saca a alguien (a sí mismo no: para eso está {@link #salir}). */
    public static boolean quitar(ServerPlayer a, int chat, UUID quien) {
        Chat c = suyo(a, chat);
        if (c == null || !c.grupo || !a.getUUID().equals(c.creador) || a.getUUID().equals(quien) || !c.es(quien)) return false;
        DatosChats d = DatosChats.de(a.server);
        d.sacar(c, quien);
        d.cambiado();
        decirFuera(quien, c.id);
        avisarATodos(c);
        alSalirDeGrupo.accept(a.server, c.id);
        return true;
    }
}
