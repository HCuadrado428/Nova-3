package com.nova3.pociones;

import com.nova3.config.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Golpes, daño y caídas de las pociones (servidor; lo llaman los mixins de {@code LivingEntity}, {@code Player} y
 * {@code Mob}).
 * <ul>
 *   <li><b>Gigante:</b> empuja el triple, cae «menos» a su escala y, al caer de altura (3 bloques por su escala, no al
 *       saltar), da un pisotón (daño en área sin romper bloques, con tope contra jugadores y con espera).</li>
 *   <li><b>Enano:</b> recibe ×1,5 de daño.</li>
 *   <li><b>Sed de sangre:</b> a puño limpio pega muy fuerte (atributo del efecto) y empuja muchísimo; con algo en la mano
 *       no pega. Contra jugadores, con tope de daño y de empujón; una criatura sedienta, con tope en lo que pega de más. Quien muere así revienta en una nube (sin sangre).</li>
 *   <li><b>Rebote:</b> sin daño de caída (salvo agachado, que no rebota). <b>Luna:</b> la caída cuenta un cuarto.</li>
 *   <li><b>Burbuja:</b> un golpe la revienta y no hace daño; hasta tocar el suelo, la caída tampoco.</li>
 *   <li><b>Niebla viviente:</b> los monstruos no te fijan como objetivo de lejos.</li>
 * </ul>
 */
public final class Golpes {

    private Golpes() {}

    /** Cuánto empujan de más el gigante y el puño sediento. */
    public static final double EMPUJE_GIGANTE = 0.8D, EMPUJE_SED = 2.0D;
    /** Desde qué altura de caída pisa fuerte el gigante (en bloques de verdad, por su escala: ×2 desde 6, ×3 desde 9). */
    public static final float CAIDA_PISOTON = 3.0F;
    /** Tics de espera entre dos pisotones. */
    public static final int ESPERA_PISOTON = 40;
    /** Contra un jugador, lo que se empuja de más (gigante y sed de sangre juntos) tiene este tope. */
    public static final double EMPUJE_MAX_JUGADOR = 0.8D;
    /** Lo que suma la sed de sangre al ataque por cada nivel (el modificador del efecto). */
    public static final double ATAQUE_SED = 15.0D;

    /** Si es un puñetazo directo de alguien con sed de sangre (nada en la mano principal). */
    public static boolean punoSediento(DamageSource fuente) {
        return fuente.getEntity() instanceof Player p && fuente.getDirectEntity() == p && sediento(p) && p.getMainHandItem().isEmpty()
                && fuente.is(DamageTypes.PLAYER_ATTACK);
    }

    /** Si es un golpe directo, cuerpo a cuerpo, de una criatura (que no es un jugador) con sed de sangre. */
    public static boolean mordiscoSediento(DamageSource fuente) {
        return fuente.getEntity() instanceof LivingEntity a && !(a instanceof Player) && fuente.getDirectEntity() == a && sediento(a)
                && fuente.is(DamageTypes.MOB_ATTACK);
    }

    public static boolean sediento(LivingEntity e) {
        return TicPociones.tiene(e, Pociones.SED_DE_SANGRE);
    }

    /** Sed de sangre: con algo en la mano principal no se pega. */
    public static boolean dejaAtacar(Player p) {
        return !sediento(p) || p.getMainHandItem().isEmpty();
    }

    /** Sed de sangre: rompe bloques ×1,5 más rápido. */
    public static float velocidadRomper(Player p, float velocidad) {
        return sediento(p) ? velocidad * 1.5F : velocidad;
    }

    /**
     * Antes de recibir daño: si no se recibe nada (null: la burbuja revienta, o está dentro de un bloque justo tras
     * cambiar de tamaño) o cuánto (el enano recibe más y la sed de sangre tiene tope contra jugadores).
     */
    public static boolean anula(LivingEntity v, DamageSource fuente) {
        if (v.level().isClientSide) return false;
        if (fuente.is(DamageTypes.IN_WALL) && DatosPociones.cambioReciente(v, Tamanos.GRACIA)) return true;
        if (TicPociones.tiene(v, Pociones.BURBUJA) && fuente.getEntity() != null && !fuente.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            reventar(v);
            return true;
        }
        return false;
    }

