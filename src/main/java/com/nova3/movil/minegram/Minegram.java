package com.nova3.movil.minegram;

import com.nova3.Nova3;
import com.nova3.config.Config;
import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.fotos.DatosFotos;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.fotos.Hilos;
import com.nova3.movil.red.MovilRed;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.SharedConstants;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;

/**
 * Minegram, la red social del servidor: publicar fotos (y vídeos) de tu galería con un pie, el inicio («Siguiendo» y «Todo»),
 * me gusta, comentarios, perfiles, seguir, buscar y avisos. Todo se decide aquí; el cliente solo pide y enseña.
 *
 * <p><b>Lo que puede pedir un cliente</b> (app {@code minegram}): {@code hola} (al abrir la app: crea su perfil),
 * {@code inicio}, {@code publicar}, {@code borrar}, {@code megusta}, {@code comentarios}, {@code comentar},
 * {@code borrar_comentario}, {@code ver}, {@code perfil}, {@code perfil_pagina}, {@code seguir}, {@code bio},
 * {@code buscar}, {@code avisos}, {@code vistos}, y las fotos ({@code foto_mini}, {@code foto_entera} y {@code foto_video}, que
 * contestan {@link Fotos} y {@link com.nova3.movil.fotos.Videos} como siempre). Todo va por páginas y con contadores: nunca listas enteras.
 *
 * <p><b>Las fotos publicadas son públicas.</b> Mientras una foto está publicada, cualquiera con móvil la puede bajar
 * ({@link Fotos#verTambien}); al borrar la publicación vuelve a ser privada, y al borrar la foto de la galería se
 * borran sus publicaciones ({@link Fotos#alBorrar}).
 *
 * <p><b>Avisos sin inundar.</b> Se agrupan (mientras no se han visto, lo mismo de la misma publicación va junto: «a Ana
 * y 3 más les gusta tu foto»), hay como mucho {@link #MAX_AVISOS} por persona, quitar y volver a dar me gusta (o
 * seguir) no avisa otra vez, y el cartel con sonido sale como mucho cada {@link #MS_ENTRE_CARTELES} ms.
 *
 * <p><b>Vanish.</b> Como en la agenda, un admin en vanish es, para quien no puede verle, uno más que no está
 * conectado: sale al buscar y se le puede seguir (ocultarle le delataría, porque a los desconectados sí se les ve).
 * Los avisos que provoca él (seguir, me gusta, comentar) se apuntan en la lista del otro, pero sin cartel ni sonido en
 * ese momento si el otro no puede verle ({@link Agenda#verConectado}). Lo que publique él es cosa suya.
 *
 * <p><b>Sin crecer sin fin.</b> Además de los topes por segundo, cada persona puede tener como mucho
 * {@link #COMENTARIOS_POR_PERSONA} comentarios en una misma publicación y escribir {@link #COMENTARIOS_AL_DIA} al día
 * (los dos en la configuración; la cuenta del día va en memoria y empieza de cero al reiniciar el servidor).
 *
 * <p><b>Moderación.</b> {@link #borrarPublicacion(MinecraftServer, long)}, {@link #moderarComentario} y
 * {@link #quienDaMeGusta}: la puerta para el panel de admins (no comprueban quién lo pide; dejan línea en el registro).
 */
public final class Minegram {

    private Minegram() {}

    public static final AppMovil APP = Apps.registrar(new AppMovil("minegram", 8));

    /** Lo más largo que puede ser el pie de foto, un comentario, la presentación y lo que se busca. */
    public static final int MAX_PIE = 200, MAX_COMENTARIO = 150, MAX_BIO = 80, MAX_BUSCAR = 16;
    /** Cuánto se manda en cada página. */
    public static final int POR_PAGINA_INICIO = 6, POR_PAGINA_PERFIL = 12, POR_PAGINA_COMENTARIOS = 15, POR_PAGINA_AVISOS = 15,
            POR_PAGINA_BUSQUEDA = 15;
    /** Cuántos avisos se guardan por persona, a cuánta gente puede seguir cada uno y lo que se copia de un comentario en su aviso. */
    public static final int MAX_AVISOS = 30, MAX_SIGUE = 1000, TEXTO_AVISO = 60;
    /** Hasta dónde se puede pedir en una búsqueda. */
    public static final int MAX_DESDE = 300;
    /** Cada cuánto, como mucho, sale el cartel (con sonido) de un aviso nuevo. */
    public static final long MS_ENTRE_CARTELES = 8_000L;
    /** Las dos pestañas del inicio. */
    public static final int SIGUIENDO = 0, TODO = 1;
    /** Los tipos de aviso. */
    public static final int AVISO_SEGUIR = 0, AVISO_MEGUSTA = 1, AVISO_COMENTARIO = 2;
    /** Por qué no se publica. */
    public static final String NO_HAY = "no_hay", YA = "ya", PIE = "pie", RAPIDO = "rapido", SILENCIO = "silencio";

