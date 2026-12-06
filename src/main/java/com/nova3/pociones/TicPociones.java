package com.nova3.pociones;

import com.nova3.admin.Vanish;
import com.nova3.config.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.FrostWalkerEnchantment;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Lo que hacen las pociones en cada tic del servidor (lo llama {@code EntidadVivaMixin} al final del tic de cada
 * criatura; las pruebas lo llaman a mano, porque los jugadores de mentira no hacen tic). Aquí se decide todo: el cliente
 * solo dibuja con el estado que sale de aquí.
 */
public final class TicPociones {

    private TicPociones() {}

    /** Cupido: a cuánto se notan dos enamorados, cuándo ya están juntos y el tirón máximo por tic. */
    public static final double RADIO_CUPIDO = 32.0D, JUNTOS = 1.5D, TIRON_MAX = 0.8D;
    /** Enemigo: a cuánto empieza el daño y a cuánto se dobla. */
    public static final double RADIO_ENEMIGO = 5.0D, PEGADOS = 2.0D;
    /** Niebla viviente: más lejos de esto, los monstruos no te fijan como objetivo. */
    public static final double NIEBLA = 3.0D;
    /** Ecolocalización: a quién le llega la onda de una palmada y cada cuánto se puede dar una. */
    public static final double RADIO_PALMADA = 32.0D;
    public static final int ESPERA_PALMADA = 30;

    public static void tic(LivingEntity e) {
        if (!(e.level() instanceof ServerLevel nivel)) return;
        int estado = EstadoPociones.de(e);
        boolean conEfectos = !e.getActiveEffects().isEmpty();
        // lo normal: nada que hacer (sin crearle datos a nadie)
        if (!conEfectos && estado == 0) {
            DatosPociones hay = ((DatosPociones.Con) e).nova3$datosPocionesSiHay();
            if ((hay == null || !hay.caidaSegura) && EstadoPociones.espejo(e) == null) return;
        }
        DatosPociones datos = DatosPociones.de(e);
        if (conEfectos) quitarApagados(e);

        int pasos = Tamanos.decidir(e, nivel, EstadoPociones.pasos(estado));
        UUID espejo = Espejismos.decidir(e, datos);
        int marcas = EstadoPociones.marcasDe(e);
        if (espejo != null) marcas |= 1 << Pociones.ESPEJISMO.bit;
        EstadoPociones.fijar(e, EstadoPociones.juntar(marcas, pasos), espejo);

        // la caída segura de la burbuja dura hasta que toca el suelo
        boolean burbuja = tiene(e, Pociones.BURBUJA);
        if (burbuja) {
            datos.caidaSegura = true;
            e.resetFallDistance();
        } else if (datos.caidaSegura && (e.onGround() || e.isInWater())) datos.caidaSegura = false;
        if (!conEfectos) return;

        if (tiene(e, Pociones.CUPIDO)) cupido(e, nivel);
        if (tiene(e, Pociones.ENEMIGO)) enemigo(e, nivel, datos);
        else datos.esperaEnemigo = 0;
        if (tiene(e, Pociones.NIEBLA_VIVIENTE)) niebla(e, nivel);
        if (tiene(e, Pociones.PIES_DE_HIELO)) piesDeHielo(e, nivel, datos);
        else datos.ultimoBloque = null;
        if (tiene(e, Pociones.ECOLOCALIZACION)) palmada(e, nivel, datos);
        else datos.agachadoAntes = false;
        if (datos.esperaPalmada > 0) datos.esperaPalmada--;
    }

    /** Si lleva esa poción y su interruptor está encendido. */
    public static boolean tiene(LivingEntity e, PocionNova p) {
        return e.hasEffect(p.efecto) && p.activa();
    }

