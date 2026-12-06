package com.nova3.admin.eventos.carrera;

import com.nova3.admin.eventos.Eventos;
import com.nova3.config.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * La búsqueda del tesoro: los admins colocan cofres del tesoro ({@link CofreTesoro}) desde el panel y, al lanzarla,
 * gana quien abre primero cada uno. Cada participante puede encontrar uno (así hay para más gente); cada cofre da su
 * premio una sola vez y desaparece al encontrarlo. Los tres primeros en encontrar uno se llevan los premios de los
 * tres puestos. Se acaba al encontrarse todos, si ya nadie puede encontrar más, al agotarse el tiempo o si se para.
 *
 * <p>Quien colocó un cofre no participa (sabe dónde está). El cofre solo cuenta si se abre de verdad (clic derecho, que
 * el servidor recibe) y desde el alcance de la mano ({@link #ALCANCE}, contado por el servidor). Si un cofre se rompe
 * durante la búsqueda, deja de contar. Opcional: cada cierto tiempo, a cada uno le sale en la barra de acción si está
 * «caliente» o «frío» respecto al cofre más cercano. Los admins pueden mandar pistas desde el panel.
 */
public final class Busqueda extends Competicion {

    public static final String ID = "busqueda";
    public static final Busqueda EVENTO = new Busqueda();
    /** Lo que devuelve {@link #abrir} cuando el cofre es suyo. */
    public static final String ENCONTRADO = "evento.nova3.busqueda.encontrado";
    /** Cuántos cofres puede haber, desde cuán lejos (del ojo al centro del cofre) se pueden abrir y lo que mide una pista. */
    public static final int MAX_COFRES = 10, MAX_PISTA = 64;
    public static final double ALCANCE = 5.0D;
    /** Tics entre dos pistas. */
    public static final int ESPERA_PISTA = 100;

    static final String PISTA_CADA = "eventos.busqueda.caliente_cada";

    /** Los cofres que cuentan en esta búsqueda y quién ha encontrado cada uno (null: nadie todavía). */
    private final Map<DatosCompeticion.Sitio, String> cofres = new LinkedHashMap<>();
    private int ultimaPista = -ESPERA_PISTA;
    /** Mientras el propio evento quita un cofre encontrado (para que no cuente como roto). */
    private boolean quitando;

    private Busqueda() {}

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int orden() {
        return 40;
    }

    @Override
    void alRegistrar() {
        super.alRegistrar();
        Config.SERVIDOR.definirEntero(PISTA_CADA, 60, 10, 600,
                "Búsqueda del tesoro: cada cuántos segundos sale «caliente / frío» (si se lanza con esa opción)");
    }

    @Override
    protected String nombreRegistro() {
        return "la búsqueda del tesoro";
    }

    @Override
    protected boolean puedeViajar() {
        return true;
    }

    @Override
    protected BossEvent.BossBarColor colorBarra() {
        return BossEvent.BossBarColor.YELLOW;
    }

    @Override
    protected Component textoBarra() {
        return Component.translatable("evento.nova3.busqueda.barra", tiempo(quedan), encontrados(), cofres.size());
    }

    private int encontrados() {
        return (int) cofres.values().stream().filter(v -> v != null).count();
    }

    /** Si el cofre de ese sitio sigue en su sitio (si su trozo de mundo no está cargado, se carga). */
    private static boolean sigue(MinecraftServer s, DatosCompeticion.Sitio sitio) {
        ServerLevel l = s.getLevel(sitio.dimension());
        return l != null && l.getBlockState(sitio.pos()).getBlock() instanceof CofreTesoro;
    }

    @Override
    protected String preparar(MinecraftServer s) {
        DatosCompeticion d = DatosCompeticion.de(s);
        // los que ya no están (se rompieron sin que nadie se enterara) se olvidan
        for (DatosCompeticion.Cofre c : d.cofres())
            if (!sigue(s, c.sitio())) d.quitarCofre(c.sitio());
        return d.cofres.isEmpty() ? "evento.nova3.busqueda.sin_cofres" : null;
    }

    @Override
    protected boolean puedeParticipar(ServerPlayer j) {
        for (DatosCompeticion.Cofre c : DatosCompeticion.de(j.server).cofres)
            if (c.puesto().equals(j.getUUID())) return false;
        return true;
    }

    @Override
    protected void alEmpezar(MinecraftServer s) {
        cofres.clear();
        for (DatosCompeticion.Cofre c : DatosCompeticion.de(s).cofres) cofres.put(c.sitio(), null);
    }

    @Override
    protected boolean completa() {
        if (encontrados() >= cofres.size()) return true;
        for (Participante p : participantes.values())
            if (p.activo()) return false;
        return true;
    }

    @Override
    protected void alTerminar(MinecraftServer s) {
        cofres.clear();
    }

    @Override
    public List<Marca> marcas(MinecraftServer s) {
        List<Marca> l = new ArrayList<>();
        if (fase != Fase.NADA) {
            cofres.forEach((sitio, quien) -> l.add(new Marca(COFRE, sitio, quien != null)));
            return l;
        }
        for (DatosCompeticion.Cofre c : DatosCompeticion.de(s).cofres) l.add(new Marca(COFRE, c.sitio(), false));
        return l;
    }

    // ------------------------------------------------------------------ abrir un cofre

    /**
     * Alguien ha abierto (clic derecho) el cofre de ese sitio.
     *
     * @return {@link #ENCONTRADO} si era para él; si no, la clave de por qué no
     */
    public String abrir(ServerPlayer j, BlockPos pos) {
        DatosCompeticion.Sitio sitio = new DatosCompeticion.Sitio(j.level().dimension(), pos.immutable());
        if (fase == Fase.NADA || !cofres.containsKey(sitio)) return "evento.nova3.busqueda.no_hay";
        if (cofres.get(sitio) != null) return "evento.nova3.busqueda.ya_encontrado";
        if (fase == Fase.CUENTA) return "evento.nova3.busqueda.aun_no";
        Participante p = participantes.get(j.getUUID());
        if (p == null) return "evento.nova3.busqueda.no_participas";
        if (p.fuera != null) return "evento.nova3.busqueda.fuera";
        if (p.ganado) return "evento.nova3.busqueda.ya_tienes";
        // el alcance lo cuenta el servidor, desde los ojos que él sabe que tiene el jugador
        if (j.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > ALCANCE * ALCANCE) return "evento.nova3.busqueda.lejos";
        if (!(j.level().getBlockState(pos).getBlock() instanceof CofreTesoro)) return "evento.nova3.busqueda.no_hay";

        cofres.put(sitio, p.nombre);
        DatosCompeticion d = DatosCompeticion.de(j.server);
        d.quitarCofre(sitio);
        ServerLevel l = j.serverLevel();
        quitando = true;
        try {
            l.removeBlock(pos, false);
        } finally {
            quitando = false;
        }
        Vec3 c = Vec3.atCenterOf(pos);
        l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, c.x, c.y, c.z, 40, 0.4D, 0.6D, 0.4D, 0.3D);
        l.playSound(null, pos, SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.BLOCKS, 1.0F, 1.0F);
        int puesto = ganar(j.server, p, j);
        atodos(j.server, Component.translatable("evento.nova3.busqueda.alguien", p.nombre, encontrados(), cofres.size(), tiempo(tics), puesto)
                .withStyle(ChatFormatting.YELLOW));
        return ENCONTRADO;
    }

    /** El cofre de ese sitio ya no está (lo han roto o lo ha quitado un admin): deja de contar. */
    public void quitado(ServerLevel l, BlockPos pos) {
        if (quitando) return;
        DatosCompeticion.Sitio sitio = new DatosCompeticion.Sitio(l.dimension(), pos.immutable());
        DatosCompeticion.de(l.getServer()).quitarCofre(sitio);
        if (fase == Fase.NADA || !cofres.containsKey(sitio) || cofres.get(sitio) != null) return;
        cofres.remove(sitio);
        registro.accept("Evento: un cofre del tesoro en " + pos.toShortString() + " se ha roto durante la búsqueda y deja de contar");
        if (cofres.isEmpty() || encontrados() >= cofres.size()) terminar(l.getServer(), "sin cofres");
    }

    // ------------------------------------------------------------------ mientras dura

    @Override
    protected void enMarcha(MinecraftServer s) {
        int cada = Config.SERVIDOR.entero(PISTA_CADA) * 20;
        if (!opcion || cada <= 0 || tics % cada != 0) return;
        for (Participante p : participantes.values()) {
            if (!p.activo()) continue;
            ServerPlayer j = Eventos.buscar.apply(s, p.id);
            if (j == null) continue;
            double mejor = Double.MAX_VALUE;
            for (Map.Entry<DatosCompeticion.Sitio, String> e : cofres.entrySet())
                if (e.getValue() == null && e.getKey().dimension() == j.level().dimension())
                    mejor = Math.min(mejor, Math.sqrt(j.position().distanceToSqr(Vec3.atCenterOf(e.getKey().pos()))));
            j.displayClientMessage(Component.translatable("evento.nova3.busqueda.calor." + calor(mejor)), true);
        }
    }

    /** Cómo de cerca está, en palabras: 0 (quemas) a 4 (helado). */
    public static int calor(double distancia) {
        return distancia < 10 ? 0 : distancia < 30 ? 1 : distancia < 80 ? 2 : distancia < 200 ? 3 : 4;
    }

    // ------------------------------------------------------------------ desde el panel

    /**
     * Pone un cofre donde mira ese admin (el hueco delante del bloque que mira, si está al alcance) o, si no mira a
     * nada cerca, donde tiene los pies. @return null si se ha puesto; si no, la clave del motivo
     */
    public String poner(ServerPlayer quien) {
        if (fase != Fase.NADA) return "evento.nova3.competir.ya_hay";
        DatosCompeticion d = DatosCompeticion.de(quien.server);
        if (d.cofres.size() >= MAX_COFRES) return "evento.nova3.busqueda.muchos";
        ServerLevel l = quien.serverLevel();
        HitResult mira = quien.pick(5.0D, 1.0F, false);
        BlockPos pos = mira instanceof BlockHitResult b && mira.getType() == HitResult.Type.BLOCK ? b.getBlockPos().relative(b.getDirection())
                : quien.blockPosition();
        BlockState antes = l.getBlockState(pos);
        if (!l.isInWorldBounds(pos) || !antes.canBeReplaced() || !antes.getFluidState().isEmpty()) return "evento.nova3.busqueda.no_cabe";
        Direction hacia = quien.getDirection().getOpposite();
        l.setBlock(pos, Competiciones.COFRE.defaultBlockState().setValue(CofreTesoro.FACING, hacia), 3);
        d.cofres.add(new DatosCompeticion.Cofre(new DatosCompeticion.Sitio(l.dimension(), pos.immutable()), quien.getUUID()));
        d.setDirty();
        registro.accept("Evento: " + quien.getGameProfile().getName() + " ha puesto un cofre del tesoro en " + pos.toShortString()
                + " (" + l.dimension().location() + ")");
        return null;
    }

    /** Quita los cofres: todos, o el más cercano a ese admin en su dimensión. @return cuántos ha quitado */
    public int quitar(ServerPlayer quien, boolean todos) {
        if (fase != Fase.NADA) return 0;
        DatosCompeticion d = DatosCompeticion.de(quien.server);
        List<DatosCompeticion.Cofre> cuales = new ArrayList<>();
        if (todos) cuales.addAll(d.cofres);
        else {
            DatosCompeticion.Cofre cerca = null;
            double mejor = Double.MAX_VALUE;
            for (DatosCompeticion.Cofre c : d.cofres) {
                if (c.sitio().dimension() != quien.level().dimension()) continue;
                double dd = quien.position().distanceToSqr(Vec3.atCenterOf(c.sitio().pos()));
                if (dd < mejor) {
                    mejor = dd;
                    cerca = c;
                }
            }
            if (cerca != null) cuales.add(cerca);
        }
        for (DatosCompeticion.Cofre c : cuales) {
            ServerLevel l = quien.server.getLevel(c.sitio().dimension());
            if (l != null && l.getBlockState(c.sitio().pos()).getBlock() instanceof CofreTesoro) l.removeBlock(c.sitio().pos(), false);
            d.quitarCofre(c.sitio());
        }
        if (!cuales.isEmpty())
            registro.accept("Evento: " + quien.getGameProfile().getName() + " ha quitado " + cuales.size() + " cofre(s) del tesoro");
        return cuales.size();
    }

    /** Manda una pista a todos. @return null si se ha mandado; si no, la clave del motivo */
    public String pista(ServerPlayer quien, String texto) {
        if (fase == Fase.NADA) return "evento.nova3.busqueda.sin_busqueda";
        int ahora = quien.server.getTickCount();
        if (ahora - ultimaPista >= 0 && ahora - ultimaPista < ESPERA_PISTA) return "evento.nova3.busqueda.pista_espera";
        ultimaPista = ahora;
        Component c = Component.translatable("evento.nova3.busqueda.pista_chat", texto).withStyle(ChatFormatting.AQUA);
        for (ServerPlayer j : Eventos.conectados.apply(quien.server)) {
            j.sendSystemMessage(c);
            j.displayClientMessage(Component.literal(texto).withStyle(ChatFormatting.AQUA), true);
        }
        registro.accept("Evento: " + quien.getGameProfile().getName() + " ha mandado la pista «" + texto + "»");
        return null;
    }

    @Override
    public void alCerrar(MinecraftServer s) {
        super.alCerrar(s);
        ultimaPista = -ESPERA_PISTA;
    }

    /** Si ese participante ya ha encontrado un cofre. */
    public boolean haEncontrado(UUID id) {
        Participante p = participantes.get(id);
        return p != null && p.ganado;
    }
}