    public static final String COMENTARIOS_POR_PUBLICACION = "movil.minegram.comentarios_por_publicacion",
            COMENTARIOS_POR_PERSONA = "movil.minegram.comentarios_por_persona", COMENTARIOS_AL_DIA = "movil.minegram.comentarios_al_dia";

    /**
     * Un tope de acciones por jugador: como mucho {@code maximo} en cada tramo de {@code tics} tics del servidor.
     * Se cuenta solo lo que llega a hacer algo (pedir lo que ya está hecho no gasta).
     */
    public static final class Tope {
        private final int maximo, tics;
        private final Map<UUID, long[]> cuentas = new HashMap<>();

        public Tope(int maximo, int tics) {
            this.maximo = maximo;
            this.tics = tics;
        }

        boolean pasa(ServerPlayer j) {
            long tramo = j.server.getTickCount() / tics;
            long[] suyo = cuentas.computeIfAbsent(j.getUUID(), u -> new long[]{-1, 0});
            if (suyo[0] != tramo) {
                suyo[0] = tramo;
                suyo[1] = 0;
            }
            return ++suyo[1] <= maximo;
        }

        void reiniciar() {
            cuentas.clear();
        }
    }

    /** Publicar: una cada 5 segundos. Comentar: 3 por segundo. Me gusta: 6 por segundo. Seguir: 4 por segundo. */
    public static final Tope PUBLICAR = new Tope(1, 100), COMENTAR = new Tope(3, 20), MEGUSTA = new Tope(6, 20), SEGUIR = new Tope(4, 20);

    /** Donde se escribe el archivo (un hilo propio). Solo se cambia en las pruebas. */
    public static Executor disco = Hilos.grupo("Nova3-Minegram-Disco", 1);
    /** La hora de verdad (ms). Solo se cambia en las pruebas. */
    public static LongSupplier ahora = System::currentTimeMillis;
    /** Cuándo salió el último cartel de cada uno. */
    private static final Map<UUID, Long> ULTIMO_CARTEL = new HashMap<>();
    /** Cuántos comentarios ha escrito cada uno hoy: {día, cuántos}. */
    private static final Map<UUID, long[]> COMENTADOS_HOY = new HashMap<>();

    /**
     * El enganche para otros sistemas: «¿puede {@code quien} escribir texto ahora?» (comentar, el pie de una publicación,
     * su presentación). Por defecto, sí. Los admins lo usan para silenciar. Quien lo cambie debe encadenar con el que hubiera: {@code Minegram.puedeComentar = Minegram.puedeComentar.and(...)}.
     */
    public static java.util.function.Predicate<ServerPlayer> puedeComentar = quien -> true;

    public static void registrar() {
        Config.SERVIDOR.definirEntero(COMENTARIOS_POR_PUBLICACION, 500, 10, 5000,
                "Minegram: cuántos comentarios se guardan en cada publicación. Al pasar de ahí se van borrando los más viejos.");
        Config.SERVIDOR.definirEntero(COMENTARIOS_POR_PERSONA, 20, 1, 500,
                "Minegram: cuántos comentarios puede tener una misma persona en una publicación.");
        Config.SERVIDOR.definirEntero(COMENTARIOS_AL_DIA, 200, 1, 10000,
                "Minegram: cuántos comentarios puede escribir cada persona al día (se cuenta desde que arranca el servidor).");

        String app = APP.id();
        Movil.alEntrar(app, Minegram::alEntrar);
        MovilRed.alRecibir(app, "hola", (j, b) -> hola(j));
        MovilRed.alRecibir(app, "inicio", (j, b) -> enviarInicio(j, b.readVarInt(), b.readLong()));
        MovilRed.alRecibir(app, "publicar", (j, b) -> publicar(j, b.readUtf(Fotos.LARGO_ID), b.readUtf(MAX_PIE * 4)));
        MovilRed.alRecibir(app, "borrar", (j, b) -> borrar(j, b.readVarLong()));
        MovilRed.alRecibir(app, "megusta", (j, b) -> meGusta(j, b.readVarLong(), b.readBoolean()));
        MovilRed.alRecibir(app, "comentarios", (j, b) -> enviarComentarios(j, b.readVarLong(), b.readLong()));
        MovilRed.alRecibir(app, "comentar", (j, b) -> comentar(j, b.readVarLong(), b.readUtf(MAX_COMENTARIO * 4)));
        MovilRed.alRecibir(app, "borrar_comentario", (j, b) -> borrarComentario(j, b.readVarLong(), b.readVarLong()));
        MovilRed.alRecibir(app, "ver", (j, b) -> enviarPublicacion(j, b.readVarLong()));
        MovilRed.alRecibir(app, "perfil", (j, b) -> enviarPerfil(j, b.readUUID()));
        MovilRed.alRecibir(app, "perfil_pagina", (j, b) -> enviarPaginaPerfil(j, b.readUUID(), b.readLong()));
        MovilRed.alRecibir(app, "seguir", (j, b) -> seguir(j, b.readUUID(), b.readBoolean()));
        MovilRed.alRecibir(app, "bio", (j, b) -> ponerBio(j, b.readUtf(MAX_BIO * 4)));
        MovilRed.alRecibir(app, "buscar", (j, b) -> buscar(j, b.readUtf(MAX_BUSCAR * 4), b.readVarInt()));
        MovilRed.alRecibir(app, "avisos", (j, b) -> enviarAvisos(j, b.readLong()));
        MovilRed.alRecibir(app, "vistos", (j, b) -> vistos(j));
        // las fotos se piden por aquí si la galería y los chats están apagados; contesta Fotos (con su permiso)
        MovilRed.alRecibir(app, "foto_mini", (j, b) -> Fotos.pedir(j, b.readUtf(Fotos.LARGO_ID), false));
        MovilRed.alRecibir(app, "foto_entera", (j, b) -> Fotos.pedir(j, b.readUtf(Fotos.LARGO_ID), true));
        MovilRed.alRecibir(app, "foto_video", (j, b) -> com.nova3.movil.fotos.Videos.pedir(j, b.readUtf(Fotos.LARGO_ID)));

        // una foto publicada la puede bajar cualquiera (con móvil: eso ya lo mira la red), mientras siga publicada
        Fotos.verTambien = Fotos.verTambien.or((j, f) -> publica(j.server, f.id));
        Fotos.alBorrar(Minegram::alBorrarFoto);

        ServerLifecycleEvents.SERVER_STOPPING.register(DatosMinegram::volcarYa);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            DatosMinegram.cerrar();
            reiniciarTopes();
            ULTIMO_CARTEL.clear();
            COMENTADOS_HOY.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(s -> DatosMinegram.volcarSiToca(s, disco));
    }

