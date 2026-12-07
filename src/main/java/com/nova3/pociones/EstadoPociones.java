package com.nova3.pociones;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

import java.util.Optional;
import java.util.UUID;

/**
 * Lo que los clientes saben de las pociones de cada criatura: dos datos sincronizados del propio juego en
 * {@link LivingEntity} (los añade {@code EntidadVivaMixin}). El juego ya los manda solo a quien tiene cerca a esa
 * criatura (y a ella misma), solo cuando cambian y también a quien llega cerca después. Los pone siempre el servidor
 * ({@link TicPociones}); el cliente solo los lee para dibujar.
 * <ul>
 *   <li>{@link #ESTADO}: los 8 bits bajos son el tamaño en pasos (con signo: +1 gigante ×2, +2 ×3, -1 enano ×½, -2 ×⅓);
 *       encima, una marca por cada poción que los demás tienen que ver ({@link PocionNova#seVe()}).</li>
 *   <li>{@link #ESPEJO}: a quién imita con el espejismo (vacío si a nadie).</li>
 * </ul>
 */
public final class EstadoPociones {

    private EstadoPociones() {}

    public static EntityDataAccessor<Integer> ESTADO;
    public static EntityDataAccessor<Optional<UUID>> ESPEJO;

    /** Lo llama {@code LivingEntity} al cargarse (antes que sus subclases, para que los números no choquen). */
    public static void definir() {
        ESTADO = SynchedEntityData.defineId(LivingEntity.class, EntityDataSerializers.INT);
        ESPEJO = SynchedEntityData.defineId(LivingEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    }

    /** Sus valores al nacer (los pone {@code LivingEntity.defineSynchedData}). */
    public static void iniciar(SynchedEntityData datos) {
        datos.define(ESTADO, 0);
        datos.define(ESPEJO, Optional.empty());
    }

    /** El estado de esa criatura (0 si aún no está lista o es de otro mod que no los define). */
    public static int de(LivingEntity e) {
        try {
            Integer v = e.getEntityData().get(ESTADO);
            return v == null ? 0 : v;
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    public static int pasos(int estado) {
        return (byte) (estado & 0xFF);
    }

    public static int marcas(int estado) {
        return estado >>> 8;
    }

    public static int juntar(int marcas, int pasos) {
        return marcas << 8 | (pasos & 0xFF);
    }

    /** Si esa criatura lleva esa poción, según el estado que ha repartido el servidor (sirve en los dos lados). */
    public static boolean tiene(LivingEntity e, PocionNova p) {
        return p.bit >= 0 && (marcas(de(e)) & 1 << p.bit) != 0;
    }

    /** A quién imita (o null). */
    public static UUID espejo(LivingEntity e) {
        try {
            return e.getEntityData().get(ESPEJO).orElse(null);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Las marcas de las pociones que lleva ahora (con su interruptor encendido) y que los demás tienen que ver. */
    static int marcasDe(LivingEntity e) {
        int m = 0;
        for (MobEffectInstance i : e.getActiveEffects()) {
            PocionNova p = Pociones.de(i.getEffect());
            if (p != null && p.bit >= 0 && p != Pociones.ESPEJISMO && p.activa() && i.getAmplifier() >= p.seVeDesde) m |= 1 << p.bit;
        }
        return m;
    }

    /** Cambia el estado (solo el servidor). Si no cambia, no se manda nada. */
    static void fijar(LivingEntity e, int estado, UUID espejo) {
        try {
            e.getEntityData().set(ESTADO, estado);
            Optional<UUID> nuevo = Optional.ofNullable(espejo);
            if (!e.getEntityData().get(ESPEJO).equals(nuevo)) e.getEntityData().set(ESPEJO, nuevo);
        } catch (RuntimeException ex) {
            // una criatura de otro mod que no llama a defineSynchedData de LivingEntity: no lleva estado
        }
    }
}