    /** A quien lleva una poción con el interruptor apagado se le quita. */
    private static void quitarApagados(LivingEntity e) {
        List<MobEffect> fuera = null;
        for (MobEffectInstance i : e.getActiveEffects()) {
            PocionNova p = Pociones.de(i.getEffect());
            if (p != null && !p.activa()) {
                if (fuera == null) fuera = new ArrayList<>();
                fuera.add(i.getEffect());
            }
        }
        if (fuera != null) for (MobEffect m : fuera) e.removeEffect(m);
    }

    /** Si cuenta para cupido o enemigo: viva, no espectador y, si es un jugador, que no esté en vanish. */
    static boolean cuenta(LivingEntity e) {
        return e.isAlive() && !e.isSpectator() && !(e instanceof ServerPlayer j && Vanish.esta(j));
    }

    /** La criatura más cercana con esa poción a menos de ese radio (que cuente), o null. */
    static LivingEntity cercana(LivingEntity e, PocionNova p, double radio) {
        LivingEntity mejor = null;
        double dMejor = radio * radio;
        for (LivingEntity o : Cercanos.buscar.buscar(e, radio)) {
            if (o == e || !tiene(o, p) || !cuenta(o)) continue;
            double d = o.distanceToSqr(e);
            if (d <= dMejor) {
                dMejor = d;
                mejor = o;
            }
        }
        return mejor;
    }

    /** Cupido: se acerca a su pareja más cercana (las dos tiran, así que se encuentran a medio camino). */
    private static void cupido(LivingEntity e, ServerLevel nivel) {
        if (!cuenta(e)) return;
        LivingEntity pareja = cercana(e, Pociones.CUPIDO, RADIO_CUPIDO);
        if (pareja == null) return;
        int nivelEf = e.getEffect(Pociones.CUPIDO.efecto).getAmplifier();
        Vec3 dif = pareja.position().subtract(e.position());
        double d = dif.length();
        if (d > JUNTOS) {
            Vec3 dir = dif.normalize();
            double fuerza = Math.min(0.08D + (d - JUNTOS) * 0.035D * (1.0D + nivelEf * 0.5D), TIRON_MAX);
            Vec3 v = e.getDeltaMovement();
            // no se pueden separar: se anula lo que les aleja
            double hacia = v.dot(dir);
            if (hacia < 0.0D) v = v.subtract(dir.scale(hacia));
            v = v.add(dir.scale(fuerza * 0.25D));
            if (e.onGround() && e.horizontalCollision) v = v.add(0.0D, 0.42D, 0.0D);
            e.setDeltaMovement(v);
            e.hurtMarked = true;
            e.resetFallDistance();
        }
        if ((e.tickCount + e.getId()) % 10 == 0)
            nivel.sendParticles(ParticleTypes.HEART, e.getX(), e.getY() + e.getBbHeight() + 0.4D, e.getZ(), 1, 0.3D, 0.15D, 0.3D, 0.0D);
    }

    /** Enemigo: cada segundo, daño a quien tiene a otro con enemigo cerca (el doble si están pegados), con tope entre jugadores. */
    private static void enemigo(LivingEntity e, ServerLevel nivel, DatosPociones datos) {
        if (datos.esperaEnemigo > 0) {
            datos.esperaEnemigo--;
            return;
        }
        if (!cuenta(e)) return;
        LivingEntity otro = cercana(e, Pociones.ENEMIGO, RADIO_ENEMIGO);
        if (otro == null) return;
        datos.esperaEnemigo = 19;
        float dano = danoEnemigo(e, otro);
        if (dano <= 0.0F) return;
        DamageSource fuente = new DamageSource(nivel.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(Pociones.DANO_ENEMIGO), otro);
        if (e.hurt(fuente, dano))
            nivel.sendParticles(ParticleTypes.ANGRY_VILLAGER, e.getX(), e.getY() + e.getBbHeight() + 0.3D, e.getZ(), 2, 0.25D, 0.1D, 0.25D, 0.0D);
    }