    /** Pone a cero los topes por segundo (para las pruebas, que hacen muchas cosas en el mismo tic). */
    public static void reiniciarTopes() {
        PUBLICAR.reiniciar();
        COMENTAR.reiniciar();
        MEGUSTA.reiniciar();
        SEGUIR.reiniciar();
    }

    // ------------------------------------------------------------------ las reglas

    /** Si esa foto está publicada ahora (y Minegram está activo): entonces es pública. */
    public static boolean publica(MinecraftServer s, String foto) {
        return Apps.activa(APP.id()) && DatosMinegram.de(s).deFoto(foto) != null;
    }

    /** Un texto como se guarda: con las reglas del chat del juego (sin caracteres de control ni «§»), sin espacios a los lados. */
    public static String limpiar(String texto) {
        return texto == null ? "" : SharedConstants.filterText(texto).strip();
    }

    /** Si el texto tiene algo que se vea (no solo espacios ni caracteres invisibles). */
    public static boolean seVe(String texto) {
        return texto.codePoints().anyMatch(c -> !Character.isWhitespace(c) && !Character.isSpaceChar(c) && Character.isDefined(c)
                && Character.getType(c) != Character.FORMAT && Character.getType(c) != Character.CONTROL);
    }

    private static DatosMinegram.Perfil perfil(ServerPlayer j) {
        return DatosMinegram.de(j.server).perfil(j.getUUID(), j.getGameProfile().getName());
    }

    // ------------------------------------------------------------------ lo que se manda

    public static Info.Publicacion info(MinecraftServer s, DatosMinegram.Publicacion p, UUID para) {
        DatosFotos.Foto f = DatosFotos.de(s).foto(p.foto);
        int duracion = f == null ? 0 : f.duracion;
        return new Info.Publicacion(p.n, p.autor, DatosMinegram.de(s).nombre(p.autor), p.foto, p.ancho, p.alto, duracion, p.pie, p.cuando,
                p.megusta.size(), p.comentarios.size(), p.megusta.contains(para));
    }

    private static void mandarPublicacion(ServerPlayer j, DatosMinegram.Publicacion p) {
        Info.Publicacion i = info(j.server, p, j.getUUID());
        MovilRed.enviar(j, APP.id(), "publicacion", i::escribir);
    }

    private static void noHay(ServerPlayer j, long n) {
        MovilRed.enviar(j, APP.id(), "no_hay", b -> b.writeVarLong(n));
    }

    private static void enviarSinVer(ServerPlayer j, DatosMinegram.Perfil p) {
        int n = p.sinVer();
        MovilRed.enviar(j, APP.id(), "sin_ver", b -> {
            b.writeVarInt(n);
            b.writeBoolean(false);
        });
    }

