package com.nova3.pociones;

import com.nova3.config.Config;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Lo que hacen en el servidor las pociones de la tanda 3 (rarezas, rol y pantalla). Lo llama {@link TicPociones} en cada
 * tic de cada criatura. La mayoría solo se dibujan (y solo en el cliente de quien la toma o de quien la ve): aquí se
 * decide lo que cambia el juego.
 * <ul>
 *   <li><b>Fantasma</b>: los monstruos no lo eligen como objetivo (salvo si les ha pegado). Esconderlo es cosa del
 *       cliente de los demás, con la marca que se reparte.</li>
 *   <li><b>Estática</b>: chispas alrededor y un calambre (poco daño, con espera y tope contra jugadores; solo con el
 *       PvP encendido) a quien toca.</li>
 *   <li><b>Sedante</b>: más lento (atributo del efecto); el fuerte duerme: tumbado, sin moverse y sin pegar. No es el
 *       sueño de la cama: no cuenta para saltarse la noche ni cambia el de los demás. Un golpe fuerte lo despierta (se
 *       queda en el sedante flojo).</li>
 *   <li><b>Imán</b>: atrae los objetos sueltos cercanos que ve (no la experiencia: el juego ya la atrae sola).
 *       Agachado no atrae.</li>
 *   <li><b>Visión térmica y camaleón</b>: ventajas de PvP con tope de duración (configurable); la de distancia de la
 *       térmica es {@link #RADIO_TERMICA}.</li>
 * </ul>
 */
public final class Rarezas {

    private Rarezas() {}

    /** Visión térmica: hasta dónde se ve a los seres vivos a través de las paredes. */
    public static final double RADIO_TERMICA = 24.0D;
    /** Imán: radio de la normal y de la fuerte, y cuántos objetos como mucho mueve a la vez. */
    public static final double RADIO_IMAN = 6.0D, RADIO_IMAN_FUERTE = 10.0D;
    public static final int MAX_IMAN = 48;
    /** Imán: cuántos objetos sueltos se miran como mucho en cada vuelta. */
    public static final int MAX_CANDIDATOS_IMAN = 64;
    /** Imán: cuántos objetos se miraron en la última vuelta (para las pruebas). */
    public static int imanMirados;
    /** Estática: cada cuánto puede dar un calambre, a cuántos a la vez y cuánto quita a una criatura que no es jugador. */
    public static final int ESPERA_CALAMBRE = 20, MAX_CALAMBRES = 4;
    public static final float CALAMBRE = 2.0F;
    /** Sedante fuerte: el golpe que despierta. */
    public static final float DESPIERTA = 4.0F;

    static void tic(LivingEntity e, ServerLevel nivel, DatosPociones datos, boolean conEfectos) {
        if (conEfectos) {
            tope(e, Pociones.VISION_TERMICA, Pociones.MAX_TERMICA);
            tope(e, Pociones.CAMALEON, Pociones.MAX_CAMALEON);
            if (TicPociones.tiene(e, Pociones.ESTATICA)) estatica(e, nivel, datos);
            else datos.esperaCalambre = 0;
            if (TicPociones.tiene(e, Pociones.IMAN)) iman(e, nivel);
        }
        sueno(e, datos);
    }

    // ------------------------------------------------------------------ topes de duración

    /** Si dura más de lo que deja la configuración (o es infinita), se recorta a eso. */
    private static void tope(LivingEntity e, PocionNova p, String clave) {
        MobEffectInstance i = e.getEffect(p.efecto);
        if (i == null) return;
        int max = Config.SERVIDOR.entero(clave) * Pociones.SEGUNDO;
        if (!i.isInfiniteDuration() && i.getDuration() <= max) return;
        e.removeEffect(p.efecto);
        e.addEffect(new MobEffectInstance(p.efecto, max, i.getAmplifier(), i.isAmbient(), i.isVisible(), i.showIcon()));
    }

    // ------------------------------------------------------------------ fantasma

    /** Fantasma: un monstruo no le fija como objetivo, salvo que le haya pegado él. */
    public static boolean fantasmaParaMobs(Mob m, LivingEntity objetivo) {
        return TicPociones.tiene(objetivo, Pociones.FANTASMA) && m.getLastHurtByMob() != objetivo;
    }

    // ------------------------------------------------------------------ estática

    private static void estatica(LivingEntity e, ServerLevel nivel, DatosPociones datos) {
        if ((e.tickCount + e.getId()) % 8 == 0)
            nivel.sendParticles(ParticleTypes.ELECTRIC_SPARK, e.getX(), e.getY() + e.getBbHeight() * 0.5D, e.getZ(), 2,
                    e.getBbWidth() * 0.6D, e.getBbHeight() * 0.4D, e.getBbWidth() * 0.6D, 0.05D);
        if (datos.esperaCalambre > 0) {
            datos.esperaCalambre--;
            return;
        }
        if (!TicPociones.cuenta(e)) return;
        AABB caja = e.getBoundingBox().inflate(0.2D);
        int n = 0;
        for (LivingEntity o : TicPociones.Cercanos.buscar.buscar(e, 3.0D)) {
            if (o == e || o instanceof ArmorStand || !TicPociones.cuenta(o) || !o.getBoundingBox().intersects(caja)) continue;
            if (o instanceof Player && e instanceof Player && !nivel.getServer().isPvpAllowed()) continue;
            float dano = calambre(o);
            if (dano > 0.0F) {
                DamageSource fuente = new DamageSource(nivel.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                        .getHolderOrThrow(Pociones.DANO_ESTATICA), e);
                o.hurt(fuente, dano);
            }
            nivel.sendParticles(ParticleTypes.ELECTRIC_SPARK, o.getX(), o.getY() + o.getBbHeight() * 0.5D, o.getZ(), 12,
                    o.getBbWidth() * 0.4D, o.getBbHeight() * 0.3D, o.getBbWidth() * 0.4D, 0.2D);
            nivel.playSound(null, o.getX(), o.getY(), o.getZ(), Pociones.CHISPAZO, SoundSource.PLAYERS, 0.8F, 0.9F + nivel.random.nextFloat() * 0.3F);
            if (++n >= MAX_CALAMBRES) break;
        }
        if (n > 0) datos.esperaCalambre = ESPERA_CALAMBRE;
    }

    /** Lo que quita el calambre a esa criatura: a un jugador, con el tope de la configuración. */
    public static float calambre(LivingEntity o) {
        return o instanceof Player ? Math.min(CALAMBRE, Config.SERVIDOR.entero(Pociones.TOPE_ESTATICA)) : CALAMBRE;
    }

    // ------------------------------------------------------------------ imán

    private static void iman(LivingEntity e, ServerLevel nivel) {
        if ((e.tickCount + e.getId()) % 2 != 0 || e.isSpectator() || e.isShiftKeyDown() || !e.isAlive()) return;
        MobEffectInstance i = e.getEffect(Pociones.IMAN.efecto);
        double r = i != null && i.getAmplifier() > 0 ? RADIO_IMAN_FUERTE : RADIO_IMAN;
        Vec3 centro = e.position().add(0.0D, e.getBbHeight() * 0.5D, 0.0D);
        List<ItemEntity> objetos = nivel.getEntitiesOfClass(ItemEntity.class, new AABB(centro, centro).inflate(r),
                o -> o.isAlive() && !o.hasPickUpDelay());
        int n = 0;
        for (ItemEntity o : objetos) {
            if (n >= MAX_IMAN) break;
            Vec3 dif = centro.subtract(o.position());
            double d = dif.length();
            if (d > r || d < 0.6D || !e.hasLineOfSight(o)) continue;
            n++;
            // hacia el centro, más deprisa cuanto más cerca, y como mucho medio bloque por tic
            Vec3 v = o.getDeltaMovement().scale(0.6D).add(dif.scale((0.18D + 0.6D / (d + 1.0D)) / d));
            if (v.lengthSqr() > 0.25D) v = v.normalize().scale(0.5D);
            o.setDeltaMovement(v);
            o.hurtMarked = true;
        }
    }

    // ------------------------------------------------------------------ sedante

    /** Si duerme por el sedante fuerte (según el estado que se reparte: sirve en los dos lados). */
    public static boolean dormido(LivingEntity e) {
        return EstadoPociones.tiene(e, Pociones.SEDANTE);
    }

    /** El sedante fuerte: tumbado y quieto. Al acabar, de pie otra vez (si no está en una cama de verdad). */
    private static void sueno(LivingEntity e, DatosPociones datos) {
        MobEffectInstance i = e.getEffect(Pociones.SEDANTE.efecto);
        boolean duerme = i != null && i.getAmplifier() >= 1 && Pociones.SEDANTE.activa() && e.isAlive() && !e.isSleeping();
        if (duerme) {
            datos.dormido = true;
            if (e.getPose() != Pose.SLEEPING) e.setPose(Pose.SLEEPING);
            if (e instanceof Mob m) {
                m.getNavigation().stop();
                m.setTarget(null);
                Vec3 v = m.getDeltaMovement();
                m.setDeltaMovement(0.0D, v.y, 0.0D);
            }
        } else if (datos.dormido) {
            datos.dormido = false;
            if (e.getPose() == Pose.SLEEPING && !e.isSleeping()) e.setPose(Pose.STANDING);
        }
    }

    /** Tras un golpe que ha hecho daño: si fue fuerte, despierta (le queda el sedante flojo el tiempo que le faltaba). */
    public static void trasGolpe(LivingEntity e, float cantidad) {
        if (e.level().isClientSide || cantidad < DESPIERTA) return;
        MobEffectInstance i = e.getEffect(Pociones.SEDANTE.efecto);
        if (i == null || i.getAmplifier() < 1) return;
        e.removeEffect(Pociones.SEDANTE.efecto);
        e.addEffect(new MobEffectInstance(Pociones.SEDANTE.efecto, i.getDuration(), 0, i.isAmbient(), i.isVisible(), i.showIcon()));
    }

    /** Dormido no se pega. */
    public static boolean dejaAtacar(Player p) {
        return !dormido(p);
    }
}