    /** Lo que le hace el enemigo de otro: medio corazón (más con nivel), el doble pegados, y con tope si es un jugador. */
    public static float danoEnemigo(LivingEntity e, LivingEntity otro) {
        int nivelEf = e.getEffect(Pociones.ENEMIGO.efecto).getAmplifier();
        float dano = 1.0F + 2.0F * nivelEf;
        if (e.distanceTo(otro) <= PEGADOS) dano *= 2.0F;
        if (e instanceof Player) dano = Math.min(dano, Config.SERVIDOR.entero(Pociones.TOPE_ENEMIGO));
        return dano;
    }

    /** Niebla viviente: niebla alrededor y los monstruos que le tienen fijado de lejos le pierden. */
    private static void niebla(LivingEntity e, ServerLevel nivel) {
        int t = e.tickCount + e.getId();
        if (t % 4 == 0)
            nivel.sendParticles(ParticleTypes.CLOUD, e.getX(), e.getY() + e.getBbHeight() * 0.5D, e.getZ(), 2,
                    e.getBbWidth() + 0.6D, e.getBbHeight() * 0.4D, e.getBbWidth() + 0.6D, 0.005D);
        if (t % 10 != 0) return;
        for (Mob m : nivel.getEntitiesOfClass(Mob.class, e.getBoundingBox().inflate(32.0D), m -> m.getTarget() == e))
            if (!Golpes.loVe(m, e)) m.setTarget(null);
    }

    /** Pies de hielo: como el Paso helado de vanilla (solo sobre agua; el hielo se derrite solo) y escarcha al andar. */
    private static void piesDeHielo(LivingEntity e, ServerLevel nivel, DatosPociones datos) {
        BlockPos aqui = e.blockPosition();
        // solo pisando (si se apunta el bloque en el aire, al aterrizar en él ya no se hielaría nada)
        if (!e.onGround() || aqui.equals(datos.ultimoBloque)) return;
        datos.ultimoBloque = aqui;
        int nivelEf = e.getEffect(Pociones.PIES_DE_HIELO.efecto).getAmplifier();
        FrostWalkerEnchantment.onEntityMoved(e, nivel, aqui, 1 + nivelEf);
        nivel.sendParticles(ParticleTypes.SNOWFLAKE, e.getX(), e.getY() + 0.1D, e.getZ(), 3, 0.25D, 0.02D, 0.25D, 0.01D);
    }

    /** Ecolocalización: al agacharse, una palmada que oye todo el mundo y cuya onda ven los que tienen ecolocalización. */
    private static void palmada(LivingEntity e, ServerLevel nivel, DatosPociones datos) {
        boolean agachado = e.isShiftKeyDown();
        boolean empieza = agachado && !datos.agachadoAntes;
        datos.agachadoAntes = agachado;
        if (!empieza || datos.esperaPalmada > 0) return;
        datos.esperaPalmada = ESPERA_PALMADA;
        nivel.playSound(null, e.getX(), e.getY(), e.getZ(), Pociones.PALMADA, SoundSource.PLAYERS, 1.0F, 1.0F);
        double r2 = RADIO_PALMADA * RADIO_PALMADA;
        for (ServerPlayer j : Cercanos.jugadores.apply(e))
            if (j.distanceToSqr(e) <= r2 && j.hasEffect(Pociones.ECOLOCALIZACION.efecto))
                PocionesRed.onda(j, e.getX(), e.getY() + e.getBbHeight() * 0.6D, e.getZ(), true);
    }

    /** Lo que se busca alrededor. Se cambia en las pruebas (los jugadores de mentira no están en el mundo). */
    public static final class Cercanos {
        private Cercanos() {}

        public interface Buscar {
            List<LivingEntity> buscar(LivingEntity alrededorDe, double radio);
        }

        public static Buscar buscar = (e, r) -> e.level().getEntitiesOfClass(LivingEntity.class, new AABB(e.position(), e.position()).inflate(r));
        public static java.util.function.Function<LivingEntity, List<ServerPlayer>> jugadores =
                e -> e.level() instanceof ServerLevel l ? l.players() : List.of();
    }
}