    /** Al entrar al servidor: solo cuántos avisos tiene sin ver (si ya usa Minegram). */
    public static void alEntrar(ServerPlayer j) {
        DatosMinegram.Perfil p = DatosMinegram.de(j.server).perfil(j.getUUID());
        if (p != null) enviarSinVer(j, p);
    }

    /** Ha abierto la app: tiene perfil desde ya, y se le dicen sus avisos sin ver y los límites. */
    public static void hola(ServerPlayer j) {
        DatosMinegram.Perfil p = perfil(j);
        int sinVer = p.sinVer();
        MovilRed.enviar(j, APP.id(), "hola", b -> {
            b.writeVarInt(sinVer);
            b.writeVarInt(MAX_PIE);
            b.writeVarInt(MAX_COMENTARIO);
            b.writeVarInt(MAX_BIO);
        });
    }

    /** Una página del inicio: las anteriores a {@code antesDe}, de la más nueva a la más vieja. */
    public static boolean enviarInicio(ServerPlayer j, int pestana, long antesDe) {
        if (pestana != SIGUIENDO && pestana != TODO) return false;
        DatosMinegram d = DatosMinegram.de(j.server);
        List<DatosMinegram.Publicacion> l;
        if (pestana == TODO) l = d.paginaTodo(antesDe, POR_PAGINA_INICIO + 1);
        else {
            DatosMinegram.Perfil yo = d.perfil(j.getUUID());
            Set<UUID> autores = new LinkedHashSet<>();
            autores.add(j.getUUID());
            if (yo != null) autores.addAll(yo.sigue);
            l = d.paginaDe(autores, antesDe, POR_PAGINA_INICIO + 1);
        }
        boolean hayMas = l.size() > POR_PAGINA_INICIO;
        List<Info.Publicacion> pagina = new ArrayList<>();
        for (int i = 0; i < Math.min(l.size(), POR_PAGINA_INICIO); i++) pagina.add(info(j.server, l.get(i), j.getUUID()));
        boolean primera = antesDe == Long.MAX_VALUE;
        MovilRed.enviar(j, APP.id(), "inicio", b -> {
            b.writeVarInt(pestana);
            b.writeBoolean(primera);
            b.writeBoolean(hayMas);
            b.writeCollection(pagina, (x, p) -> p.escribir(x));
        });
        return true;
    }

    public static void enviarPublicacion(ServerPlayer j, long n) {
        DatosMinegram.Publicacion p = DatosMinegram.de(j.server).publicacion(n);
        if (p == null) noHay(j, n);
        else mandarPublicacion(j, p);
    }

    // ------------------------------------------------------------------ publicar y borrar

    private static void publicada(ServerPlayer j, String motivo, long n) {
        MovilRed.enviar(j, APP.id(), "publicada", b -> {
            b.writeUtf(motivo == null ? "" : motivo);
            b.writeVarLong(n);
        });
    }

    /**
     * Publica una foto de la galería de ese jugador con ese pie. Solo fotos suyas, cada foto una vez, el pie limpio y
     * de {@link #MAX_PIE} como mucho (puede ir vacío), y no más de una cada 5 segundos.
     *
     * @return null si se ha publicado, o el motivo
     */
    public static String publicar(ServerPlayer j, String foto, String pie) {
        DatosMinegram d = DatosMinegram.de(j.server);
        DatosFotos.Foto f = Fotos.idValido(foto) ? DatosFotos.de(j.server).foto(foto) : null;
        String limpio = limpiar(pie);
        String motivo = null;
        if (f == null || !f.dueno.equals(j.getUUID())) motivo = NO_HAY;
        else if (d.deFoto(foto) != null) motivo = YA;
        else if (limpio.length() > MAX_PIE) motivo = PIE;
        // silenciado: puede publicar la foto, pero sin pie
        else if (seVe(limpio) && !puedeComentar.test(j)) motivo = SILENCIO;
        else if (!PUBLICAR.pasa(j)) motivo = RAPIDO;
        if (motivo != null) {
            publicada(j, motivo, 0);
            return motivo;
        }
        perfil(j);
        DatosMinegram.Publicacion p = d.nueva(j.getUUID(), f.id, f.ancho, f.alto, seVe(limpio) ? limpio : "", ahora.getAsLong());
        Nova3.LOG.info("[Minegram] {} ha publicado la foto {} (publicación {})", j.getGameProfile().getName(), f.id, p.n);
        publicada(j, null, p.n);
        mandarPublicacion(j, p);
        return null;
    }

    /** El autor borra una publicación suya (la foto sigue en su galería, otra vez privada). @return si se ha borrado */
    public static boolean borrar(ServerPlayer j, long n) {
        DatosMinegram.Publicacion p = DatosMinegram.de(j.server).publicacion(n);
        if (p == null || !p.autor.equals(j.getUUID())) {
            noHay(j, n);
            return false;
        }
        quitar(j.server, p);
        return true;
    }