    public static float dano(LivingEntity v, DamageSource fuente, float cantidad) {
        if (v.level().isClientSide) return cantidad;
        if (v instanceof Player && punoSediento(fuente)) cantidad = Math.min(cantidad, Config.SERVIDOR.entero(Pociones.TOPE_SED));
        // una criatura sedienta contra un jugador: lo que pega de más por la sed, con el mismo tope (su golpe de siempre,
        // contado como en difícil, no se toca)
        if (v instanceof Player && mordiscoSediento(fuente) && fuente.getEntity() instanceof LivingEntity a
                && a.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
            MobEffectInstance sed = a.getEffect(Pociones.SED_DE_SANGRE.efecto);
            double extra = sed == null ? 0.0D : ATAQUE_SED * (sed.getAmplifier() + 1);
            double base = Math.max(0.0D, a.getAttributeValue(Attributes.ATTACK_DAMAGE) - extra);
            cantidad = Math.min(cantidad, (float) (base * 1.5D) + Config.SERVIDOR.entero(Pociones.TOPE_SED));
        }
        if (EstadoPociones.pasos(EstadoPociones.de(v)) < 0) cantidad *= 1.5F;
        return cantidad;
    }

    /** Después de un golpe que sí ha hecho daño: los empujones de más. */
    public static void trasGolpe(LivingEntity v, DamageSource fuente) {
        if (v.level().isClientSide || !(fuente.getEntity() instanceof LivingEntity a) || fuente.getDirectEntity() != a) return;
        double extra = 0.0D;
        if (EstadoPociones.pasos(EstadoPociones.de(a)) > 0) extra += EMPUJE_GIGANTE;
        if (punoSediento(fuente)) extra += EMPUJE_SED;
        if (v instanceof Player) extra = Math.min(extra, EMPUJE_MAX_JUGADOR);
        if (extra > 0.0D) v.knockback(extra, a.getX() - v.getX(), a.getZ() - v.getZ());
    }

    /** La burbuja revienta: sin la poción, con su ruido y, hasta tocar el suelo, sin daño de caída. */
    public static void reventar(LivingEntity v) {
        v.removeEffect(Pociones.BURBUJA.efecto);
        DatosPociones.de(v).caidaSegura = true;
        v.resetFallDistance();
        if (v.level() instanceof ServerLevel nivel) {
            nivel.sendParticles(ParticleTypes.BUBBLE_POP, v.getX(), v.getY() + v.getBbHeight() * 0.5D, v.getZ(), 30,
                    v.getBbWidth() * 0.7D, v.getBbHeight() * 0.5D, v.getBbWidth() * 0.7D, 0.05D);
            nivel.playSound(null, v.getX(), v.getY(), v.getZ(), Pociones.POMPA, SoundSource.PLAYERS, 1.0F, 1.0F);
        }
    }

    /** Si la caída no hace daño (rebote sin agacharse, burbuja). Con gigante y de altura, además, pisotón. */
    public static boolean sinDanoDeCaida(LivingEntity v, float distancia) {
        if (v.level().isClientSide) return false;
        int pasos = EstadoPociones.pasos(EstadoPociones.de(v));
        if (pasos > 0 && distancia >= CAIDA_PISOTON * Tamanos.escala(pasos)) {
            DatosPociones d = DatosPociones.de(v);
            long ahora = v.level().getGameTime();
            if (ahora - d.ultimoPisoton >= ESPERA_PISOTON) {
                d.ultimoPisoton = ahora;
                pisoton(v, pasos);
            }
        }
        if (DatosPociones.de(v).caidaSegura || TicPociones.tiene(v, Pociones.BURBUJA)) return true;
        return TicPociones.tiene(v, Pociones.REBOTE) && !v.isSuppressingBounce();
    }

