package com.nova3.admin.eventos.carrera;

import com.nova3.admin.eventos.Eventos;
import com.nova3.config.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * La carrera: los admins marcan desde el panel la salida, la meta y, si quieren, puntos de control en orden (donde
 * están en ese momento). Gana el primero en pasar por la salida, los puntos en orden y la meta; los tres primeros se
 * llevan los premios. Un punto cuenta si el jugador pasa a menos de {@code eventos.carrera.radio} bloques (mirando el
 * camino entre un tic y el siguiente, para que ir rápido no lo salte); si dos llegan en el mismo tic, gana quien cruzó
 * antes dentro de ese tic. Opcional: llevar a todos a la salida al lanzarla (y no dejar que se alejen durante la cuenta
 * del principio); sin esa opción, solo participa quien está en la dimensión del recorrido.
 *
 * <p>Se acaba cuando hay tres en el podio, cuando ya no queda nadie corriendo, al agotarse el tiempo o si se para.
 * Quien se teletransporta, cambia de dimensión o muere y reaparece queda fuera.
 */
public final class Carrera extends Competicion {

    public static final String ID = "carrera";
    public static final Carrera EVENTO = new Carrera();
    /** Cuántos puntos de control caben entre la salida y la meta. */
    public static final int MAX_PUNTOS = 8;

    static final String RADIO = "eventos.carrera.radio";

    private List<DatosCompeticion.Sitio> ruta = List.of();

    private Carrera() {}

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int orden() {
        return 50;
    }

    @Override
    void alRegistrar() {
        super.alRegistrar();
        Config.SERVIDOR.definirEntero(RADIO, 3, 1, 10, "Carrera: a cuántos bloques de un punto (o de la meta) hay que pasar para que cuente");
    }

    @Override
    protected String nombreRegistro() {
        return "la carrera";
    }

    @Override
    protected boolean puedeViajar() {
        return false;
    }

    @Override
    protected BossEvent.BossBarColor colorBarra() {
        return BossEvent.BossBarColor.GREEN;
    }

    @Override
    protected Component textoBarra() {
        return Component.translatable("evento.nova3.carrera.barra", tiempo(quedan), podio.size());
    }

    @Override
    protected String preparar(MinecraftServer s) {
        DatosCompeticion d = DatosCompeticion.de(s);
        if (d.salida == null || d.meta == null) return "evento.nova3.carrera.sin_ruta";
        for (DatosCompeticion.Sitio p : d.ruta())
            if (p.dimension() != d.salida.dimension() || s.getLevel(p.dimension()) == null) return "evento.nova3.carrera.dimension";
        return null;
    }

    @Override
    protected boolean puedeParticipar(ServerPlayer j, boolean opcion) {
        DatosCompeticion.Sitio salida = DatosCompeticion.de(j.server).salida();
        return opcion || salida != null && j.level().dimension() == salida.dimension();
    }

    @Override
    protected void alEmpezar(MinecraftServer s) {
        ruta = DatosCompeticion.de(s).ruta();
        if (!opcion) return;
        // todos a la salida (sin que cuente como teletransporte: lo hace el evento)
        for (Participante p : participantes.values()) {
            ServerPlayer j = Eventos.buscar.apply(s, p.id);
            if (j != null) llevar(s, p, j);
        }
    }

    private void llevar(MinecraftServer s, Participante p, ServerPlayer j) {
        DatosCompeticion.Sitio salida = ruta.get(0);
        ServerLevel l = s.getLevel(salida.dimension());
        if (l == null) return;
        Vec3 c = Vec3.atBottomCenterOf(salida.pos());
        llevarSinContar(j, () -> j.teleportTo(l, c.x, c.y, c.z, j.getYRot(), j.getXRot()));
        p.ver(j);
    }

    @Override
    protected void alContar(MinecraftServer s, Participante p, ServerPlayer j) {
        if (!opcion) return;
        Vec3 salida = Vec3.atBottomCenterOf(ruta.get(0).pos());
        // nadie sale antes de tiempo
        if (j.level().dimension() != ruta.get(0).dimension() || horizontal(j.position(), salida) > 3.0D) llevar(s, p, j);
    }

    private static double horizontal(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Quien llega a la meta en este tic y en qué momento del tic (0: al empezar, 1: al acabar). */
    private record Llegada(Participante p, ServerPlayer j, double t) {}

    @Override
    protected void moverse(MinecraftServer s, List<Movido> movidos) {
        double radio = Config.SERVIDOR.entero(RADIO);
        List<Llegada> llegadas = new ArrayList<>();
        for (Movido m : movidos) {
            Participante p = m.p();
            ServerPlayer j = m.j();
            Vec3 ahora = j.position();
            while (p.progreso < ruta.size()) {
                DatosCompeticion.Sitio punto = ruta.get(p.progreso);
                double t = punto.dimension() != j.level().dimension() ? -1.0D : cruce(m.antes(), ahora, Vec3.atBottomCenterOf(punto.pos()), radio);
                if (t < 0.0D) break;
                p.progreso++;
                if (p.progreso == ruta.size()) {
                    llegadas.add(new Llegada(p, j, t));
                    break;
                }
                // la salida no se cuenta como punto
                if (p.progreso > 1) {
                    j.displayClientMessage(Component.translatable("evento.nova3.carrera.punto", p.progreso - 1, ruta.size() - 2)
                            .withStyle(ChatFormatting.GREEN), true);
                    j.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.MASTER, 0.8F, 1.4F);
                }
            }
        }
        // dos en el mismo tic: primero quien cruzó antes dentro del tic
        llegadas.sort(Comparator.comparingDouble(Llegada::t));
        for (Llegada l : llegadas) {
            if (fase == Fase.NADA) return;
            int puesto = ganar(s, l.p(), l.j());
            atodos(s, Component.translatable("evento.nova3.carrera.llega", l.p().nombre, puesto, tiempo(tics)).withStyle(ChatFormatting.YELLOW));
        }
    }