    /** Quita una publicación (y sus avisos) y se lo dice a su autor si está conectado. */
    private static void quitar(MinecraftServer s, DatosMinegram.Publicacion p) {
        DatosMinegram d = DatosMinegram.de(s);
        d.quitar(p);
        DatosMinegram.Perfil autor = d.perfil(p.autor);
        if (autor != null && autor.avisos.removeIf(a -> a.pub == p.n)) d.cambiado(autor);
        ServerPlayer j = Agenda.conectado(p.autor);
        if (j != null) {
            MovilRed.enviar(j, APP.id(), "borrada", b -> b.writeVarLong(p.n));
            if (autor != null) enviarSinVer(j, autor);
        }
    }

    /** Se ha borrado una foto de la galería: fuera su publicación. */
    static void alBorrarFoto(MinecraftServer s, String foto) {
        DatosMinegram.Publicacion p = DatosMinegram.de(s).deFoto(foto);
        if (p != null) quitar(s, p);
    }

    // ------------------------------------------------------------------ me gusta y comentarios

    /**
     * Da o quita el me gusta de ese jugador a una publicación. Pedir lo que ya está no hace nada; dar por primera vez
     * avisa al autor (quitar y volver a dar, no). Siempre se le contesta con cómo queda la publicación.
     *
     * @return si ha cambiado algo
     */
    public static boolean meGusta(ServerPlayer j, long n, boolean dar) {
        DatosMinegram d = DatosMinegram.de(j.server);
        DatosMinegram.Publicacion p = d.publicacion(n);
        if (p == null) {
            noHay(j, n);
            return false;
        }
        boolean cambia = dar != p.megusta.contains(j.getUUID()) && MEGUSTA.pasa(j);
        if (cambia) {
            perfil(j);
            if (dar) p.megusta.add(j.getUUID());
            else p.megusta.remove(j.getUUID());
            d.cambiado(p);
            if (dar && !p.autor.equals(j.getUUID()) && p.avisados.add(j.getUUID())) avisar(j.server, p.autor, AVISO_MEGUSTA, p.n, j, "");
        }
        mandarPublicacion(j, p);
        return cambia;
    }

    private static Info.Comentario info(DatosMinegram d, DatosMinegram.Publicacion p, DatosMinegram.Comentario c, UUID para) {
        return new Info.Comentario(c.n, c.autor, d.nombre(c.autor), c.texto, c.cuando, c.autor.equals(para) || p.autor.equals(para));
    }

    /** Si ese jugador puede escribir otro comentario hoy (sin contarlo). */
    private static boolean quedanHoy(ServerPlayer j) {
        long[] hoy = COMENTADOS_HOY.get(j.getUUID());
        long dia = Math.floorDiv(ahora.getAsLong(), 86_400_000L);
        return hoy == null || hoy[0] != dia || hoy[1] < Config.SERVIDOR.entero(COMENTARIOS_AL_DIA);
    }

    private static void contarHoy(ServerPlayer j) {
        long dia = Math.floorDiv(ahora.getAsLong(), 86_400_000L);
        long[] hoy = COMENTADOS_HOY.computeIfAbsent(j.getUUID(), u -> new long[]{dia, 0});
        if (hoy[0] != dia) {
            hoy[0] = dia;
            hoy[1] = 0;
        }
        hoy[1]++;
    }

    /** Cuántos comentarios tiene ese jugador en esa publicación. */
    private static int suyos(DatosMinegram.Publicacion p, UUID quien) {
        int n = 0;
        for (DatosMinegram.Comentario c : p.comentarios.values())
            if (c.autor.equals(quien)) n++;
        return n;
    }

    /**
     * Ese jugador comenta una publicación: texto limpio y visible, de {@link #MAX_COMENTARIO} como mucho, sin pasarse de
     * sus comentarios en esa publicación ({@link #COMENTARIOS_POR_PERSONA}), de los del día ({@link #COMENTARIOS_AL_DIA})
     * ni del tope por segundo.
     *
     * @return el comentario, o null si no ha entrado
     */
    public static DatosMinegram.Comentario comentar(ServerPlayer j, long n, String texto) {
        if (!puedeComentar.test(j)) return null;
        DatosMinegram d = DatosMinegram.de(j.server);
        DatosMinegram.Publicacion p = d.publicacion(n);
        if (p == null) {
            noHay(j, n);
            return null;
        }
        String limpio = limpiar(texto);
        if (!seVe(limpio) || limpio.length() > MAX_COMENTARIO) return null;
        if (suyos(p, j.getUUID()) >= Config.SERVIDOR.entero(COMENTARIOS_POR_PERSONA) || !quedanHoy(j) || !COMENTAR.pasa(j)) return null;
        contarHoy(j);
        perfil(j);
        DatosMinegram.Comentario c = d.comentar(p, j.getUUID(), limpio, ahora.getAsLong(), Config.SERVIDOR.entero(COMENTARIOS_POR_PUBLICACION));
        if (!p.autor.equals(j.getUUID()))
            avisar(j.server, p.autor, AVISO_COMENTARIO, p.n, j, limpio.length() > TEXTO_AVISO ? limpio.substring(0, TEXTO_AVISO) + "…" : limpio);
        Info.Comentario i = info(d, p, c, j.getUUID());
        MovilRed.enviar(j, APP.id(), "comentado", b -> {
            b.writeVarLong(p.n);
            i.escribir(b);
        });
        mandarPublicacion(j, p);
        return c;
    }

