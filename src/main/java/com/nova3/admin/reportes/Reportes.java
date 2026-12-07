package com.nova3.admin.reportes;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.nova3.Nova3;
import com.nova3.admin.DatosAdmin;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Rango;
import com.nova3.admin.Rangos;
import com.nova3.admin.Seccion;
import com.nova3.admin.Secciones;
import com.nova3.admin.Vanish;
import com.nova3.admin.moderar.Moderacion;
import com.nova3.config.Config;
import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.DatosChats;
import com.nova3.movil.fotos.DatosFotos;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.fotos.Videos;
import com.nova3.movil.red.MovilRed;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Los reportes: un jugador pide ayuda o reporta a alguien desde la app «Ayuda» del móvil (o con {@code /ayuda <texto>}
 * si le han retenido el móvil) y los admins lo atienden desde la sección «Reportes» del panel, con respuesta de vuelta.
 *
 * <p><b>Lo que manda un cliente no es de fiar</b>: el tipo, los textos ({@link Rangos#limpiar} y su largo), la foto (que
 * sea suya), a quién reporta (alguien que el servidor conoce, y no él mismo) y los topes contra la inundación (abiertos a
 * la vez, uno cada tanto y unos pocos al día) se miran aquí. Un silenciado sí puede reportar: es su vía para quejarse.
 *
 * <p><b>Quién ve qué.</b> La sección se puede dar por rango, pero un reporte contra un admin (op, o con un rango que dé
 * alguna sección del panel) solo lo ven los op ({@link #puedeVer}). Desde el móvil cada uno ve solo los suyos. La foto
 * adjunta la ve quien puede ver el reporte, y cada vez queda apuntada como lectura ({@code ver_foto}).
 *
 * <p><b>Aviso.</b> Al llegar uno, los admins conectados que pueden verlo (también los que están en vanish) reciben un
 * mensaje en el chat, solo para ellos, con sonido. Un clic en él ejecuta {@code /reportes <n>}, que vuelve a mirar el
 * permiso y abre el panel en ese reporte.
 *
 * <p>Lo que hacen los admins queda en el registro de moderación con su autor: atender, ir allí, ir al jugador, responder y
 * cerrar, reabrir, ver la foto. Crear un reporte lo hace un jugador: va solo al registro del servidor ({@link #registro})
 * y al archivo de reportes, para que muchos reportes no echen de la cola ninguna acción de moderación.
 *
 * <p>El reportado nunca ve ni toca un reporte contra él, aunque sea op (si no hay otro op conectado, espera). Los avisos
 * tienen un tope por minuto entre todos y hay un máximo de reportes sin cerrar en total.
 */
public final class Reportes {

    private Reportes() {}

    public static final String REPORTES = "reportes";
    public static final Seccion SECCION = Secciones.registrar(new Seccion(REPORTES, 65, false));
    public static final AppMovil APP = Apps.registrar(new AppMovil("ayuda", 85));

    /** Lo más largo que puede ser el texto de un reporte y el de una respuesta. */
    public static final int MAX_TEXTO = 300;
    /** Lo más largo que puede ser el nombre de a quién se reporta. */
    public static final int MAX_NOMBRE = 16;
    /** Cuántos reportes van en cada página de la lista del panel y cuántos de los suyos ve un jugador en el móvil. */
    public static final int POR_PAGINA = 20, MIS_MAX = 20;
    /** Lo que se manda del texto en la lista del panel (el texto entero, al abrir uno). */
    public static final int PREVIA = 90;
    /** Los filtros de la lista del panel. */
    public static final int ABIERTOS = 0, MIOS = 1, CERRADOS = 2;
    /** Una misma foto vista por el mismo admin se apunta una vez cada tanto (la vista la pide al volver a dibujarla). */
    public static final long FOTO_CADA_MS = 10 * 60_000L;
    private static final long DIA_MS = 24 * 60 * 60_000L;

    // las opciones de la configuración
    public static final String ABIERTOS_MAX = "reportes.abiertos_maximo", SEGUNDOS_ENTRE = "reportes.segundos_entre",
            POR_DIA = "reportes.por_dia", CERRADOS_MAX = "reportes.cerrados_maximo", AVISOS_MINUTO = "reportes.avisos_por_minuto",
            ABIERTOS_TOTAL = "reportes.abiertos_total";

    /**
     * Por dónde sale cada línea de los reportes en el registro del servidor ({@code [Reportes] ...}). Crear un reporte
     * lo hace un jugador: va aquí y al archivo de reportes, no a la cola de acciones de moderación. Solo se cambia en
     * las pruebas.
     */
    public static Consumer<String> registro = linea -> Nova3.LOG.info(linea);
    /** Quién está conectado (los avisos y el contador van a ellos). Solo se cambia en las pruebas. */
    public static Function<MinecraftServer, Collection<ServerPlayer>> conectados = s -> s.getPlayerList().getPlayers();
    /** Cómo le llega a un admin el aviso de un reporte nuevo: el mensaje en su chat y un sonido solo para él. */
    public static BiConsumer<ServerPlayer, Component> avisoSalida = (j, mensaje) -> {
        j.sendSystemMessage(mensaje);
        j.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.MASTER, 0.8F, 0.6F);
    };
    /** Cómo le llega a un jugador la respuesta en el chat (además de en el móvil). Solo se cambia en las pruebas. */
    public static BiConsumer<ServerPlayer, Component> mensajeSalida = ServerPlayer::sendSystemMessage;

    /** El último contador de abiertos que se ha mandado a cada admin. */
    private static final Map<UUID, Integer> CONTADO = new HashMap<>();
    /** Las fotos que cada admin ya tiene apuntadas como vistas, y cuándo: «admin/foto» → hora. */
    private static final Map<String, Long> FOTOS_VISTAS = new HashMap<>();
    /** La hora de cada aviso mandado en el último minuto (entre todos los reportes, para el tope por minuto). */
    private static final ArrayDeque<Long> AVISADOS = new ArrayDeque<>();
    /** Los reportes que han llegado con el tope del minuto lleno: van juntos en un «N reportes nuevos». */
    private static final List<Long> SIN_AVISAR = new ArrayList<>();
    private static final long MINUTO_MS = 60_000L;

    public static void registrar() {
        Config.SERVIDOR.definirEntero(ABIERTOS_MAX, 3, 1, 50, "Reportes: cuántos reportes sin cerrar puede tener a la vez cada jugador.");
        Config.SERVIDOR.definirEntero(SEGUNDOS_ENTRE, 60, 0, 86400, "Reportes: cuántos segundos tienen que pasar entre dos reportes del mismo jugador.");
        Config.SERVIDOR.definirEntero(POR_DIA, 10, 1, 1000, "Reportes: cuántos reportes puede hacer cada jugador en 24 horas.");
        Config.SERVIDOR.definirEntero(CERRADOS_MAX, 1000, 10, 100000, "Reportes: cuántos reportes cerrados se guardan. Al pasar de ahí se borran los que se cerraron antes (los abiertos, nunca).");
        Config.SERVIDOR.definirEntero(AVISOS_MINUTO, 6, 1, 1000, "Reportes: cuántos avisos de reportes nuevos les llegan a los admins por minuto, entre todos. Los que pasen se juntan en un «N reportes nuevos».");
        Config.SERVIDOR.definirEntero(ABIERTOS_TOTAL, 200, 1, 100000, "Reportes: cuántos reportes sin cerrar puede haber en total. Al llegar, no se aceptan más hasta que se cierre alguno.");

        String a = APP.id();
        MovilRed.alRecibir(a, "crear", (j, b) -> {
            int tipo = b.readVarInt();
            String quien = b.readUtf(MAX_NOMBRE * 2), texto = b.readUtf(MAX_TEXTO * 2), foto = b.readUtf(Fotos.LARGO_ID);
            Resultado r = crear(j, tipo, quien, texto, foto);
            MovilRed.enviar(j, a, "resultado", x -> {
                x.writeUtf(r.error());
                x.writeVarLong(r.reporte() == null ? 0 : r.reporte().n);
            });
            if (r.reporte() != null) enviarMis(j);
        });
        MovilRed.alRecibir(a, "pedir", (j, b) -> enviarMis(j));
        MovilRed.alRecibir(a, "visto", (j, b) -> visto(j));
        // al entrar, solo cuántas respuestas tiene sin ver (para el número sobre el icono); la lista, al abrir la app
        Movil.alEntrar(a, Reportes::enviarAvisos);

        String s = REPORTES;
        PanelRed.alRecibir(s, "pedir_lista", (j, b) -> enviarLista(j, b.readVarInt(), b.readLong()));
        PanelRed.alRecibir(s, "pedir_reporte", (j, b) -> {
            Reporte r = visible(j, b.readVarLong());
            if (r == null) aviso(j, "panel.nova3.reportes.no_hay");
            else enviarReporte(j, r);
        });
        PanelRed.alRecibir(s, "pedir_foto", (j, b) -> pedirFoto(j, b.readUtf(Fotos.LARGO_ID), b.readBoolean()));
        PanelRed.alRecibir(s, "ver_video", (j, b) -> verVideo(j, b.readUtf(Fotos.LARGO_ID)));
        PanelRed.alRecibir(s, "atender", (j, b) -> atender(j, b.readVarLong(), b.readBoolean()));
        PanelRed.alRecibir(s, "ir_alli", (j, b) -> irAlli(j, b.readVarLong()));
        PanelRed.alRecibir(s, "ir_jugador", (j, b) -> irJugador(j, b.readVarLong()));
        PanelRed.alRecibir(s, "cerrar", (j, b) -> cerrar(j, b.readVarLong(), b.readUtf(MAX_TEXTO * 2)));
        PanelRed.alRecibir(s, "reabrir", (j, b) -> reabrir(j, b.readVarLong()));

        // la foto adjunta: es una puerta de admin (verComoAdmin, que no abre los vídeos por el móvil: esos, con ver_video
        // de esta sección). Este enganche va ANTES que los demás (el de la sección Móvil, para un op), para que la
        // lectura se apunte siempre con el número de reporte
        BiPredicate<ServerPlayer, DatosFotos.Foto> verAntes = Fotos.verComoAdmin;
        Fotos.verComoAdmin = (j, f) -> verFotoAdjunta(j, f) || verAntes.test(j, f);
        // si el autor la borra de su galería con el reporte sin cerrar, el archivo se queda hasta cerrarlo
        BiPredicate<MinecraftServer, String> conservarAntes = Fotos.conservarAlBorrar;
        Fotos.conservarAlBorrar = (sv, id) -> alBorrarSuFoto(sv, id) | conservarAntes.test(sv, id);
        Function<MinecraftServer, Collection<String>> conservadasAntes = Fotos.conservadas;
        Fotos.conservadas = sv -> {
            Set<String> ids = new HashSet<>(conservadasAntes.apply(sv));
            for (Reporte r : DatosReportes.de(sv).todos())
                if (r.fotoBorrada && !r.cerrado() && !r.foto.isEmpty()) ids.add(r.foto);
            return ids;
        };
        // con el móvil retenido o sin él, siempre queda una vía; y un congelado también puede pedir ayuda
        CommandRegistrationCallback.EVENT.register((despachador, contexto, entorno) -> {
            despachador.register(Commands.literal("ayuda")
                    .executes(c -> {
                        c.getSource().sendFailure(Component.translatable("reportes.nova3.ayuda.uso"));
                        return 0;
                    })
                    .then(Commands.argument("texto", StringArgumentType.greedyString())
                            .executes(c -> ayuda(c.getSource(), StringArgumentType.getString(c, "texto")))));
            despachador.register(Commands.literal(REPORTES)
                    .requires(f -> f.getEntity() instanceof ServerPlayer j && Panel.puede(j, REPORTES))
                    .executes(c -> abrirDesdeElChat(c.getSource(), 0))
                    .then(Commands.argument("n", LongArgumentType.longArg(1))
                            .executes(c -> abrirDesdeElChat(c.getSource(), LongArgumentType.getLong(c, "n")))));
        });

        ServerLifecycleEvents.SERVER_STARTED.register(DatosReportes::de);
        ServerLifecycleEvents.SERVER_STOPPING.register(DatosReportes::volcarYa);
        ServerLifecycleEvents.SERVER_STOPPED.register(sv -> {
            DatosReportes.cerrar();
            CONTADO.clear();
            FOTOS_VISTAS.clear();
            reiniciarAvisos();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((conexion, sv) -> {
            UUID id = conexion.player.getUUID();
            sv.execute(() -> CONTADO.remove(id));
        });
        ServerTickEvents.END_SERVER_TICK.register(sv -> {
            DatosReportes.volcarSiToca(sv, Moderacion.disco);
            if (sv.getTickCount() % 20 == 0) {
                contadores(sv);
                repartirAvisos(sv);
            }
        });
    }

    // ------------------------------------------------------------------ quién ve qué

    /** Si esa persona es admin: op, o tiene un rango que le da alguna sección del panel. */
    public static boolean esAdmin(MinecraftServer s, UUID id) {
        if (Moderacion.esOp(s, id)) return true;
        Rango r = DatosAdmin.de(s).rangoDe(id);
        return r != null && !r.secciones().isEmpty();
    }

    /** Si ese reporte solo lo pueden ver los op: va contra alguien que era admin al hacerlo, o que lo es ahora. */
    public static boolean soloOp(MinecraftServer s, Reporte r) {
        return r.contra != null && (r.contraAdmin || esAdmin(s, r.contra));
    }

    /**
     * Si ese jugador puede ver ese reporte en el panel: tiene la sección, no es contra él (el reportado no lo ve nunca,
     * aunque sea op) y, si va contra un admin, es op.
     */
    public static boolean puedeVer(ServerPlayer j, Reporte r) {
        if (j.server == null || !Panel.puede(j, REPORTES) || j.getUUID().equals(r.contra)) return false;
        return Panel.esOp.test(j) || !soloOp(j.server, r);
    }

    /** El reporte con ese número si ese admin puede verlo; si no (o si no existe), null. */
    static Reporte visible(ServerPlayer j, long n) {
        Reporte r = DatosReportes.de(j.server).reporte(n);
        return r != null && puedeVer(j, r) ? r : null;
    }

    // ------------------------------------------------------------------ crear

    /** Lo que ha pasado al crear un reporte: la clave de idioma del error ("" si ha ido bien) y el reporte. */
    public record Resultado(String error, Reporte reporte) {
        static Resultado mal(String que) {
            return new Resultado("movil.nova3.ayuda.error." + que, null);
        }
    }

    /**
     * Un jugador crea un reporte, desde el móvil o con {@code /ayuda}. Se valida todo lo que viene del cliente y los
     * topes; la posición y la dimensión las pone el servidor. Si va bien, queda apuntado y se avisa a los admins.
     *
     * @param quien el nombre de a quién reporta ("" si a nadie)
     * @param foto  el id de una foto de su galería ("" si no lleva)
     */
    public static Resultado crear(ServerPlayer j, int tipo, String quien, String texto, String foto) {
        MinecraftServer s = j.server;
        // sin la sección no hay nadie que lo atienda
        if (!Secciones.activa(REPORTES)) return Resultado.mal("cerrado");
        if (tipo < 0 || tipo >= Reporte.TIPOS) return Resultado.mal("tipo");
        String t = Rangos.limpiar(texto, MAX_TEXTO, false);
        if (t == null) return Resultado.mal("texto");
        UUID contra = null;
        String contraNombre = "";
        String q = Rangos.limpiar(quien, MAX_NOMBRE, true);
        if (q == null) return Resultado.mal("quien");
        if (!q.isEmpty()) {
            contra = porNombre(s, q);
            if (contra == null) return Resultado.mal("quien");
            if (contra.equals(j.getUUID())) return Resultado.mal("tu_mismo");
            contraNombre = Moderacion.nombre(s, contra);
        }
        if (foto == null) return Resultado.mal("foto");
        DatosFotos.Foto adjunto = null;
        if (!foto.isEmpty()) {
            adjunto = Fotos.idValido(foto) ? DatosFotos.de(s).foto(foto) : null;
            if (adjunto == null || !adjunto.dueno.equals(j.getUUID())) return Resultado.mal("foto");
        }
        // los topes: sin cerrar en total, y de cada uno sin cerrar a la vez, uno cada tanto y unos pocos al día
        DatosReportes d = DatosReportes.de(s);
        if (d.cuantos(r -> !r.cerrado()) >= Config.SERVIDOR.entero(ABIERTOS_TOTAL)) {
            registro.accept("[Reportes] Rechazado uno de " + j.getGameProfile().getName() + ": ya hay " + Config.SERVIDOR.entero(ABIERTOS_TOTAL)
                    + " sin cerrar (" + ABIERTOS_TOTAL + ")");
            return Resultado.mal("lleno");
        }
        UUID yo = j.getUUID();
        long ahora = Moderacion.ahora.getAsLong();
        if (d.cuantos(r -> r.autor.equals(yo) && !r.cerrado()) >= Config.SERVIDOR.entero(ABIERTOS_MAX)) return Resultado.mal("abiertos");
        long ultimo = 0;
        for (Reporte r : d.todos())
            if (r.autor.equals(yo)) ultimo = Math.max(ultimo, r.cuando);
        if (ultimo != 0 && ahora - ultimo < Config.SERVIDOR.entero(SEGUNDOS_ENTRE) * 1000L) return Resultado.mal("espera");
        if (d.cuantos(r -> r.autor.equals(yo) && ahora - r.cuando < DIA_MS) >= Config.SERVIDOR.entero(POR_DIA)) return Resultado.mal("dia");

        Reporte r = d.nuevo(ahora, yo, j.getGameProfile().getName(), tipo, contra, contraNombre, contra != null && esAdmin(s, contra), t, foto,
                j.level().dimension().location().toString(), j.getBlockX(), j.getBlockY(), j.getBlockZ(), Config.SERVIDOR.entero(CERRADOS_MAX));
        if (adjunto != null && adjunto.video()) {
            r.videoMs = Math.max(1, adjunto.duracion);
            r.videoBytes = adjunto.bytes;
            d.cambiado();
        }
        // lo hace un jugador: al registro del servidor y al archivo de reportes, no a la cola de moderación
        registro.accept("[Reportes] " + j.getGameProfile().getName() + ": reporte_crear" + (contra == null ? "" : " → " + contraNombre)
                + " (#" + r.n + " " + TIPOS_TEXTO[tipo] + ": " + resumen(t, 120) + (foto.isEmpty() ? "" : r.conVideo() ? " [vídeo " + foto + "]" : " [foto " + foto + "]") + ")");
        avisar(s, r);
        contadores(s);
        return new Resultado("", r);
    }

    private static final String[] TIPOS_TEXTO = {"jugador", "bug", "pregunta", "otro"};

    /** Las primeras letras de un texto, con «…» si sigue. */
    static String resumen(String t, int max) {
        return t.length() <= max ? t : t.substring(0, max) + "…";
    }

    /** El id de quien se llama así (sin mirar mayúsculas): un conectado o alguien que ha entrado alguna vez. */
    static UUID porNombre(MinecraftServer s, String nombre) {
        for (ServerPlayer p : conectados.apply(s))
            if (p.getGameProfile().getName().equalsIgnoreCase(nombre)) return p.getUUID();
        for (DatosChats.Persona p : DatosChats.de(s).personas())
            if (p.nombre.equalsIgnoreCase(nombre)) return p.id;
        return null;
    }

    /** {@code /ayuda <texto>}: el mismo reporte que desde el móvil (de tipo «otro»), para quien no puede usarlo. */
    static int ayuda(CommandSourceStack fuente, String texto) {
        if (!(fuente.getEntity() instanceof ServerPlayer j)) {
            fuente.sendFailure(Component.translatable("reportes.nova3.ayuda.solo_jugadores"));
            return 0;
        }
        Resultado r = crear(j, Reporte.OTRO, "", texto, "");
        if (r.reporte() == null) {
            fuente.sendFailure(Component.translatable(r.error()));
            return 0;
        }
        long n = r.reporte().n;
        fuente.sendSuccess(() -> Component.translatable("reportes.nova3.ayuda.enviado", n).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    // ------------------------------------------------------------------ avisos a los admins

    /** El mensaje que reciben los admins: «[Reportes] Nuevo #3 de Ana (Jugador → Beto): «…»», con clic para abrirlo. */
    static Component mensajeAviso(Reporte r) {
        Component tipo = Component.translatable("reportes.nova3.tipo." + Reporte.tipoMostrado(r.tipo));
        Component sobre = r.contra == null ? tipo : Component.translatable("reportes.nova3.aviso.contra", tipo, r.contraNombre);
        return Component.translatable("reportes.nova3.aviso", r.n, r.autorNombre, sobre, resumen(r.texto, 60))
                .withStyle(ChatFormatting.GOLD)
                .withStyle(st -> st.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/" + REPORTES + " " + r.n))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("reportes.nova3.aviso.abrir"))));
    }

    /**
     * Avisa de un reporte nuevo a los admins conectados que pueden verlo (también a los que están en vanish), si no se
     * ha llegado al tope de avisos del minuto entre todos; si se ha llegado, se queda para un «N reportes nuevos»
     * ({@link #repartirAvisos}). Si no hay nadie conectado que pueda verlo, lo dice el registro del servidor: espera.
     */
    static void avisar(MinecraftServer s, Reporte r) {
        List<ServerPlayer> quienes = new ArrayList<>();
        for (ServerPlayer p : conectados.apply(s))
            if (!p.getUUID().equals(r.autor) && puedeVer(p, r)) quienes.add(p);
        if (quienes.isEmpty()) {
            boolean soloOp = soloOp(s, r);
            registro.accept("[Reportes] #" + r.n + (r.contra == null ? "" : " va contra " + r.contraNombre + (soloOp ? ", que es admin: solo lo ven otros op," : ","))
                    + " no hay nadie conectado que pueda verlo; espera");
            return;
        }
        long ahora = Moderacion.ahora.getAsLong();
        olvidarAvisosViejos(ahora);
        if (AVISADOS.size() >= Config.SERVIDOR.entero(AVISOS_MINUTO)) {
            SIN_AVISAR.add(r.n);
            return;
        }
        AVISADOS.addLast(ahora);
        Component m = mensajeAviso(r);
        for (ServerPlayer p : quienes) avisoSalida.accept(p, m);
    }

    private static void olvidarAvisosViejos(long ahora) {
        while (!AVISADOS.isEmpty() && (ahora - AVISADOS.peekFirst() >= MINUTO_MS || AVISADOS.peekFirst() > ahora)) AVISADOS.pollFirst();
    }

    /**
     * Si hay reportes que llegaron con el tope del minuto lleno y ya hay sitio, manda a cada admin un «N reportes
     * nuevos» con los que él puede ver (y siguen sin cerrar). Cada segundo.
     */
    public static void repartirAvisos(MinecraftServer s) {
        if (SIN_AVISAR.isEmpty()) return;
        long ahora = Moderacion.ahora.getAsLong();
        olvidarAvisosViejos(ahora);
        if (AVISADOS.size() >= Config.SERVIDOR.entero(AVISOS_MINUTO)) return;
        DatosReportes d = DatosReportes.de(s);
        List<Reporte> cuales = new ArrayList<>();
        for (long n : SIN_AVISAR) {
            Reporte r = d.reporte(n);
            if (r != null && !r.cerrado()) cuales.add(r);
        }
        SIN_AVISAR.clear();
        if (cuales.isEmpty()) return;
        AVISADOS.addLast(ahora);
        for (ServerPlayer p : conectados.apply(s)) {
            int c = 0;
            for (Reporte r : cuales)
                if (!p.getUUID().equals(r.autor) && puedeVer(p, r)) c++;
            if (c > 0) avisoSalida.accept(p, mensajeVarios(c));
        }
    }

    /** «[Reportes] 4 reportes nuevos», con clic para abrir el panel en la sección. */
    static Component mensajeVarios(int cuantos) {
        return Component.translatable("reportes.nova3.aviso.varios", cuantos)
                .withStyle(ChatFormatting.GOLD)
                .withStyle(st -> st.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/" + REPORTES))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("reportes.nova3.aviso.abrir"))));
    }

    /** Olvida los avisos del último minuto y los que esperaban (al parar; en las pruebas). */
    public static void reiniciarAvisos() {
        AVISADOS.clear();
        SIN_AVISAR.clear();
    }

    /**
     * {@code /reportes <n>} (el clic del aviso): mira de nuevo el permiso y, si puede verlo, abre su panel en ese
     * reporte. Con {@code n} 0 ({@code /reportes}, el clic de «N reportes nuevos»), en la sección.
     */
    static int abrirDesdeElChat(CommandSourceStack fuente, long n) {
        if (!(fuente.getEntity() instanceof ServerPlayer j) || !Panel.puede(j, REPORTES)) {
            fuente.sendFailure(Component.translatable("reportes.nova3.no_puedes"));
            return 0;
        }
        if (n > 0 && visible(j, n) == null) {
            fuente.sendFailure(Component.translatable("panel.nova3.reportes.no_hay"));
            return 0;
        }
        PanelRed.enviar(j, REPORTES, "abrir", b -> b.writeVarLong(n));
        return 1;
    }

    /** Manda a cada admin conectado cuántos reportes sin atender puede ver, si ha cambiado (sale en la pestaña). */
    static void contadores(MinecraftServer s) {
        DatosReportes d = DatosReportes.de(s);
        for (ServerPlayer p : conectados.apply(s)) {
            int c = 0;
            if (Panel.puede(p, REPORTES))
                for (Reporte r : d.todos())
                    if (r.estado == Reporte.ABIERTO && puedeVer(p, r)) c++;
            Integer antes = CONTADO.get(p.getUUID());
            if (antes != null && antes == c) continue;
            if (antes == null && c == 0 && !Panel.puede(p, REPORTES)) continue;
            CONTADO.put(p.getUUID(), c);
            int cuantos = c;
            PanelRed.enviar(p, REPORTES, "contador", b -> b.writeVarInt(cuantos));
        }
    }

    // ------------------------------------------------------------------ el panel

    static void aviso(ServerPlayer j, String clave) {
        PanelRed.enviar(j, REPORTES, "aviso", b -> b.writeUtf(clave));
    }

    /** Una página de la lista: abiertos (sin cerrar), los que atiende él, o cerrados; del más nuevo al más viejo. */
    static void enviarLista(ServerPlayer j, int filtro, long antesDe) {
        Rangos.exigir(filtro >= ABIERTOS && filtro <= CERRADOS, "filtro que no existe");
        UUID yo = j.getUUID();
        Predicate<Reporte> cuales = r -> puedeVer(j, r) && switch (filtro) {
            case ABIERTOS -> !r.cerrado();
            case MIOS -> !r.cerrado() && yo.equals(r.atiende);
            default -> r.cerrado();
        };
        DatosReportes d = DatosReportes.de(j.server);
        List<Reporte> pagina = d.pagina(cuales, antesDe, POR_PAGINA);
        boolean hayMas = !pagina.isEmpty() && d.hayAntes(cuales, pagina.get(pagina.size() - 1).n);
        PanelRed.enviar(j, REPORTES, "lista", b -> {
            b.writeVarInt(filtro);
            b.writeBoolean(antesDe == Long.MAX_VALUE);
            b.writeBoolean(hayMas);
            b.writeCollection(pagina, (x, r) -> {
                x.writeVarLong(r.n);
                x.writeVarInt(r.tipo);
                x.writeVarInt(r.estado);
                x.writeUtf(r.autorNombre);
                x.writeUtf(r.contraNombre);
                x.writeLong(r.cuando);
                x.writeUtf(r.atiendeNombre);
                x.writeBoolean(!r.foto.isEmpty());
                x.writeUtf(resumen(r.texto, PREVIA));
            });
        });
    }

    /** Todo lo de un reporte, para verlo en el panel. */
    static void enviarReporte(ServerPlayer j, Reporte r) {
        boolean autorAqui = Agenda.seVeConectado(j, r.autor), contraAqui = r.contra != null && Agenda.seVeConectado(j, r.contra);
        PanelRed.enviar(j, REPORTES, "reporte", b -> {
            b.writeVarLong(r.n);
            b.writeVarInt(r.tipo);
            b.writeVarInt(r.estado);
            b.writeLong(r.cuando);
            b.writeUUID(r.autor);
            b.writeUtf(r.autorNombre);
            b.writeBoolean(autorAqui);
            b.writeBoolean(r.contra != null);
            if (r.contra != null) b.writeUUID(r.contra);
            b.writeUtf(r.contraNombre);
            b.writeBoolean(contraAqui);
            b.writeUtf(r.texto);
            b.writeUtf(r.foto, Fotos.LARGO_ID);
            b.writeUtf(r.dimension);
            b.writeInt(r.x);
            b.writeInt(r.y);
            b.writeInt(r.z);
            b.writeUtf(r.atiendeNombre);
            b.writeUtf(r.cerradoPorNombre);
            b.writeBoolean(r.enVanish);
            b.writeLong(r.cerrado);
            b.writeUtf(r.respuesta);
            b.writeBoolean(r.fotoBorrada);
            b.writeVarInt(r.videoMs);
        });
    }

    /** Ese admin se queda el reporte (sin quitárselo a otro). @return si se ha hecho */
    public static boolean atender(ServerPlayer j, long n) {
        return atender(j, n, false);
    }

    /**
     * Ese admin se queda el reporte: pasa a «atendiendo» y a su nombre. Si ya lo atiende otro admin, solo con
     * {@code quitar} (la vista lo pregunta antes), y al otro le llega un aviso de que se lo han quitado.
     *
     * @return si se ha hecho
     */
    public static boolean atender(ServerPlayer j, long n, boolean quitar) {
        Reporte r = visible(j, n);
        if (r == null || r.cerrado()) {
            aviso(j, "panel.nova3.reportes.no_hay");
            return false;
        }
        UUID antes = r.atiende;
        String antesNombre = r.atiendeNombre;
        boolean deOtro = antes != null && !antes.equals(j.getUUID());
        if (deOtro && !quitar) {
            aviso(j, "panel.nova3.reportes.ya_atiende");
            enviarReporte(j, r);
            return false;
        }
        r.estado = Reporte.ATENDIENDO;
        r.atiende = j.getUUID();
        r.atiendeNombre = j.getGameProfile().getName();
        DatosReportes.de(j.server).cambiado();
        Moderacion.apuntar(j.server, j, "reporte_atender", r.autor, "#" + n + (deOtro ? " (se lo quita a " + antesNombre + ")" : ""));
        if (deOtro) {
            ServerPlayer otro = Agenda.conectado(antes);
            if (otro != null)
                mensajeSalida.accept(otro, Component.translatable("reportes.nova3.quitado", j.getGameProfile().getName(), n).withStyle(ChatFormatting.GOLD));
        }
        alCambiar(j, r);
        return true;
    }

    /**
     * Ese admin responde y cierra el reporte. La respuesta es obligatoria; a su autor le llega al móvil (y al chat, por si
     * no lo tiene). Si el admin está en vanish, al jugador se le dice que le ha respondido «el staff».
     *
     * @return si se ha cerrado
     */
    public static boolean cerrar(ServerPlayer j, long n, String texto) {
        Reporte r = visible(j, n);
        if (r == null || r.cerrado()) {
            aviso(j, "panel.nova3.reportes.no_hay");
            return false;
        }
        String respuesta = Rangos.limpiar(texto, MAX_TEXTO, false);
        if (respuesta == null) {
            aviso(j, "panel.nova3.reportes.falta_respuesta");
            return false;
        }
        MinecraftServer s = j.server;
        r.estado = Reporte.CERRADO;
        if (r.atiende == null) {
            r.atiende = j.getUUID();
            r.atiendeNombre = j.getGameProfile().getName();
        }
        r.cerradoPor = j.getUUID();
        r.cerradoPorNombre = j.getGameProfile().getName();
        r.cerrado = Moderacion.ahora.getAsLong();
        r.enVanish = Vanish.esta(j);
        r.respuesta = respuesta;
        r.visto = false;
        DatosReportes d = DatosReportes.de(s);
        d.cambiado();
        Moderacion.apuntar(s, j, "reporte_cerrar", r.autor, "#" + n + ": " + respuesta);
        ServerPlayer autor = Agenda.conectado(r.autor);
        if (autor != null) {
            String por = r.enVanish ? "" : r.cerradoPorNombre;
            MovilRed.enviar(autor, APP.id(), "respuesta", b -> {
                b.writeVarLong(n);
                b.writeUtf(por);
                b.writeUtf(respuesta);
            });
            Component quien = r.enVanish ? Component.translatable("reportes.nova3.el_staff") : Component.literal(por);
            mensajeSalida.accept(autor, Component.translatable("reportes.nova3.respondido", n, quien, respuesta).withStyle(ChatFormatting.GREEN));
        }
        aviso(j, "panel.nova3.reportes.cerrado");
        alCambiar(j, r);
        // si el autor había borrado la foto, ahora sí se va (si no la lleva otro reporte sin cerrar)
        if (r.fotoBorrada && d.cuantos(x -> !x.cerrado() && x.foto.equals(r.foto)) == 0) {
            Fotos.borrarConservada(s, r.foto);
            registro.accept("[Reportes] #" + n + " cerrado: se borra la foto " + r.foto + ", que su autor había borrado");
        }
        d.recortar(Config.SERVIDOR.entero(CERRADOS_MAX));
        return true;
    }

    /** Vuelve a abrir un reporte cerrado (sin nadie atendiéndolo). @return si se ha hecho */
    public static boolean reabrir(ServerPlayer j, long n) {
        Reporte r = visible(j, n);
        if (r == null || !r.cerrado()) {
            aviso(j, "panel.nova3.reportes.no_hay");
            return false;
        }
        r.estado = Reporte.ABIERTO;
        r.atiende = null;
        r.atiendeNombre = "";
        r.visto = true;
        DatosReportes.de(j.server).cambiado();
        Moderacion.apuntar(j.server, j, "reporte_reabrir", r.autor, "#" + n);
        alCambiar(j, r);
        return true;
    }

    /** Después de cambiar un reporte: al admin, cómo ha quedado; a su autor, si está, su lista y sus avisos; los contadores. */
    private static void alCambiar(ServerPlayer j, Reporte r) {
        enviarReporte(j, r);
        ServerPlayer autor = Agenda.conectado(r.autor);
        if (autor != null) {
            enviarMis(autor);
            enviarAvisos(autor);
        }
        contadores(j.server);
    }

    /** Lleva al admin a donde estaba el autor al hacer el reporte. @return si se ha hecho */
    public static boolean irAlli(ServerPlayer j, long n) {
        Reporte r = visible(j, n);
        if (r == null) {
            aviso(j, "panel.nova3.reportes.no_hay");
            return false;
        }
        ResourceLocation dim = ResourceLocation.tryParse(r.dimension);
        ServerLevel nivel = dim == null ? null : j.server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        if (nivel == null) {
            aviso(j, "panel.nova3.reportes.sin_dimension");
            return false;
        }
        j.stopRiding();
        j.teleportTo(nivel, r.x + 0.5D, r.y, r.z + 0.5D, j.getYRot(), j.getXRot());
        Moderacion.apuntar(j.server, j, "reporte_ir", r.autor, "#" + n + " " + r.dimension + " " + r.x + " " + r.y + " " + r.z);
        return true;
    }

    /**
     * Lleva al admin al lado del autor del reporte, si está conectado (y el admin puede verlo conectado). Como «Ir» de
     * Moderar, quien no es op no va al lado de un op; pero con su propio aviso y apuntado como cosa de Reportes, con el
     * número. @return si se ha hecho
     */
    public static boolean irJugador(ServerPlayer j, long n) {
        Reporte r = visible(j, n);
        if (r == null) {
            aviso(j, "panel.nova3.reportes.no_hay");
            return false;
        }
        ServerPlayer autor = Agenda.conectado(r.autor);
        if (autor == null || !Agenda.seVeConectado(j, r.autor)) {
            aviso(j, "panel.nova3.reportes.no_conectado");
            return false;
        }
        if (autor == j || !Moderacion.puedeTocar(j, r.autor)) {
            aviso(j, "panel.nova3.reportes.no_puedes_ir");
            return false;
        }
        j.stopRiding();
        j.teleportTo(autor.serverLevel(), autor.getX(), autor.getY(), autor.getZ(), j.getYRot(), j.getXRot());
        Moderacion.apuntar(j.server, j, "reporte_ir_jugador", r.autor, "#" + n);
        return true;
    }

    // ------------------------------------------------------------------ la foto adjunta

    /**
     * Pide la foto de un reporte que ese admin puede ver; llega por el mismo sitio que las del móvil. Siempre queda
     * apuntada con el número del reporte, y se manda aunque el autor la haya borrado de su galería (se conserva).
     */
    static void pedirFoto(ServerPlayer j, String id, boolean entera) {
        Rangos.exigir(Fotos.idValido(id), "id de foto que no vale");
        Reporte r = conFoto(j, id);
        Rangos.exigir(r != null, "esa foto no es de ningún reporte que pueda ver");
        apuntarVista(j, r, id, "ver_foto");
        Fotos.mandarSinMirar(j, id, entera);
    }

    /**
     * Reproduce en el panel el vídeo adjunto de un reporte que ese admin puede ver: por la misma vía que {@code ver_video}
     * de la sección Móvil (entero, leído del disco a trozos, a la caché de fotos), aunque su autor lo haya borrado de la
     * galería (se conserva), y se corta si mientras sale deja de poder verlo. Siempre queda apuntado como lectura
     * ({@code ver_video}, «(reporte #n)»; el mismo, una vez cada {@link #FOTO_CADA_MS}).
     *
     * @return si está en camino
     */
    public static boolean verVideo(ServerPlayer j, String id) {
        Rangos.exigir(Fotos.idValido(id), "id de vídeo que no vale");
        Reporte r = conFoto(j, id);
        if (r == null || !r.conVideo()) {
            aviso(j, "panel.nova3.reportes.no_hay");
            return false;
        }
        apuntarVista(j, r, id, "ver_video");
        return Videos.mandar(j, id, r.videoBytes, () -> conFoto(j, id) != null);
    }

    /** Un reporte que ese admin puede ver y que lleva esa foto, o null. */
    private static Reporte conFoto(ServerPlayer j, String id) {
        if (j.server == null || !Panel.puede(j, REPORTES)) return null;
        for (Reporte r : DatosReportes.de(j.server).todos())
            if (r.foto.equals(id) && puedeVer(j, r)) return r;
        return null;
    }

    /**
     * La ampliación de {@link Fotos#puedeVer} para los reportes: quien puede ver un reporte ve su foto, y queda apuntado
     * como lectura (la misma, una vez cada {@link #FOTO_CADA_MS}).
     */
    static boolean verFotoAdjunta(ServerPlayer j, DatosFotos.Foto f) {
        Reporte r = conFoto(j, f.id);
        if (r == null) return false;
        apuntarVista(j, r, f.id, "ver_foto");
        return true;
    }

    /**
     * Apunta que ese admin ha visto la foto ({@code ver_foto}) o el vídeo ({@code ver_video}) de ese reporte (lo mismo,
     * una vez cada {@link #FOTO_CADA_MS}).
     */
    private static void apuntarVista(ServerPlayer j, Reporte r, String id, String tipo) {
        String clave = tipo + "/" + j.getUUID() + "/" + id;
        long ahora = Moderacion.ahora.getAsLong();
        Long antes = FOTOS_VISTAS.get(clave);
        if (antes != null && ahora - antes < FOTO_CADA_MS) return;
        FOTOS_VISTAS.put(clave, ahora);
        if (FOTOS_VISTAS.size() > 5000) FOTOS_VISTAS.values().removeIf(t -> ahora - t >= FOTO_CADA_MS);
        Moderacion.apuntar(j.server, j, tipo, r.autor, id + " (reporte #" + r.n + ")");

    }

    /**
     * Su autor borra una foto de su galería: si la lleva algún reporte suyo sin cerrar, se apunta en él y el archivo se
     * conserva (para los admins) hasta que se cierre. @return si se conserva
     */
    static boolean alBorrarSuFoto(MinecraftServer s, String id) {
        DatosReportes d = DatosReportes.de(s);
        boolean alguno = false;
        for (Reporte r : d.todos())
            if (!r.cerrado() && r.foto.equals(id)) {
                if (!r.fotoBorrada) registro.accept("[Reportes] " + r.autorNombre + " ha borrado de su galería la foto del reporte #" + r.n
                        + ": se conserva hasta cerrarlo");
                r.fotoBorrada = true;
                alguno = true;
            }
        if (alguno) d.cambiado();
        return alguno;
    }

    // ------------------------------------------------------------------ el móvil del autor

    /** Sus últimos reportes (solo los suyos), con el estado y la respuesta. */
    public static void enviarMis(ServerPlayer j) {
        UUID yo = j.getUUID();
        List<Reporte> mios = DatosReportes.de(j.server).pagina(r -> r.autor.equals(yo), Long.MAX_VALUE, MIS_MAX);
        MovilRed.enviar(j, APP.id(), "mis", b -> b.writeCollection(mios, (x, r) -> {
            x.writeVarLong(r.n);
            x.writeVarInt(r.tipo);
            x.writeVarInt(r.estado);
            x.writeUtf(r.contraNombre);
            x.writeUtf(r.texto);
            x.writeBoolean(!r.foto.isEmpty());
            x.writeLong(r.cuando);
            x.writeUtf(atendidoPor(r));
            x.writeUtf(r.cerrado() ? r.respuesta : "");
            x.writeBoolean(r.visto);
        }));
    }

    /** Quién atiende o atendió su reporte, para su autor: su nombre, o "" si nadie o si estaba en vanish («el staff»). */
    static String atendidoPor(Reporte r) {
        if (r.cerrado()) return r.enVanish ? "" : r.cerradoPorNombre;
        if (r.atiende == null || Vanish.esta(r.atiende)) return "";
        return r.atiendeNombre;
    }

    /** Cuántas respuestas tiene sin ver (el número sobre el icono de la app). */
    public static void enviarAvisos(ServerPlayer j) {
        UUID yo = j.getUUID();
        int n = DatosReportes.de(j.server).cuantos(r -> r.autor.equals(yo) && r.cerrado() && !r.visto);
        MovilRed.enviar(j, APP.id(), "avisos", b -> b.writeVarInt(n));
    }

    /** Ha mirado sus reportes: las respuestas ya están vistas. */
    static void visto(ServerPlayer j) {
        UUID yo = j.getUUID();
        DatosReportes d = DatosReportes.de(j.server);
        boolean algo = false;
        for (Reporte r : d.todos())
            if (r.autor.equals(yo) && !r.visto) {
                r.visto = true;
                algo = true;
            }
        if (algo) d.cambiado();
        enviarAvisos(j);
    }

    /** El nombre de un tipo, para el registro. */
    public static String tipoTexto(int tipo) {
        return tipo >= 0 && tipo < TIPOS_TEXTO.length ? TIPOS_TEXTO[tipo] : String.valueOf(tipo).toLowerCase(Locale.ROOT);
    }
}
