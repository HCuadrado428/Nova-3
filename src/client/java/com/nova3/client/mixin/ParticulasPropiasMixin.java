package com.nova3.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.nova3.client.pociones.PantallaCliente;
import com.nova3.client.pociones.VistaPociones;
import com.nova3.pociones.Tamanos;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Gigante y enano: las burbujitas de los efectos de uno mismo salen por toda su caja, que con otro tamaño queda
 * alrededor de la cámara y tapan la vista en primera persona. Ahí no se dibujan (los demás sí las ven).
 */
@Mixin(LivingEntity.class)
public abstract class ParticulasPropiasMixin {

    @WrapOperation(method = "tickEffects", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private void nova3$sinBurbujitasDelante(Level nivel, ParticleOptions tipo, double x, double y, double z, double vx, double vy, double vz,
                                            Operation<Void> original) {
        Minecraft mc = Minecraft.getInstance();
        LivingEntity yo = (LivingEntity) (Object) this;
        if (nivel.isClientSide && yo == mc.player && mc.options.getCameraType().isFirstPerson() && Tamanos.escala(yo) != 1.0F) return;
        // fantasma y camaleón: sin burbujitas que los delaten
        if (nivel.isClientSide && yo != mc.player && VistaPociones.seEsconde(yo)) return;
        // las de pantalla ya se notan: en primera persona, sin burbujitas delante de la cara
        if (nivel.isClientSide && yo == mc.player && mc.options.getCameraType().isFirstPerson() && PantallaCliente.enPantalla(yo)) return;
        original.call(nivel, tipo, x, y, z, vx, vy, vz);
    }
}
