package com.nova3.pociones;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Gigante y enano. 1.20.1 no tiene atributo de escala: el tamaño es el que dice el estado sincronizado
 * ({@link EstadoPociones}), y de él salen la caja de choque ({@code getDimensions}), la altura de los ojos, el paso, el
 * salto, el alcance, la cámara y el dibujo (en los mixins). Así los dos lados ven siempre lo mismo.
 *
 * <p><b>Nunca atascado.</b> El tamaño que se quiere sale de los efectos, pero el que se tiene solo cambia si cabe:
 * encoger cabe siempre (la caja nueva está dentro de la vieja); para crecer (beber gigante, o que se acabe el enano) se
 * mira si cabe ahí y, si no, se busca un sitio libre a unos pocos bloques y se le lleva. Si no hay ninguno, se queda
 * como está y se le avisa, y vuelve a intentarlo en cada tic: el enano que acaba en un túnel sigue siendo pequeño hasta
 * que salga. Por si acaso, justo después de cambiar no le hace daño estar dentro de un bloque.
 */
public final class Tamanos {

    private Tamanos() {}

    /** Hasta dónde llega el tamaño en pasos: ×3 y ×⅓. */
    public static final int MAX_PASOS = 2;
    /** Hasta cuántos bloques (en horizontal) se busca un sitio donde quepa. Solo se cambia en las pruebas. */
    public static int radioSitio = 3;
    /** Cuántos tics después de un cambio no le hace daño estar dentro de un bloque. */
    public static final int GRACIA = 40;

    /** La escala de esos pasos: 1, ×2, ×3, ×½, ×⅓. */
    public static float escala(int pasos) {
        if (pasos > 0) return 1 + pasos;
        if (pasos < 0) return 1.0F / (1 - pasos);
        return 1.0F;
    }

    /** La escala que tiene ahora (la del estado sincronizado). */
    public static float escala(LivingEntity e) {
        return escala(EstadoPociones.pasos(EstadoPociones.de(e)));
    }

    /** Los pasos que le dan sus efectos (gigante suma, enano resta). */
    public static int deseados(LivingEntity e) {
        int p = 0;
        MobEffectInstance g = e.getEffect(Pociones.GIGANTE.efecto), n = e.getEffect(Pociones.ENANO.efecto);
        if (g != null && Pociones.GIGANTE.activa()) p += Math.min(MAX_PASOS, g.getAmplifier() + 1);
        if (n != null && Pociones.ENANO.activa()) p -= Math.min(MAX_PASOS, n.getAmplifier() + 1);
        return Mth.clamp(p, -MAX_PASOS, MAX_PASOS);
    }

    /**
     * Decide el tamaño de este tic: el que quiere si cabe (llevándole a un sitio libre si hace falta) y, si no, el que
     * tenía. Solo en el servidor.
     *
     * @return los pasos que tiene que tener
     */
    static int decidir(LivingEntity e, ServerLevel nivel, int actuales) {
        int quiere = deseados(e);
        if (quiere == actuales) return actuales;
        float ahora = escala(actuales), luego = escala(quiere);
        if (luego > ahora && !cabe(e, ahora, luego, e.position())) {
            Vec3 sitio = buscarSitio(e, ahora, luego);
            if (sitio == null) {
                avisarNoCabe(e);
                return actuales;
            }
            mover(e, nivel, sitio);
        }
        DatosPociones.de(e).cambioTamano = nivel.getGameTime();
        nivel.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + 0.2D, e.getZ(), 12 + 6 * Math.abs(quiere),
                e.getBbWidth() * luego / ahora * 0.4D, 0.1D, e.getBbWidth() * luego / ahora * 0.4D, 0.04D);
        return quiere;
    }

    /** Las posturas con las que podría quedarse: un jugador se agacha o se arrastra solo si no cabe de pie. */
    private static List<Pose> posturas(LivingEntity e) {
        return e instanceof Player ? List.of(Pose.STANDING, Pose.CROUCHING, Pose.SWIMMING) : List.of(e.getPose());
    }

    /** La caja que tendría ahí con esa escala y esa postura. */
    private static AABB caja(LivingEntity e, float ahora, float luego, Pose postura, Vec3 donde) {
        EntityDimensions d = e.getDimensions(postura).scale(luego / ahora);
        return d.makeBoundingBox(donde);
    }

    /** Si con esa escala cabe ahí (de pie o, si es un jugador, agachado o arrastrándose). */
    public static boolean cabe(LivingEntity e, float ahora, float luego, Vec3 donde) {
        for (Pose postura : posturas(e))
            if (e.level().noCollision(e, caja(e, ahora, luego, postura, donde).deflate(1.0E-7D))) return true;
        return false;
    }

    /** El sitio libre más cercano (a pocos bloques) donde cabe con esa escala, mejor con suelo debajo; o null. */
    static Vec3 buscarSitio(LivingEntity e, float ahora, float luego) {
        BlockPos base = e.blockPosition();
        List<Vec3> sitios = new ArrayList<>();
        for (int dy : new int[]{0, 1, -1, 2, 3})
            for (int dx = -radioSitio; dx <= radioSitio; dx++)
                for (int dz = -radioSitio; dz <= radioSitio; dz++)
                    sitios.add(new Vec3(base.getX() + dx + 0.5D, base.getY() + dy, base.getZ() + dz + 0.5D));
        Vec3 aqui = e.position();
        sitios.sort(Comparator.comparingDouble(aqui::distanceToSqr));
        Vec3 sinSuelo = null;
        for (Vec3 s : sitios) {
            if (!cabe(e, ahora, luego, s)) continue;
            // con suelo debajo: la caja bajada un poco ya choca con algo
            boolean suelo = !e.level().noCollision(e, caja(e, ahora, luego, e.getPose(), s).move(0.0D, -0.6D, 0.0D).deflate(1.0E-7D));
            if (suelo) return s;
            if (sinSuelo == null) sinSuelo = s;
        }
        return sinSuelo;
    }

    private static void mover(LivingEntity e, ServerLevel nivel, Vec3 sitio) {
        if (e instanceof ServerPlayer j) j.teleportTo(nivel, sitio.x, sitio.y, sitio.z, j.getYRot(), j.getXRot());
        else e.teleportTo(sitio.x, sitio.y, sitio.z);
    }

    private static void avisarNoCabe(LivingEntity e) {
        DatosPociones d = DatosPociones.de(e);
        long ahora = e.level().getGameTime();
        if (!(e instanceof ServerPlayer j) || ahora - d.avisoNoCabe < 60) return;
        d.avisoNoCabe = ahora;
        j.displayClientMessage(Component.translatable("pociones.nova3.no_cabes"), true);
    }
}
