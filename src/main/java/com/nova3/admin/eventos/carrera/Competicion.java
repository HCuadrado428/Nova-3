package com.nova3.admin.eventos.carrera;

import com.nova3.Nova3;
import com.nova3.admin.Panel;
import com.nova3.admin.Vanish;
import com.nova3.admin.eventos.Evento;
import com.nova3.admin.eventos.Eventos;
import com.nova3.config.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Lo que comparten la búsqueda del tesoro y la carrera: quién participa, la cuenta atrás del principio, el tiempo con
 * su barra, quién queda fuera, el podio con sus premios, los marcadores y el final con los tres primeros.
 *
 * <p><b>Quién participa:</b> los conectados en el momento de lanzarla que no están en vanish, ni en creativo ni en
 * espectador, menos quien la lanza (hace de árbitro y conoce el terreno: tampoco puede darse premios a sí mismo). Quien
 * entra después no participa. Durante el evento queda fuera quien entra en vanish, se pone en creativo o espectador,
 * se teletransporta (lo avisan los propios teletransportes del juego: comandos, perlas, fruta coral; ver
 * {@link #teletransportado}), quien lleva más de {@link #AUSENCIA} tics desconectado (aunque vuelva luego) y, en la
 * carrera, quien cambia de dimensión o muere. Por si algo se escapa, un salto de más de {@link #SALTO} bloques de un tic
 * al siguiente también cuenta como teletransporte.
 *
 * <p><b>Premios:</b> el dinero solo lo puede poner un op, cada op tiene un tope de dinero de premio al día, y con menos
 * de {@link Premio#minParticipantes()} participantes se juega sin premios (así no se los dan entre dos).
 *
 * <p>Solo puede haber una de las dos en marcha a la vez, y entre una y la siguiente del mismo tipo hay una espera
 * (configurable), como con la piñata.
 */
public abstract class Competicion implements Evento {

    public enum Fase { NADA, CUENTA, MARCHA }

    /** Tics de la cuenta del principio: dos segundos con el título y luego 3, 2, 1. */
    public static final int CUENTA = 100;
    /**
     * La red de seguridad: lo más que se puede mover alguien de un tic al siguiente sin que cuente como teletransporte.
     * Muy alto a propósito (con élitros y cohetes no se pasa de 4 o 5 por tic, y con lag llegan varios tics juntos): lo
     * que de verdad mira los teletransportes son los avisos del juego ({@link #teletransportado}).
     */
    public static final double SALTO = 100.0D;
    /** Tics desconectado tras los que se queda fuera (un minuto). */
    public static final int AUSENCIA = 1200;
    /** Cada cuántos tics salen los marcadores, cuántas alturas tiene un haz y hasta dónde se mandan. */
    public static final int CADA_MARCA = 20, ALTURAS = 10;
    public static final double LEJOS = 160.0D, SIN_FORZAR = 32.0D;
    /** Lo que se deja libre alrededor de los ojos de quien está encima de una marca (abajo y arriba). */
    public static final double LIBRE_ABAJO = 1.5D, LIBRE_ARRIBA = 2.0D;
    /** Qué es cada marca. */
    public static final int SALIDA = 0, PUNTO = 1, META = 2, COFRE = 3;

    static final String MAX_MINUTOS = "eventos.competir.max_minutos";

    /** Por dónde va lo que se apunta en el registro del servidor. Solo se cambia en las pruebas. */
    public static Consumer<String> registro = linea -> Nova3.LOG.info(linea);

    private static final List<Competicion> TODAS = new ArrayList<>();
    /** A quien está llevando el propio evento (a la salida): ese teletransporte no cuenta. */
    private static ServerPlayer llevando;

    /** Uno del podio: quién y cuánto ha tardado desde el «¡Ya!». */
    public record Puesto(UUID id, String nombre, int tics) {}

    /** Algo que se marca en el mundo y se enseña en el panel: la salida, un punto, la meta o un cofre. */
    public record Marca(int tipo, DatosCompeticion.Sitio sitio, boolean hecho) {}

    /** Alguien que participa, con lo último que el servidor sabe de él. */
    protected static final class Participante {
        final UUID id;
        final String nombre;
        Vec3 donde;
        ResourceKey<Level> dimension;
        ServerPlayer visto;
        /** Por qué ha quedado fuera, o null. */
        String fuera;
        /** Carrera: el siguiente punto del recorrido. */
        int progreso;
        /** Ya ha llegado (carrera) o ya ha encontrado un cofre (búsqueda). */
        boolean ganado;
        /** Tics seguidos desconectado. */
        int ausente;
        /** Ha quedado fuera estando desconectado: se le dice al volver. */
        boolean avisar;

        Participante(ServerPlayer j) {
            id = j.getUUID();
            nombre = j.getGameProfile().getName();
            ver(j);
        }

        void ver(ServerPlayer j) {
            donde = j.position();
            dimension = j.level().dimension();
            visto = j;
        }

        boolean activo() {
            return fuera == null && !ganado;
        }
    }

    protected Fase fase = Fase.NADA;
    protected int quedan, total, cuenta, tics, espera;
    protected String lanzador = "";
    protected UUID lanzadorId;
    protected Premio[] premios = {Premio.NADA, Premio.NADA, Premio.NADA};
    protected boolean opcion;
    protected final Map<UUID, Participante> participantes = new LinkedHashMap<>();
    protected final List<Puesto> podio = new ArrayList<>();
    private ServerBossEvent barra;
    /** Cuenta los tics de este evento (para los marcadores y la barra), con o sin evento en marcha. */
    private int pulso;

    protected Competicion() {
        TODAS.add(this);
    }

    // ------------------------------------------------------------------ lo que pone cada modo

    /** «la carrera»: para el registro. */
    protected abstract String nombreRegistro();

    /** Lo que tiene que estar preparado para lanzarla. @return null si está todo; si no, la clave del motivo */
    protected abstract String preparar(MinecraftServer s);

    /** Si ese jugador, además de lo de siempre, puede participar (con la opción del lanzamiento). */
    protected boolean puedeParticipar(ServerPlayer j, boolean opcion) {
        return true;
    }

    /** Ya se sabe quién participa: empieza la cuenta del principio. */
    protected void alEmpezar(MinecraftServer s) {}

    /** Cada tic de la cuenta del principio, por cada participante conectado. */
    protected void alContar(MinecraftServer s, Participante p, ServerPlayer j) {}

    /** Un participante que se ha movido en este tic: de {@code antes} a donde está ahora. */
    protected record Movido(Participante p, ServerPlayer j, Vec3 antes) {}

    /** Los participantes que se han movido en este tic (solo con el evento en marcha y en la misma dimensión). */
    protected void moverse(MinecraftServer s, List<Movido> movidos) {}

    /** Justo al «¡Ya!», antes de avisar a nadie. */
    protected void alSalir(MinecraftServer s) {}

    /** Cada tic con el evento en marcha, después de mirar a todos. */
    protected void enMarcha(MinecraftServer s) {}

    /** Si cambiar de dimensión o reaparecer al morir está permitido (en la carrera, no). */
    protected abstract boolean puedeViajar();

    /** Si ya no queda nada por hacer (aparte del tiempo). */
    protected abstract boolean completa();

    /** Lo que se marca en el mundo y se enseña en el panel. */
    public abstract List<Marca> marcas(MinecraftServer s);

    protected void alTerminar(MinecraftServer s) {}

    protected abstract Component textoBarra();

    protected abstract BossEvent.BossBarColor colorBarra();

    // ------------------------------------------------------------------ lo que se puede preguntar

    public Fase fase() {
        return fase;
    }

    public boolean enMarcha() {
        return fase != Fase.NADA;
    }

    public int espera() {
        return espera;
    }

    public int quedan() {
        return quedan;
    }

    public List<Puesto> podio() {
        return List.copyOf(podio);
    }

    /** Si ese jugador participa y sigue dentro (ni fuera ni ya ganado). */
    public boolean activo(UUID id) {
        Participante p = participantes.get(id);
        return p != null && p.activo();
    }

    public boolean participa(UUID id) {
        return participantes.containsKey(id);
    }

    /** Por qué ha quedado fuera ese jugador, o null. */
    public String fuera(UUID id) {
        Participante p = participantes.get(id);
        return p == null ? null : p.fuera;
    }

    /** Si la barra de jefe sigue puesta. */
    public boolean conBarra() {
        return barra != null;
    }

    public static int maxMinutos() {
        return Config.SERVIDOR.entero(MAX_MINUTOS);
    }

    private String claveEspera() {
        return "eventos." + id() + ".espera";
    }

    void alRegistrar() {
        Config.SERVIDOR.definirEntero(claveEspera(), 120, 0, 3600,
                "Eventos: cuántos segundos hay que esperar, desde que acaba una " + id() + ", para lanzar otra (0: sin espera)");
    }

    /** «1:05»: minutos y segundos. */
    public static String tiempo(int tics) {
        int s = (tics + 19) / 20;
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }

    // ------------------------------------------------------------------ lanzar y parar

    @Override
    public String lanzar(ServerPlayer quien, FriendlyByteBuf datos) {
        // primero se lee todo; un paquete mal hecho no llega a tocar nada
        int minutos = datos.readVarInt();
        String[] ids = new String[3];
        int[] cantidades = new int[3];
        long[] dineros = new long[3];
        for (int i = 0; i < 3; i++) {
            ids[i] = datos.readUtf(Premio.MAX_ID);
            cantidades[i] = datos.readVarInt();
            dineros[i] = datos.readVarLong();
        }
        boolean opcion = datos.readBoolean();

        MinecraftServer s = quien.server;
        if (fase != Fase.NADA) return "evento.nova3.competir.ya_hay";
        for (Competicion c : TODAS)
            if (c != this && c.fase != Fase.NADA) return "evento.nova3.competir.otra";
        if (espera > 0) return "evento.nova3.competir.espera";
        if (minutos < 1 || minutos > maxMinutos()) return "evento.nova3.competir.minutos";
        Premio[] nuevos = new Premio[3];
        long dineroTotal = 0;
        boolean esOp = Panel.esOp.test(quien);
        for (int i = 0; i < 3; i++) {
            String mal = Premio.validar(ids[i], cantidades[i], dineros[i]);
            if (mal != null) return mal;
            // un rango con la sección Eventos puede dar objetos; dinero (que sale de la nada), solo un op
            if (dineros[i] > 0 && !esOp) return "evento.nova3.competir.premio_solo_op";
            nuevos[i] = Premio.de(ids[i], cantidades[i], dineros[i]);
            dineroTotal += dineros[i];
        }
        if (dineroTotal > 0 && DatosCompeticion.de(s).dineroHoy(quien.getUUID()) + dineroTotal > Premio.maxDineroDia())
            return "evento.nova3.competir.premio_dia";
        String mal = preparar(s);
        if (mal != null) return mal;

        List<Participante> quienes = new ArrayList<>();
        for (ServerPlayer j : Eventos.conectados.apply(s))
            if (!j.getUUID().equals(quien.getUUID()) && !j.hasDisconnected() && j.isAlive() && !j.isSpectator() && !j.isCreative()
                    && !Vanish.esta(j) && puedeParticipar(j, opcion)) quienes.add(new Participante(j));
        if (quienes.isEmpty()) return "evento.nova3.competir.nadie";
        // con muy poca gente se juega, pero sin premios: si no, dos amigos se los irían dando por turnos
        boolean conPremio = false;
        for (Premio p : nuevos) conPremio |= !p.vacio();
        boolean sinPremios = conPremio && quienes.size() < Premio.minParticipantes();
        if (sinPremios) nuevos = new Premio[]{Premio.NADA, Premio.NADA, Premio.NADA};

        participantes.clear();
        for (Participante p : quienes) participantes.put(p.id, p);
        podio.clear();
        premios = nuevos;
        this.opcion = opcion;
        lanzador = quien.getGameProfile().getName();
        lanzadorId = quien.getUUID();
        fase = Fase.CUENTA;
        cuenta = CUENTA;
        tics = 0;
        total = quedan = minutos * 1200;
        alEmpezar(s);
        barra = new ServerBossEvent(textoBarra(), colorBarra(), BossEvent.BossBarOverlay.PROGRESS);
        Component titulo = Component.translatable("evento.nova3." + id() + ".titulo").withStyle(ChatFormatting.GOLD);
        Component sub = Component.translatable("evento.nova3.competir.participan", participantes.size(), minutos);
        for (ServerPlayer j : Eventos.conectados.apply(s)) {
            barra.addPlayer(j);
            Eventos.titulo(j, titulo, sub, 10, 40, 10);
            j.sendSystemMessage(Component.translatable("evento.nova3." + id() + ".empieza", lanzador, minutos).withStyle(ChatFormatting.GOLD));
            if (sinPremios)
                j.sendSystemMessage(Component.translatable("evento.nova3.competir.sin_premios", Premio.minParticipantes()).withStyle(ChatFormatting.GRAY));
        }
        if (sinPremios && !Eventos.conectados.apply(s).contains(quien))
            quien.sendSystemMessage(Component.translatable("evento.nova3.competir.sin_premios", Premio.minParticipantes()).withStyle(ChatFormatting.GRAY));
        StringBuilder texto = new StringBuilder();
        for (int i = 0; i < 3; i++) texto.append(i == 0 ? "" : "; ").append(i + 1).append("º: ").append(premios[i].texto());
        List<String> nombres = quienes.stream().map(p -> p.nombre).toList();
        registro.accept("Evento: " + lanzador + " ha lanzado " + nombreRegistro() + " (" + minutos + " min). Participan: "
                + String.join(", ", nombres) + ". Premios: " + texto + (sinPremios ? " (sin premios: hay menos de " + Premio.minParticipantes()
                + " participantes)" : ""));
        return null;
    }

    @Override
    public boolean parar(ServerPlayer quien) {
        if (fase == Fase.NADA) return false;
        terminar(quien.server, "parada por " + quien.getGameProfile().getName());
        return true;
    }

    @Override
    public void alCerrar(MinecraftServer s) {
        if (fase != Fase.NADA) terminar(s, "cierre");
        espera = 0;
    }

    /** Se acaba: el resumen para todos, el registro y la espera para la siguiente. */
    protected void terminar(MinecraftServer s, String motivo) {
        if (barra != null) barra.removeAllPlayers();
        barra = null;
        boolean cierre = motivo.equals("cierre");
        fase = Fase.NADA;
        List<String> lineas = new ArrayList<>();
        for (int i = 0; i < podio.size(); i++) lineas.add((i + 1) + "º " + podio.get(i).nombre() + " (" + tiempo(podio.get(i).tics()) + ")");
        registro.accept("Evento: se acaba " + nombreRegistro() + " lanzada por " + lanzador + " (" + motivo + "). Podio: "
                + (lineas.isEmpty() ? "nadie" : String.join(", ", lineas)));
        if (!cierre) {
            Component titulo = podio.isEmpty() ? Component.translatable("evento.nova3.competir.sin_ganador").withStyle(ChatFormatting.GRAY)
                    : Component.translatable("evento.nova3.competir.gana", podio.get(0).nombre()).withStyle(ChatFormatting.GOLD);
            Component sub = Component.translatable("evento.nova3." + id() + ".fin");
            List<Component> resumen = new ArrayList<>();
            resumen.add(Component.translatable("evento.nova3." + id() + ".fin").withStyle(ChatFormatting.GOLD));
            for (int i = 0; i < podio.size(); i++)
                resumen.add(Component.translatable("evento.nova3.competir.puesto", i + 1, podio.get(i).nombre(), tiempo(podio.get(i).tics()))
                        .withStyle(i == 0 ? ChatFormatting.YELLOW : ChatFormatting.WHITE));
            if (podio.isEmpty()) resumen.add(Component.translatable("evento.nova3.competir.nadie_gana").withStyle(ChatFormatting.GRAY));
            for (ServerPlayer j : Eventos.conectados.apply(s)) {
                // quien está en el podio ve su puesto debajo (si acaba de llegar, este título pisa el suyo)
                Component suyo = sub;
                for (int i = 0; i < podio.size(); i++)
                    if (podio.get(i).id().equals(j.getUUID()))
                        suyo = Component.translatable("evento.nova3.competir.tu_puesto_tiempo", i + 1, tiempo(podio.get(i).tics()))
                                .withStyle(ChatFormatting.YELLOW);
                Eventos.titulo(j, titulo, suyo, 10, 70, 20);
                for (Component c : resumen) j.sendSystemMessage(c);
            }
        }
        alTerminar(s);
        participantes.clear();
        espera = cierre ? 0 : Config.SERVIDOR.entero(claveEspera()) * 20;
    }

    // ------------------------------------------------------------------ mientras dura

    @Override
    public void tic(MinecraftServer s) {
        boolean toca = pulso++ % CADA_MARCA == 0;
        if (fase == Fase.NADA) {
            if (espera > 0) espera--;
            if (toca) marcarParaAdmins(s);
            return;
        }
        vigilar(s);
        if (fase == Fase.CUENTA) {
            cuenta--;
            if (cuenta > 0 && cuenta % 20 == 0 && cuenta <= 60) {
                Component n = Component.literal(String.valueOf(cuenta / 20)).withStyle(ChatFormatting.YELLOW);
                for (ServerPlayer j : Eventos.conectados.apply(s)) {
                    Eventos.titulo(j, n, null, 0, 25, 5);
                    j.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.MASTER, 0.6F, 1.0F);
                }
            }
            if (cuenta <= 0) {
                fase = Fase.MARCHA;
                alSalir(s);
                if (fase == Fase.NADA) return;
                Component ya = Component.translatable("evento.nova3.cuenta.ya").withStyle(ChatFormatting.GREEN);
                for (ServerPlayer j : Eventos.conectados.apply(s)) {
                    Eventos.titulo(j, ya, null, 0, 30, 15);
                    j.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.MASTER, 0.8F, 1.0F);
                }
            }
        } else {
            tics++;
            quedan--;
            enMarcha(s);
            if (fase == Fase.NADA) return;
            if (quedan <= 0) {
                terminar(s, "tiempo");
                return;
            }
            if (completa()) {
                terminar(s, "completa");
                return;
            }
        }
        if (toca) marcar(s, quienesMiran(s), true);
        if (toca && barra != null) {
            barra.setName(textoBarra());
            barra.setProgress(Math.max(0F, Math.min(1F, quedan / (float) Math.max(1, total))));
            for (ServerPlayer j : Eventos.conectados.apply(s)) barra.addPlayer(j);
        }
    }

    /** Mira dónde está cada participante y si ha hecho algo que lo deja fuera. */
    private void vigilar(MinecraftServer s) {
        List<Movido> movidos = new ArrayList<>();
        for (Participante p : new ArrayList<>(participantes.values())) {
            if (fase == Fase.NADA) return;
            ServerPlayer j = Eventos.buscar.apply(s, p.id);
            boolean fuera = j == null || j.hasDisconnected();
            if (p.fuera != null) {
                if (p.avisar && !fuera) {
                    p.avisar = false;
                    j.sendSystemMessage(Component.translatable("evento.nova3.competir.fuera." + p.fuera).withStyle(ChatFormatting.RED));
                }
                continue;
            }
            if (fuera) {
                // quien se va un rato sigue dentro (al volver está donde lo dejó); más de un minuto, queda fuera
                if (!p.ganado && ++p.ausente > AUSENCIA) descalificar(p, null, "desconectado");
                continue;
            }
            p.ausente = 0;
            boolean otraDimension = j.level().dimension() != p.dimension;
            String motivo = null;
            if (Vanish.esta(j)) motivo = "vanish";
            else if (j.isSpectator() || j.isCreative()) motivo = "modo";
            else if (!puedeViajar() && (j.isDeadOrDying() || j != p.visto && p.visto.isDeadOrDying())) motivo = "murio";
            else if (otraDimension) {
                if (!puedeViajar()) motivo = "dimension";
            } else if (j == p.visto && j.position().distanceTo(p.donde) > SALTO) motivo = "teletransporte";
            if (motivo != null && !p.ganado) {
                descalificar(p, j, motivo);
                continue;
            }
            if (p.ganado) {
                p.ver(j);
                continue;
            }
            Vec3 antes = p.donde;
            p.ver(j);
            if (fase == Fase.CUENTA) alContar(s, p, j);
            else if (!otraDimension) movidos.add(new Movido(p, j, antes));
        }
        if (fase == Fase.MARCHA && !movidos.isEmpty()) moverse(s, movidos);
    }

    /**
     * Alguien se ha teletransportado de verdad (lo avisan los mixins de los teletransportes del juego: comandos, perlas,
     * fruta coral, cambiar de dimensión). Si participa y sigue dentro, queda fuera; salvo que lo esté llevando el propio
     * evento ({@link #llevarSinContar}).
     *
     * @param motivo {@code teletransporte} o {@code dimension}
     */
    public static void teletransportado(ServerPlayer j, String motivo) {
        if (j == llevando) return;
        for (Competicion c : TODAS) c.alTeletransportar(j, motivo);
    }

    private void alTeletransportar(ServerPlayer j, String motivo) {
        if (fase == Fase.NADA) return;
        Participante p = participantes.get(j.getUUID());
        if (p == null || !p.activo()) return;
        if (motivo.equals("dimension") && puedeViajar()) return;
        descalificar(p, j, motivo);
    }

    /** Teletransporta a alguien sin que cuente como trampa: lo hace el propio evento. */
    protected static void llevarSinContar(ServerPlayer j, Runnable llevar) {
        ServerPlayer antes = llevando;
        llevando = j;
        try {
            llevar.run();
        } finally {
            llevando = antes;
        }
    }

    /** @param j el jugador, o null si no está conectado (se le dice al volver) */
    protected void descalificar(Participante p, ServerPlayer j, String motivo) {
        p.fuera = motivo;
        if (j != null) j.sendSystemMessage(Component.translatable("evento.nova3.competir.fuera." + motivo).withStyle(ChatFormatting.RED));
        else p.avisar = true;
        registro.accept("Evento: " + p.nombre + " queda fuera de " + nombreRegistro() + " (" + motivo + ")");
    }

    /**
     * Alguien ha llegado (o ha encontrado un cofre): entra en el podio y, si es de los tres primeros, se lleva su premio.
     *
     * @return el puesto (1, 2, 3...)
     */
    protected int ganar(MinecraftServer s, Participante p, ServerPlayer j) {
        p.ganado = true;
        int puesto = podio.size() + 1;
        if (puesto <= 3) {
            podio.add(new Puesto(p.id, p.nombre, tics));
            long pagado = premios[puesto - 1].entregar(j, nombreRegistro(), puesto, lanzador);
            if (pagado > 0) DatosCompeticion.de(s).sumarDinero(lanzadorId, pagado);
        }
        registro.accept("Evento: " + p.nombre + " queda " + puesto + "º en " + nombreRegistro() + " (" + tiempo(tics) + ")");
        Eventos.titulo(j, Component.translatable("evento.nova3.competir.tu_puesto", puesto).withStyle(ChatFormatting.GOLD),
                Component.translatable("evento.nova3.competir.tu_tiempo", tiempo(tics)), 5, 50, 15);
        j.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 0.8F, 1.0F);
        return puesto;
    }

    /** Un mensaje en el chat para todos los conectados. */
    protected static void atodos(MinecraftServer s, MutableComponent c) {
        for (ServerPlayer j : Eventos.conectados.apply(s)) j.sendSystemMessage(c);
    }

    // ------------------------------------------------------------------ marcadores

    /** Los colores de la salida (azul claro: el blanco puro se confunde con el cielo), los puntos, la meta y los cofres. */
    private static final Vector3f[] COLORES = {new Vector3f(0.35F, 0.8F, 1F), new Vector3f(1F, 0.85F, 0.2F), new Vector3f(0.3F, 1F, 0.35F),
            new Vector3f(1F, 0.75F, 0.1F)};
    private static final float ESCALA = 1.2F;

    /** Sin evento en marcha, quien puede usar la sección ve lo que hay preparado si está cerca. */
    private void marcarParaAdmins(MinecraftServer s) {
        List<ServerPlayer> admins = new ArrayList<>();
        for (ServerPlayer j : Eventos.conectados.apply(s))
            if (Panel.puede(j, Panel.EVENTOS)) admins.add(j);
        if (!admins.isEmpty()) marcar(s, admins, false);
    }

    /** Con el evento en marcha, los marcadores son para los participantes que siguen dentro y los admins que miran. */
    private List<ServerPlayer> quienesMiran(MinecraftServer s) {
        List<ServerPlayer> l = new ArrayList<>();
        for (ServerPlayer j : Eventos.conectados.apply(s)) {
            Participante p = participantes.get(j.getUUID());
            if (p != null ? p.fuera == null : Panel.puede(j, Panel.EVENTOS)) l.add(j);
        }
        return l;
    }

    /**
     * Los marcadores: un haz de partículas en la salida, los puntos y la meta, y un brillo (que solo se ve de cerca: es
     * una búsqueda) en los cofres. Para que no pese ni tape: {@link #ALTURAS} alturas cada {@link #CADA_MARCA} tics, sin
     * forzar a menos de {@link #SIN_FORZAR} bloques (no hace falta), nada a más de {@link #LEJOS}, y a quien está encima
     * de una marca no le sale nada a la altura de los ojos.
     */
    private void marcar(MinecraftServer s, List<ServerPlayer> aQuien, boolean deLejos) {
        for (Marca m : marcas(s)) {
            if (m.hecho()) continue;
            ServerLevel l = s.getLevel(m.sitio().dimension());
            if (l == null) continue;
            double x = m.sitio().pos().getX() + 0.5D, y = m.sitio().pos().getY(), z = m.sitio().pos().getZ() + 0.5D;
            for (ServerPlayer j : aQuien) {
                if (j.level() != l) continue;
                double dx = x - j.getX(), dz = z - j.getZ(), horizontal = Math.sqrt(dx * dx + dz * dz);
                double distancia = Math.sqrt(dx * dx + dz * dz + (y - j.getY()) * (y - j.getY()));
                if (distancia > (deLejos ? LEJOS : 64.0D)) continue;
                boolean forzar = distancia > SIN_FORZAR;
                if (m.tipo() == COFRE) {
                    // durante la búsqueda, solo el brillo y solo de cerca (antes del «¡Ya!» no hay cofre: nada)
                    if (fase == Fase.MARCHA) {
                        if (distancia <= SIN_FORZAR) particulas(j, ParticleTypes.WAX_ON, false, x, y + 0.6D, z, 3, 0.4D, 0.4D, 0.4D, 0.0D);
                        continue;
                    }
                    if (fase != Fase.NADA) continue;
                }
                boolean encima = horizontal < 2.0D;
                double ojos = j.getEyeY();
                DustParticleOptions polvo = new DustParticleOptions(COLORES[m.tipo()], ESCALA);
                int alturas = m.tipo() == COFRE ? 4 : ALTURAS;
                for (int k = 0; k < alturas; k++) {
                    double h = y + 0.5D + k * 2.0D;
                    if (encima && tapa(h, ojos)) continue;
                    particulas(j, polvo, forzar, x, h, z, 2, 0.05D, 0.3D, 0.05D, 0.0D);
                }
                if (m.tipo() == META) {
                    double h = y + 3.0D;
                    if (encima && tapa(h, ojos)) h = ojos + LIBRE_ARRIBA + 1.0D;
                    particulas(j, ParticleTypes.END_ROD, forzar, x, h, z, 2, 0.6D, 0.2D, 0.6D, 0.01D);
                }
            }
        }
    }

    /** Si una partícula a esa altura (con lo que se mueve: un bloque arriba o abajo) caería delante de los ojos. */
    private static boolean tapa(double altura, double ojos) {
        return altura + 1.0D > ojos - LIBRE_ABAJO && altura - 1.0D < ojos + LIBRE_ARRIBA;
    }

    private static void particulas(ServerPlayer j, ParticleOptions p, boolean forzar, double x, double y, double z, int n,
                                   double dx, double dy, double dz, double velocidad) {
        Eventos.salida.accept(j, new ClientboundLevelParticlesPacket(p, forzar, x, y, z, (float) dx, (float) dy, (float) dz, (float) velocidad, n));
    }

    // ------------------------------------------------------------------ lo que ve el panel

    @Override
    public void estado(FriendlyByteBuf b) {
        b.writeVarInt(fase.ordinal());
        b.writeVarInt(quedan);
        b.writeVarInt(total);
        b.writeVarInt(cuenta);
        b.writeVarInt(espera);
        b.writeVarInt(maxMinutos());
        b.writeVarInt(Premio.maxObjetos());
        b.writeVarInt(Premio.maxDinero());
        List<Item> permitidos = Premio.permitidos();
        b.writeVarInt(permitidos.size());
        for (Item o : permitidos) b.writeUtf(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(o).toString());
        b.writeVarInt(participantes.size());
        b.writeVarInt((int) participantes.values().stream().filter(p -> p.fuera != null).count());
        b.writeVarInt(podio.size());
        for (Puesto p : podio) {
            b.writeUtf(p.nombre());
            b.writeVarInt(p.tics());
        }
        MinecraftServer s = Panel.servidor();
        List<Marca> marcas = s == null ? List.of() : marcas(s);
        b.writeVarInt(marcas.size());
        for (Marca m : marcas) {
            b.writeVarInt(m.tipo());
            b.writeUtf(m.sitio().dimension().location().toString());
            b.writeBlockPos(m.sitio().pos());
            b.writeBoolean(m.hecho());
        }
    }

    @Override
    public int firma() {
        MinecraftServer s = Panel.servidor();
        long fuera = participantes.values().stream().filter(p -> p.fuera != null).count();
        return Objects.hash(fase, (quedan + 19) / 20, (espera + 19) / 20, participantes.size(), fuera, podio,
                s == null ? 0 : marcas(s), Config.SERVIDOR.texto(Premio.PERMITIDOS), Premio.maxObjetos(), Premio.maxDinero(), maxMinutos());
    }
}
