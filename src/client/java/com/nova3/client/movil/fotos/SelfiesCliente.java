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
        PaloSelfieCliente.registrar();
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

    /** El móvil que se le dibuja en la mano a otro: el que tiene en ella (de su color) o, si no se ve, uno de fábrica. */
    static ItemStack movil(Player j) {
        if (j.getMainHandItem().is(Movil.MOVIL)) return j.getMainHandItem();
        if (j.getOffhandItem().is(Movil.MOVIL)) return j.getOffhandItem();
        if (deFabrica == null) deFabrica = new ItemStack(Movil.MOVIL);
        return deFabrica;
    }

    /**
     * Lo que se dibuja en una mano: durante el selfie, en la del móvil, el móvil (a los demás). Con el palo, nada: el
     * palo y el móvil de su punta los dibuja {@link PaloSelfieCliente}.
     */
    public static ItemStack enLaMano(Player j, boolean principal, ItemStack lo) {
        int modo = modo(j);
        if (modo == Selfies.NADA || principal != conLaPrincipal(j)) return lo;
        // en mi propio selfie el móvil es la cámara: no se ve en la mano (taparía la foto)
        if (j == Minecraft.getInstance().player || modo == Selfies.PALO) return ItemStack.EMPTY;
        return movil(j);
    }

    /**
     * Levanta el brazo del móvil hacia donde está el móvil (la cámara del selfie), apuntando un poco por fuera y por
     * debajo de él: así, visto desde el propio móvil, el brazo sale del encuadre por el lado en vez de taparte la cara.
     * {@code yawCabeza} y {@code pitchCabeza} son los de la cabeza respecto al cuerpo, en grados, como los recibe el
     * modelo, y {@code parcial} la fracción del tic que se dibuja. Con el palo, el brazo apunta a la punta del palo
     * ({@link PaloSelfieCliente#posar}).
     */
    public static void posar(Player j, ModelPart brazo, boolean derecho, float yawCabeza, float pitchCabeza, float parcial) {
        int modo = modo(j);
        if (modo == Selfies.PALO && PaloSelfieCliente.posar(j, brazo, derecho, parcial)) return;
        double d = j == Minecraft.getInstance().player ? CamaraCliente.distancia
                : modo == Selfies.PALO ? CamaraCliente.DIST_PALO : CamaraCliente.DIST_MANO;
        // dónde está el móvil visto desde el hombro (que está más bajo que los ojos y más hacia fuera)
        double p = Math.toRadians(-EncuadreSelfie.inclinacionDelMovil(pitchCabeza, d));
        double delante = d * Math.cos(p);
        double arriba = d * Math.sin(p) + EncuadreSelfie.HOMBRO - 0.2D;
        double fuera = EncuadreSelfie.lado(d) - EncuadreSelfie.HOMBRO_LADO + 0.4D + 0.5D * EncuadreSelfie.mezcla(d);
        double sube = Math.atan2(arriba, Math.sqrt(delante * delante + fuera * fuera));
        // con el palo, el brazo bien alto (el palo sigue hacia arriba)
        if (modo == Selfies.PALO) sube = Math.max(sube, Math.toRadians(55.0D));
        double gira = Math.atan2(fuera, delante);
        brazo.xRot = (float) (-Math.PI / 2.0D - sube);
        // hacia fuera es hacia su derecha con el brazo derecho (y al revés con el izquierdo)
        brazo.yRot = (float) (Math.toRadians(yawCabeza) + (derecho ? gira : -gira));
        brazo.zRot = 0.0F;
    }
}