    /** Borra un comentario: quien lo escribió o el autor de la publicación. @return si se ha borrado */
    public static boolean borrarComentario(ServerPlayer j, long n, long cn) {
        DatosMinegram d = DatosMinegram.de(j.server);
        DatosMinegram.Publicacion p = d.publicacion(n);
        DatosMinegram.Comentario c = p == null ? null : p.comentarios.get(cn);
        if (c == null || !(c.autor.equals(j.getUUID()) || p.autor.equals(j.getUUID()))) return false;
        p.comentarios.remove(cn);
        d.cambiado(p);
        MovilRed.enviar(j, APP.id(), "comentario_borrado", b -> {
            b.writeVarLong(n);
            b.writeVarLong(cn);
        });
        mandarPublicacion(j, p);
        return true;
    }

    /** Una página de comentarios: los anteriores a {@code antesDe}, del más nuevo al más viejo. */
    public static boolean enviarComentarios(ServerPlayer j, long n, long antesDe) {
        DatosMinegram d = DatosMinegram.de(j.server);
        DatosMinegram.Publicacion p = d.publicacion(n);
        if (p == null) {
            noHay(j, n);
            return false;
        }
        List<Info.Comentario> l = new ArrayList<>();
        Iterator<DatosMinegram.Comentario> it = p.comentarios.headMap(antesDe, false).descendingMap().values().iterator();
        while (it.hasNext() && l.size() < POR_PAGINA_COMENTARIOS) l.add(info(d, p, it.next(), j.getUUID()));
        boolean hayMas = it.hasNext();
        boolean primera = antesDe == Long.MAX_VALUE;
        MovilRed.enviar(j, APP.id(), "comentarios", b -> {
            b.writeVarLong(n);
            b.writeBoolean(primera);
            b.writeBoolean(hayMas);
            b.writeCollection(l, (x, c) -> c.escribir(x));
        });
        return true;
    }

    // ------------------------------------------------------------------ perfiles y seguir

    private static Info.Perfil infoPerfil(ServerPlayer para, DatosMinegram d, DatosMinegram.Perfil p) {
        DatosMinegram.Perfil yo = d.perfil(para.getUUID());
        boolean loSigo = yo != null && yo.sigue.contains(p.id);
        return new Info.Perfil(p.id, p.nombre, p.bio, d.cuantas(p.id), d.seguidores(p.id), p.sigue.size(), loSigo,
                !para.getUUID().equals(p.id));
    }

    /** La cabecera del perfil de alguien (o {@code sin_perfil} si no usa Minegram). */
    public static boolean enviarPerfil(ServerPlayer j, UUID quien) {
        DatosMinegram d = DatosMinegram.de(j.server);
        DatosMinegram.Perfil p = d.perfil(quien);
        if (p == null) {
            MovilRed.enviar(j, APP.id(), "sin_perfil", b -> b.writeUUID(quien));
            return false;
        }
        Info.Perfil i = infoPerfil(j, d, p);
        MovilRed.enviar(j, APP.id(), "perfil", i::escribir);
        return true;
    }

    /** Una página de las publicaciones de alguien (para la cuadrícula de su perfil). */
    public static void enviarPaginaPerfil(ServerPlayer j, UUID quien, long antesDe) {
        DatosMinegram d = DatosMinegram.de(j.server);
        List<DatosMinegram.Publicacion> l = d.paginaDe(quien, antesDe, POR_PAGINA_PERFIL + 1);
        boolean hayMas = l.size() > POR_PAGINA_PERFIL;
        List<Info.Publicacion> pagina = new ArrayList<>();
        for (int i = 0; i < Math.min(l.size(), POR_PAGINA_PERFIL); i++) pagina.add(info(j.server, l.get(i), j.getUUID()));
        boolean primera = antesDe == Long.MAX_VALUE;
        MovilRed.enviar(j, APP.id(), "perfil_pagina", b -> {
            b.writeUUID(quien);
            b.writeBoolean(primera);
            b.writeBoolean(hayMas);
            b.writeCollection(pagina, (x, p) -> p.escribir(x));
        });
    }