    /** Lo que cuenta la caída: el gigante cae «menos» a su escala y con luna cuenta un cuarto. */
    public static float distanciaCaida(LivingEntity v, float distancia) {
        float escala = Tamanos.escala(v);
        if (escala > 1.0F) distancia /= escala;
        if (TicPociones.tiene(v, Pociones.LUNA)) distancia *= 0.25F;
        return distancia;
    }

    /** El pisotón del gigante: daño y empujón hacia arriba alrededor, sin romper nada. */
    static void pisoton(LivingEntity v, int pasos) {
        if (!(v.level() instanceof ServerLevel nivel)) return;
        double radio = 2.5D + 1.5D * pasos;
        float dano = 3.0F + 3.0F * pasos;
        Vec3 c = v.position();
        DamageSource fuente = v instanceof Player p ? nivel.damageSources().playerAttack(p) : nivel.damageSources().mobAttack(v);
        for (LivingEntity t : TicPociones.Cercanos.buscar.buscar(v, radio)) {
            if (t == v || !t.isAlive() || t.isSpectator() || t.distanceToSqr(c) > radio * radio || !TicPociones.cuenta(t)) continue;
            float d = t instanceof Player ? Math.min(dano, Config.SERVIDOR.entero(Pociones.TOPE_PISOTON)) : dano;
            if (d > 0.0F) t.hurt(fuente, d);
            Vec3 dir = t.position().subtract(c);
            dir = new Vec3(dir.x, 0.0D, dir.z);
            dir = dir.lengthSqr() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : dir.normalize();
            t.setDeltaMovement(dir.x * 0.8D, 0.5D + 0.1D * pasos, dir.z * 0.8D);
            t.hurtMarked = true;
        }
        BlockPos suelo = BlockPos.containing(c.x, c.y - 0.2D, c.z);
        BlockState bajo = nivel.getBlockState(suelo);
        if (!bajo.isAir())
            nivel.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, bajo), c.x, c.y + 0.1D, c.z, 30 + 20 * pasos, radio * 0.5D, 0.15D, radio * 0.5D, 0.2D);
        nivel.sendParticles(ParticleTypes.POOF, c.x, c.y + 0.2D, c.z, 10 * pasos, radio * 0.4D, 0.1D, radio * 0.4D, 0.05D);
        nivel.playSound(null, c.x, c.y, c.z, Pociones.PISOTON, SoundSource.PLAYERS, 1.2F + 0.3F * pasos, 1.0F - 0.1F * pasos);
    }

    /** Niebla viviente: si ese monstruo puede fijar a ese objetivo (con niebla, solo de cerca). */
    public static boolean loVe(Mob m, LivingEntity objetivo) {
        if (objetivo != null && Rarezas.fantasmaParaMobs(m, objetivo)) return false;
        return objetivo == null || !TicPociones.tiene(objetivo, Pociones.NIEBLA_VIVIENTE) || m.distanceToSqr(objetivo) <= TicPociones.NIEBLA * TicPociones.NIEBLA;
    }

    /** Al morir: se quitan todos los efectos y vuelve a su tamaño; si fue de un puño sediento, revienta en una nube. */
    public static void alMorir(LivingEntity v, DamageSource fuente) {
        if (!(v.level() instanceof ServerLevel nivel)) return;
        if (punoSediento(fuente)) {
            Vector3f rojo = new Vector3f(0.55F, 0.05F, 0.08F);
            nivel.sendParticles(new DustParticleOptions(rojo, 1.6F), v.getX(), v.getY() + v.getBbHeight() * 0.5D, v.getZ(), 40,
                    v.getBbWidth() * 0.6D, v.getBbHeight() * 0.4D, v.getBbWidth() * 0.6D, 0.1D);
            nivel.sendParticles(ParticleTypes.POOF, v.getX(), v.getY() + v.getBbHeight() * 0.5D, v.getZ(), 20,
                    v.getBbWidth() * 0.5D, v.getBbHeight() * 0.4D, v.getBbWidth() * 0.5D, 0.08D);
            nivel.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6F, 1.6F);
        }
        v.removeAllEffects();
        EstadoPociones.fijar(v, 0, null);
    }
}
