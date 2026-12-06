package com.nova3.client.movil.fotos;

import com.nova3.client.movil.MovilCliente;
import com.nova3.movil.Movil;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.fotos.Selfies;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Quién se está haciendo un selfie, para dibujarle con el brazo levantado y el móvil en la mano: uno mismo (mientras
 * la cámara está en selfie) y los demás, según avisa el servidor ({@link Selfies}). Aquí también se le avisa al
 * servidor cuando uno empieza, cambia de mano a palo o acaba.
 */
public final class SelfiesCliente {

    private SelfiesCliente() {}

    /** Si el servidor no repite un selfie en este tiempo, se da por acabado (por si se perdió el «ya no»). */
    public static final long OLVIDO_MS = Selfies.TICS_REPETIR * 50L * 3;
    /** Como mucho, cuántos selfies de otros se recuerdan. */
    private static final int MAX_OTROS = 256;

    /** De cada jugador: el modo y hasta cuándo vale (ms). */
    private static final Map<UUID, long[]> OTROS = new HashMap<>();
    /** Lo último que se le ha dicho al servidor de mi selfie. */
    private static int enviado;
    /** Un móvil de fábrica, para quien no lleva ninguno a la vista. */
    private static ItemStack deFabrica;

    static void registrar() {
        MovilCliente.alRecibir(Fotos.CAMARA.id(), "selfie", b -> recibir(b.readUUID(), b.readByte()));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.player == null || mc.getConnection() == null) return;
            int quiero = CamaraCliente.modoSelfie();
            if (quiero != enviado && MovilCliente.APPS_ACTIVAS.contains(Fotos.CAMARA.id())) {
                enviado = quiero;
                MovilCliente.accion(Fotos.CAMARA.id(), "selfie", b -> b.writeByte(quiero));
            }
            if (mc.player.tickCount % 20 == 0) {
                long ahora = Util.getMillis();
                OTROS.values().removeIf(e -> e[1] < ahora);
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(() -> {
            OTROS.clear();
            enviado = Selfies.NADA;
        }));
    }

    /** Lo que avisa el servidor (también lo usa la prueba en el juego para simular a otro jugador). */
    public static void recibir(UUID de, int modo) {
        if (modo <= Selfies.NADA || modo > Selfies.PALO) OTROS.remove(de);
        else if (OTROS.size() < MAX_OTROS || OTROS.containsKey(de)) OTROS.put(de, new long[]{modo, Util.getMillis() + OLVIDO_MS});
    }

    /** Cómo se está haciendo un selfie ese jugador: {@link Selfies#NADA}, {@link Selfies#MANO} o {@link Selfies#PALO}. */
    public static int modo(Player j) {
        if (j == Minecraft.getInstance().player) return CamaraCliente.modoSelfie();
        long[] e = OTROS.get(j.getUUID());
        return e == null || e[1] < Util.getMillis() ? Selfies.NADA : (int) e[0];
    }

    /** Si sujeta el móvil con la mano principal (si no lo tiene en la otra, se da por hecho que sí). */
    private static boolean conLaPrincipal(Player j) {
        return j.getMainHandItem().is(Movil.MOVIL) || !j.getOffhandItem().is(Movil.MOVIL);
    }

    /** El brazo con que sujeta el móvil. */
    public static HumanoidArm brazo(Player j) {
        return conLaPrincipal(j) ? j.getMainArm() : j.getMainArm().getOpposite();
    }

    /** El móvil que se le dibuja en la mano: el que tiene en ella o, si no, el suyo (de su color) o uno de fábrica. */
    private static ItemStack movil(Player j) {
        if (j.getMainHandItem().is(Movil.MOVIL)) return j.getMainHandItem();
        if (j.getOffhandItem().is(Movil.MOVIL)) return j.getOffhandItem();
        // del propio jugador se conoce el inventario; de los demás, no
        if (j == Minecraft.getInstance().player)
            for (ItemStack s : j.getInventory().items)
                if (s.is(Movil.MOVIL)) return s;
        if (deFabrica == null) deFabrica = new ItemStack(Movil.MOVIL);
        return deFabrica;
    }

    /** Lo que se dibuja en una mano: durante el selfie, en la del móvil, el móvil. */
    public static ItemStack enLaMano(Player j, boolean principal, ItemStack lo) {
        if (modo(j) == Selfies.NADA || principal != conLaPrincipal(j)) return lo;
        return movil(j);
    }

    /**
     * Levanta el brazo del móvil hacia donde está el móvil (la cámara del selfie). {@code yawCabeza} y
     * {@code pitchCabeza} son los de la cabeza respecto al cuerpo, en grados, como los recibe el modelo.
     */
    public static void posar(Player j, ModelPart brazo, boolean derecho, float yawCabeza, float pitchCabeza) {
        int modo = modo(j);
        double d = j == Minecraft.getInstance().player ? CamaraCliente.distancia
                : modo == Selfies.PALO ? CamaraCliente.DIST_PALO : CamaraCliente.DIST_MANO;
        // hacia dónde está el móvil visto desde el hombro (que está más bajo que los ojos)
        double p = Math.toRadians(-EncuadreSelfie.inclinacionDelMovil(pitchCabeza, d));
        double sube = Math.atan2(d * Math.sin(p) + EncuadreSelfie.HOMBRO, d * Math.cos(p));
        // con el palo, el brazo bien alto (el palo sigue hacia arriba)
        if (modo == Selfies.PALO) sube = Math.max(sube, Math.toRadians(55.0D));
        brazo.xRot = (float) (-Math.PI / 2.0D - sube);
        brazo.yRot = (float) Math.toRadians(yawCabeza) + (derecho ? -0.12F : 0.12F);
        brazo.zRot = 0.0F;
    }
}