    /**
     * Ese jugador empieza (o deja) de seguir a alguien. Para empezar: que tenga perfil, que no sea él mismo y que no
     * siga ya a demasiada gente (el vanish no cuenta: ocultarlo lo delataría). Dejar de seguir, siempre.
     *
     * @return si ha cambiado algo
     */
    public static boolean seguir(ServerPlayer j, UUID quien, boolean si) {
        DatosMinegram d = DatosMinegram.de(j.server);
        DatosMinegram.Perfil otro = d.perfil(quien);
        if (otro == null || quien.equals(j.getUUID())) return false;
        DatosMinegram.Perfil yo = perfil(j);
        boolean cambia;
        if (si) cambia = !yo.sigue.contains(quien) && yo.sigue.size() < MAX_SIGUE && SEGUIR.pasa(j) && d.seguir(yo, quien, true);
        else cambia = yo.sigue.contains(quien) && SEGUIR.pasa(j) && d.seguir(yo, quien, false);
        if (cambia && si && otro.seguidoresAvisados.add(j.getUUID())) avisar(j.server, quien, AVISO_SEGUIR, 0, j, "");
        enviarPerfil(j, quien);
        return cambia;
    }

    /** Cambia la presentación de su perfil (vacía, para quitarla). @return si ha entrado */
    public static boolean ponerBio(ServerPlayer j, String texto) {
        String limpio = limpiar(texto);
        if (limpio.length() > MAX_BIO) return false;
        // silenciado: puede quitarla, pero no escribir una nueva
        if (seVe(limpio) && !puedeComentar.test(j)) return false;
        DatosMinegram.Perfil yo = perfil(j);
        yo.bio = seVe(limpio) ? limpio : "";
        DatosMinegram.de(j.server).cambiado(yo);
        enviarPerfil(j, j.getUUID());
        return true;
    }

    /**
     * Busca gente con perfil cuyo nombre contenga ese texto (primero los que empiezan por él), conectados o no (también
     * quien está en vanish: ocultarlo lo delataría). Por páginas, desde la posición {@code desde}.
     *
     * @return la página que se ha mandado (vacía si lo pedido no vale)
     */
    public static List<Info.Persona> buscar(ServerPlayer j, String texto, int desde) {
        String q = limpiar(texto).toLowerCase(Locale.ROOT);
        if (q.isEmpty() || q.length() > MAX_BUSCAR || desde < 0 || desde > MAX_DESDE) return List.of();
        DatosMinegram d = DatosMinegram.de(j.server);
        List<DatosMinegram.Perfil> todos = new ArrayList<>();
        for (DatosMinegram.Perfil p : d.perfiles())
            if (p.nombre.toLowerCase(Locale.ROOT).contains(q)) todos.add(p);
        todos.sort(Comparator.comparing((DatosMinegram.Perfil p) -> !p.nombre.toLowerCase(Locale.ROOT).startsWith(q))
                .thenComparing(p -> p.nombre.toLowerCase(Locale.ROOT)));
        List<Info.Persona> pagina = new ArrayList<>();
        for (int i = desde; i < Math.min(todos.size(), desde + POR_PAGINA_BUSQUEDA); i++)
            pagina.add(new Info.Persona(todos.get(i).id, todos.get(i).nombre, d.cuantas(todos.get(i).id)));
        boolean hayMas = todos.size() > desde + POR_PAGINA_BUSQUEDA && desde + POR_PAGINA_BUSQUEDA <= MAX_DESDE;
        MovilRed.enviar(j, APP.id(), "busqueda", b -> {
            b.writeUtf(q, MAX_BUSCAR);
            b.writeVarInt(desde);
            b.writeBoolean(hayMas);
            b.writeCollection(pagina, (x, p) -> p.escribir(x));
        });
        return pagina;
    }

    // ------------------------------------------------------------------ avisos

