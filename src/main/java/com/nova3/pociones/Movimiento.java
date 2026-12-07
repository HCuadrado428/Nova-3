package com.nova3.pociones;

import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * La física de las pociones de movimiento y del tamaño. Corre donde corre la física de cada uno: la del jugador, en su
 * propio cliente (como en vanilla: el cliente mueve al jugador y el servidor lo comprueba), y la de los demás, en el
 * servidor. Solo mira efectos que ha puesto el servidor (al jugador le llegan los suyos) y el tamaño sincronizado.
 * <ul>
 *   <li><b>Luna:</b> un cuarto de la gravedad (saltos altísimos y caída lenta).</li>
 *   <li><b>Burbuja:</b> flota y sube despacio hasta unos bloques por encima del suelo; agachado baja.</li>
 *   <li><b>Rebote:</b> al caer rebota como en un bloque de slime (agachado no).</li>
 *   <li><b>Gigante / enano:</b> salto y paso a escala.</li>
 * </ul>
 */
public final class Movimiento {

    private Movimiento() {}

    /** Lo que se quita de la gravedad con luna (de 0,08 por tic, tras el rozamiento del aire). */
    public static final double MENOS_GRAVEDAD = 0.08D * 0.98D * 0.75D;
    /** Burbuja: velocidad de subida y de bajada, y hasta cuántos bloques sobre el suelo sube. */
    public static final double SUBE = 0.04D, BAJA = -0.08D;
    public static final int ALTURA_BURBUJA = 5;
    /** Rebote: lo que conserva al rebotar, y desde qué velocidad de caída rebota (menos, se queda quieto). */
    public static final double REBOTE = 0.85D, CAIDA_MIN = 0.2D;

    /** Al final de {@code LivingEntity.travel}: luna y burbuja. */
    public static void trasViajar(LivingEntity e) {
        if (e.hasEffect(Pociones.BURBUJA.efecto)) {
            burbuja(e);
            return;
        }
        if (!e.hasEffect(Pociones.LUNA.efecto) || e.onGround() || e.isInWater() || e.isInLava() || e.isFallFlying() || e.isNoGravity()
                || e.onClimbable() || e.hasEffect(MobEffects.LEVITATION) || e.hasEffect(MobEffects.SLOW_FALLING)
                || e instanceof Player p && p.getAbilities().flying) return;
        Vec3 v = e.getDeltaMovement();
        e.setDeltaMovement(v.x, v.y + MENOS_GRAVEDAD, v.z);
    }

    private static void burbuja(LivingEntity e) {
        if (e instanceof Player p && p.getAbilities().flying) return;
        Vec3 v = e.getDeltaMovement();
        double y = e.isShiftKeyDown() ? BAJA : sueloCerca(e) ? SUBE : 0.0D;
        e.setDeltaMovement(v.x * 0.96D, y, v.z * 0.96D);
        e.resetFallDistance();
    }

    /** Si hay algo sólido a menos de {@link #ALTURA_BURBUJA} bloques por debajo. */
    private static boolean sueloCerca(LivingEntity e) {
        BlockPos.MutableBlockPos m = e.blockPosition().mutable();
        for (int i = 0; i <= ALTURA_BURBUJA; i++) {
            if (!e.level().getBlockState(m).getCollisionShape(e.level(), m).isEmpty() || !e.level().getFluidState(m).isEmpty()) return true;
            m.move(0, -1, 0);
        }
        return false;
    }

    /**
     * Al chocar al caer (en {@code Entity.move}): con rebote, la velocidad hacia abajo se vuelve hacia arriba.
     *
     * @return si ha rebotado (entonces no se hace lo de siempre, que es pararse)
     */
    public static boolean rebota(Entity entidad) {
        if (!(entidad instanceof LivingEntity e) || !e.hasEffect(Pociones.REBOTE.efecto) || e.isSuppressingBounce()) return false;
        Vec3 v = e.getDeltaMovement();
        if (v.y > -CAIDA_MIN) return false;
        e.setDeltaMovement(v.x, -v.y * REBOTE, v.z);
        return true;
    }

    /** El salto: a escala (la raíz, para que la altura vaya a escala). */
    public static float salto(LivingEntity e, float fuerza) {
        float escala = Tamanos.escala(e);
        return escala == 1.0F ? fuerza : fuerza * (float) Math.sqrt(escala);
    }

    /** El paso (lo que se sube sin saltar): a escala. */
    public static float paso(Entity e, float paso) {
        if (!(e instanceof LivingEntity v)) return paso;
        float escala = Tamanos.escala(v);
        return escala == 1.0F ? paso : paso * escala;
    }
}
