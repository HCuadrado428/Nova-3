package com.nova3.client.pociones;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.PocionesRed;
import com.nova3.pociones.VocesPociones;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.phys.Vec3;

/**
 * Borrachera en el cliente de quien la lleva: la cámara se tambalea suave y despacio (más lento y menos que el mareo, y
 * sin ritmo fijo). Va escalada con el ajuste de accesibilidad «Efectos de distorsión» (a 0, nada) y entra y sale poco a
 * poco. La voz, el chat y el hipo los decide el servidor; el saltito del hipo llega por {@link PocionesRed#HIPO} y lo da
 * este cliente (es el que mueve a su jugador: así el servidor no pisa la velocidad que lleve).
 */
public final class BorracheraCliente {

    private BorracheraCliente() {}

    /** Lo más que se ladea la cámara (grados), normal y fuerte, con los efectos de distorsión al máximo. */
    public static final float LADEO = 3.5F, LADEO_FUERTE = 5.5F;
    /** Para la prueba en el juego: fotogramas con la cámara movida y el ladeo más grande (grados). */
    public static int fotogramas;
    public static float ladeoMax;

    /** Para la prueba en el juego: saltitos de hipo dados. */
    public static int saltitos;

    public static void registrar() {
        ClientPlayNetworking.registerGlobalReceiver(PocionesRed.HIPO, (mc, conexion, b, respuesta) -> mc.execute(BorracheraCliente::saltito));
    }

    /** El saltito de un hipo: solo si está en el suelo (en el aire, nadando o en espectador, nada). */
    static void saltito() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !p.onGround() || p.isSpectator() || p.isSleeping() || p.getAbilities().flying) return;
        Vec3 v = p.getDeltaMovement();
        p.setDeltaMovement(v.x, Math.max(v.y, VocesPociones.HIPO_SALTO), v.z);
        saltitos++;
    }

    /** Se llama al final de las sacudidas de la cámara, antes de dibujar el mundo. */
    public static void camara(PoseStack pila, float parcial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        MobEffectInstance b = mc.player.getEffect(Pociones.BORRACHERA.efecto);
        if (b == null) return;
        float k = mc.options.screenEffectScale().get().floatValue();
        int quedan = b.isInfiniteDuration() ? 1000 : b.getDuration();
        k *= Mth.clamp(quedan / 60.0F, 0.0F, 1.0F);
        if (k <= 0.0F) return;
        float t = (mc.level == null ? 0 : mc.level.getGameTime() % 1000000L) + parcial;
        float max = b.getAmplifier() > 0 ? LADEO_FUERTE : LADEO;
        // dos vaivenes lentos que no van a la par: no se repite igual
        float ladeo = (Mth.sin(t * 0.045F) * 0.7F + Mth.sin(t * 0.017F + 2.0F) * 0.3F) * max * k;
        fotogramas++;
        ladeoMax = Math.max(ladeoMax, Math.abs(ladeo));
        pila.mulPose(Axis.ZP.rotationDegrees(ladeo));
        pila.mulPose(Axis.XP.rotationDegrees(Mth.sin(t * 0.031F + 1.0F) * 1.2F * k));
        pila.mulPose(Axis.YP.rotationDegrees(Mth.sin(t * 0.023F + 0.5F) * 1.5F * k));
    }
}