    /**
     * Apunta un aviso para {@code destino}: si tiene uno sin ver del mismo tipo y de la misma publicación, se junta con
     * él; si no, uno nuevo (y si pasa de {@link #MAX_AVISOS}, se va el más viejo). Si está conectado con el móvil, se
     * le dice cuántos tiene sin ver, con cartel si hace rato del último y puede ver a quien lo provoca (el vanish).
     */
    static void avisar(MinecraftServer s, UUID destino, int tipo, long pub, ServerPlayer quien, String texto) {
        DatosMinegram d = DatosMinegram.de(s);
        DatosMinegram.Perfil per = d.perfil(destino);
        if (per == null) return;
        DatosMinegram.Aviso a = null;
        for (DatosMinegram.Aviso x : per.avisos)
            if (x.n > per.visto && x.tipo == tipo && x.pub == pub) a = x;
        UUID id = quien.getUUID();
        if (a != null) {
            per.avisos.remove(a);
            if (!a.quienes.remove(id)) a.total++;
        } else {
            a = new DatosMinegram.Aviso(0, tipo, pub);
            a.total = 1;
        }
        a.quienes.addFirst(id);
        while (a.quienes.size() > DatosMinegram.QUIENES) a.quienes.removeLast();
        a.n = per.siguiente++;
        a.cuando = ahora.getAsLong();
        a.texto = texto;
        per.avisos.addLast(a);
        while (per.avisos.size() > MAX_AVISOS) per.avisos.removeFirst();
        d.cambiado(per);

        ServerPlayer j = Agenda.conectado(destino);
        if (j == null || !Movil.tieneMovil(j) || MovilRed.retenido.test(j)) return;
        long ahoraMs = ahora.getAsLong();
        Long ultimo = ULTIMO_CARTEL.get(destino);
        // de alguien a quien no puede ver (vanish): apuntado, pero sin cartel ni sonido ahora
        boolean cartel = (ultimo == null || ahoraMs - ultimo >= MS_ENTRE_CARTELES) && Agenda.verConectado.test(j, id);
        if (cartel) ULTIMO_CARTEL.put(destino, ahoraMs);
        int sinVer = per.sinVer(), total = a.total;
        String nombre = d.nombre(id);
        MovilRed.enviar(j, APP.id(), "sin_ver", b -> {
            b.writeVarInt(sinVer);
            b.writeBoolean(cartel);
            if (cartel) {
                b.writeVarInt(tipo);
                b.writeUtf(nombre, Info.MAX_NOMBRE);
                b.writeVarInt(total);
                b.writeUtf(texto, TEXTO_AVISO + 1);
            }
        });
    }

    /** Una página de mis avisos: los anteriores a {@code antesDe}, del más nuevo al más viejo. */
    public static void enviarAvisos(ServerPlayer j, long antesDe) {
        DatosMinegram d = DatosMinegram.de(j.server);
        DatosMinegram.Perfil per = perfil(j);
        List<Info.Aviso> l = new ArrayList<>();
        boolean hayMas = false;
        Iterator<DatosMinegram.Aviso> it = per.avisos.descendingIterator();
        while (it.hasNext()) {
            DatosMinegram.Aviso a = it.next();
            if (a.n >= antesDe) continue;
            if (l.size() >= POR_PAGINA_AVISOS) {
                hayMas = true;
                break;
            }
            DatosMinegram.Publicacion p = a.pub == 0 ? null : d.publicacion(a.pub);
            UUID primero = a.quienes.isEmpty() ? new UUID(0, 0) : a.quienes.getFirst();
            String otro = a.quienes.size() > 1 ? d.nombre(a.quienes.get(1)) : "";
            l.add(new Info.Aviso(a.n, a.tipo, a.pub, p == null ? "" : p.foto, primero, d.nombre(primero), otro, a.total, a.texto, a.cuando,
                    a.n > per.visto));
        }
        boolean mas = hayMas, primera = antesDe == Long.MAX_VALUE;
        MovilRed.enviar(j, APP.id(), "avisos", b -> {
            b.writeBoolean(primera);
            b.writeBoolean(mas);
            b.writeCollection(l, (x, a) -> a.escribir(x));
        });
    }

    /** Ha visto sus avisos: ya no cuentan como nuevos (y lo que llegue después empieza un grupo nuevo). */
    public static void vistos(ServerPlayer j) {
        DatosMinegram.Perfil per = perfil(j);
        long ultimo = per.siguiente - 1;
        if (per.visto != ultimo) {
            per.visto = ultimo;
            DatosMinegram.de(j.server).cambiado(per);
        }
        enviarSinVer(j, per);
    }

    // ------------------------------------------------------------------ moderación (para el panel de admins)

    /** Borra una publicación de quien sea. No comprueba quién lo pide: eso es cosa de quien llama. @return si existía */
    public static boolean borrarPublicacion(MinecraftServer s, long n) {
        DatosMinegram.Publicacion p = DatosMinegram.de(s).publicacion(n);
        if (p == null) return false;
        quitar(s, p);
        Nova3.LOG.info("[Minegram] Borrada la publicación {} de {} (moderación)", n, p.autor);
        return true;
    }

    /** Borra un comentario de quien sea (moderación). No comprueba quién lo pide. @return si existía */
    public static boolean moderarComentario(MinecraftServer s, long n, long cn) {
        DatosMinegram d = DatosMinegram.de(s);
        DatosMinegram.Publicacion p = d.publicacion(n);
        DatosMinegram.Comentario c = p == null ? null : p.comentarios.remove(cn);
        if (c == null) return false;
        d.cambiado(p);
        Nova3.LOG.info("[Minegram] Borrado el comentario {} de {} en la publicación {} (moderación)", cn, c.autor, n);
        return true;
    }

    /** Quién ha dado me gusta a una publicación (vacío si no existe). */
    public static List<UUID> quienDaMeGusta(MinecraftServer s, long n) {
        DatosMinegram.Publicacion p = DatosMinegram.de(s).publicacion(n);
        return p == null ? List.of() : List.copyOf(p.megusta);
    }
}
