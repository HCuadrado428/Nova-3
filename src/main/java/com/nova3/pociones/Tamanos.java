package com.nova3.pociones;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleSupplier;

/**
 * Gigante y enano. 1.20.1 no tiene atributo de escala: el tamaño es el que dice el estado sincronizado
 * ({@link EstadoPociones}), y de él salen la caja de choque ({@code getDimensions}), la altura de los ojos, el paso, el
 * salto, el alcance, la cámara y el dibujo (en los mixins). Así los dos lados ven siempre lo mismo.
 *
 * <p><b>Nunca atascado.</b> El tamaño que se quiere sale de los efectos, pero el que se tiene solo cambia si cabe:
 * encoger cabe siempre (la caja nueva está dentro de la vieja); para crecer (beber gigante, o que se acabe el enano) se
 * mira si cabe ahí y, si no, se busca un sitio libre a unos pocos bloques, al que se llegue por aire desde donde está
 * (nunca al otro lado de una pared) y que no sea peligroso, y se le lleva. Si no hay ninguno, se queda como está y se
 * le avisa; mira en cada tic si ya cabe donde está y vuelve a buscar sitio cada segundo: el enano que acaba en un túnel sigue siendo pequeño hasta
 * que salga. Por si acaso, justo después de cambiar no le hace daño estar dentro de un bloque.
 */
public final class Tamanos {

    private Tamanos() {}

    /** Hasta dónde llega el tamaño en pasos: ×3 y ×⅓. */
    public static final int MAX_PASOS = 2;
    /** Hasta cuántos bloques (en horizontal) se busca un sitio donde quepa. Solo se cambia en las pruebas. */
    public static int radioSitio = 3;
    /** Cada cuántos tics se vuelve a buscar sitio si no lo hubo (mirar si cabe donde está sí es en cada tic). */
    public static final int REINTENTO = 20;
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
        if (!cajaEscalable(e)) return 0;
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
            // buscar sitio cuesta: si no lo hubo, no se vuelve a buscar hasta dentro de un rato
            DatosPociones datos = DatosPociones.de(e);
            long t = nivel.getGameTime();
            if (t < datos.reintentoSitio) return actuales;
            Vec3 sitio = buscarSitio(e, ahora, luego);
            if (sitio == null) {
                datos.reintentoSitio = t + REINTENTO;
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

    private static final ThreadLocal<boolean[]> TOCADO = ThreadLocal.withInitial(() -> new boolean[1]);
    private static final Map<Class<?>, Boolean> ESCALABLES = new ConcurrentHashMap<>();

    /** Lo llaman los mixins de {@code getDimensions}: la caja de esa criatura sí pasa por la escala. */
    public static void tocarCaja() {
        TOCADO.get()[0] = true;
    }

    /**
     * Si la caja de esa clase de criatura pasa por la escala. Las que cambian {@code getDimensions} sin llamar a la de
     * {@code LivingEntity} (el soporte de armadura) no: a esas no se les cambia el tamaño, para que el dibujo y la caja
     * cuadren. Se mira una vez por clase.
     */
    public static boolean cajaEscalable(LivingEntity e) {
        return ESCALABLES.computeIfAbsent(e.getClass(), c -> {
            boolean[] t = TOCADO.get();
            t[0] = false;
            e.getDimensions(Pose.STANDING);
            boolean si = t[0];
            t[0] = false;
            return si;
        });
    }

    /** Lo lleva {@code Entity} gracias al mixin: su caja guardada, para leerla y cambiarla un momento. */
    public interface ConDimensiones {
        EntityDimensions nova3$dimensiones();

        void nova3$fijarDimensiones(EntityDimensions d);
    }

    /**
     * Una medida de esa criatura (el enganche de una montura o de un jinete) a su escala: se calcula con la caja sin
     * escalar (por si la saca de ahí) y se multiplica por la escala (por si es un número fijo).
     */
    public static double aEscala(Entity e, DoubleSupplier medida) {
        if (!(e instanceof LivingEntity v)) return medida.getAsDouble();
        float s = escala(v);
        if (s == 1.0F) return medida.getAsDouble();
        ConDimensiones c = (ConDimensiones) e;
        EntityDimensions antes = c.nova3$dimensiones();
        c.nova3$fijarDimensiones(antes.scale(1.0F / s));
        try {
            return medida.getAsDouble() * s;
        } finally {
            c.nova3$fijarDimensiones(antes);
        }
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

    /**
     * El sitio más cercano (a pocos bloques) donde cabe con esa escala y que no es peligroso, mejor con suelo debajo; o
     * null. Solo valen los sitios a los que se llega por aire desde donde está: un relleno por casillas que empieza en su
     * bloque y no pasa por bloques con caja de choque (así no se atraviesan paredes). Se corta en el primero con suelo.
     */
    static Vec3 buscarSitio(LivingEntity e, float ahora, float luego) {
        Level nivel = e.level();
        BlockPos base = e.blockPosition();
        ArrayDeque<BlockPos> cola = new ArrayDeque<>();
        Set<Long> visto = new HashSet<>();
        cola.add(base);
        visto.add(base.asLong());
        Vec3 sinSuelo = null;
        while (!cola.isEmpty()) {
            BlockPos p = cola.poll();
            Vec3 s = new Vec3(p.getX() + 0.5D, p.getY(), p.getZ() + 0.5D);
            if (cabe(e, ahora, luego, s) && seguro(e, ahora, luego, s)) {
                // con suelo debajo: la caja bajada un poco ya choca con algo
                boolean suelo = !nivel.noCollision(e, caja(e, ahora, luego, e.getPose(), s).move(0.0D, -0.6D, 0.0D).deflate(1.0E-7D));
                if (suelo) return s;
                if (sinSuelo == null) sinSuelo = s;
            }
            for (Direction d : Direction.values()) {
                BlockPos q = p.relative(d);
                int dy = q.getY() - base.getY();
                if (Math.abs(q.getX() - base.getX()) > radioSitio || Math.abs(q.getZ() - base.getZ()) > radioSitio || dy < -1 || dy > 3) continue;
                if (!visto.add(q.asLong())) continue;
                if (!nivel.getBlockState(q).getCollisionShape(nivel, q).isEmpty()) continue;
                cola.add(q);
            }
        }
        return sinSuelo;
    }

    /** Si ahí no hay nada que haga daño (lava, fuego, cactus, polvo de nieve, magma...) ni líquidos, dentro o justo debajo. */
    static boolean seguro(LivingEntity e, float ahora, float luego, Vec3 donde) {
        Level nivel = e.level();
        AABB zona = caja(e, ahora, luego, e.getPose(), donde).inflate(0.1D).expandTowards(0.0D, -1.0D, 0.0D);
        for (BlockPos p : BlockPos.betweenClosed(Mth.floor(zona.minX), Mth.floor(zona.minY), Mth.floor(zona.minZ),
                Mth.floor(zona.maxX), Mth.floor(zona.maxY), Mth.floor(zona.maxZ))) {
            BlockState b = nivel.getBlockState(p);
            if (!b.getFluidState().isEmpty() || peligroso(b)) return false;
        }
        return true;
    }

    private static boolean peligroso(BlockState b) {
        return b.is(BlockTags.FIRE) || b.is(BlockTags.CAMPFIRES) || b.is(Blocks.LAVA) || b.is(Blocks.CACTUS) || b.is(Blocks.POWDER_SNOW)
                || b.is(Blocks.MAGMA_BLOCK) || b.is(Blocks.SWEET_BERRY_BUSH) || b.is(Blocks.WITHER_ROSE) || b.is(Blocks.LAVA_CAULDRON);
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