    /**
     * Si el camino de {@code a} a {@code b} pasa cerca del punto (a menos de {@code radio} en horizontal y con una
     * diferencia de altura no mayor que el radio más dos bloques), y cuándo: el momento del camino (0 en {@code a}, 1 en
     * {@code b}) en que está más cerca del punto, o -1 si no pasa cerca.
     */
    public static double cruce(Vec3 a, Vec3 b, Vec3 punto, double radio) {
        double dx = b.x - a.x, dz = b.z - a.z, largo = dx * dx + dz * dz;
        double t = largo < 1.0E-6D ? 1.0D : Math.max(0.0D, Math.min(1.0D, ((punto.x - a.x) * dx + (punto.z - a.z) * dz) / largo));
        double x = a.x + dx * t, y = a.y + (b.y - a.y) * t, z = a.z + dz * t;
        double hx = x - punto.x, hz = z - punto.z;
        return hx * hx + hz * hz <= radio * radio && Math.abs(y - punto.y) <= radio + 2.0D ? t : -1.0D;
    }

    @Override
    protected boolean completa() {
        if (podio.size() >= 3) return true;
        for (Participante p : participantes.values())
            if (p.activo()) return false;
        return true;
    }

    @Override
    protected void alTerminar(MinecraftServer s) {
        ruta = List.of();
    }

    @Override
    public List<Marca> marcas(MinecraftServer s) {
        List<DatosCompeticion.Sitio> r = fase == Fase.NADA ? DatosCompeticion.de(s).ruta() : ruta;
        DatosCompeticion d = DatosCompeticion.de(s);
        List<Marca> l = new ArrayList<>();
        for (int i = 0; i < r.size(); i++) {
            DatosCompeticion.Sitio sitio = r.get(i);
            int tipo = sitio.equals(d.salida) && i == 0 ? SALIDA : i == r.size() - 1 && sitio.equals(d.meta) ? META : PUNTO;
            if (fase != Fase.NADA) tipo = i == 0 ? SALIDA : i == r.size() - 1 ? META : PUNTO;
            l.add(new Marca(tipo, sitio, false));
        }
        return l;
    }

    /** Hasta qué punto del recorrido ha llegado ese participante (0: ni la salida). */
    public int progreso(java.util.UUID id) {
        Participante p = participantes.get(id);
        return p == null ? -1 : p.progreso;
    }

    // ------------------------------------------------------------------ desde el panel

    /**
     * Marca la salida ({@link #SALIDA}), un punto de control más ({@link #PUNTO}) o la meta ({@link #META}) donde
     * está ese admin. @return null si se ha hecho; si no, la clave del motivo
     */
    public String marcar(ServerPlayer quien, int tipo) {
        if (fase != Fase.NADA) return "evento.nova3.competir.ya_hay";
        if (tipo != SALIDA && tipo != PUNTO && tipo != META) return "evento.nova3.carrera.no_vale";
        DatosCompeticion d = DatosCompeticion.de(quien.server);
        DatosCompeticion.Sitio aqui = new DatosCompeticion.Sitio(quien.level().dimension(), quien.blockPosition().immutable());
        for (DatosCompeticion.Sitio p : d.ruta())
            if (p.dimension() != aqui.dimension()) return "evento.nova3.carrera.dimension";
        if (tipo == PUNTO && d.puntos.size() >= MAX_PUNTOS) return "evento.nova3.carrera.muchos";
        if (tipo == SALIDA) d.salida = aqui;
        else if (tipo == META) d.meta = aqui;
        else d.puntos.add(aqui);
        d.setDirty();
        BlockPos p = aqui.pos();
        registro.accept("Evento: " + quien.getGameProfile().getName() + " ha marcado " + (tipo == SALIDA ? "la salida" : tipo == META ? "la meta"
                : "el punto " + d.puntos.size()) + " de la carrera en " + p.toShortString() + " (" + aqui.dimension().location() + ")");
        return null;
    }

    /** Borra el recorrido entero. @return si había algo que borrar */
    public boolean borrar(ServerPlayer quien) {
        if (fase != Fase.NADA) return false;
        DatosCompeticion d = DatosCompeticion.de(quien.server);
        if (d.ruta().isEmpty()) return false;
        d.puntos.clear();
        d.salida = d.meta = null;
        d.setDirty();
        registro.accept("Evento: " + quien.getGameProfile().getName() + " ha borrado el recorrido de la carrera");
        return true;
    }
}
