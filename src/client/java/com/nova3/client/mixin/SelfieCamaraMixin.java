package com.nova3.client.mixin;

import com.nova3.client.movil.fotos.CamaraCliente;
import com.nova3.client.movil.fotos.EncuadreSelfie;
import com.nova3.client.movil.fotos.SelfiesCliente;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * El selfie de la cámara del móvil: en vez de la vista frontal de vanilla (a cuatro bloques), la cámara se pone en el
 * móvil que el jugador sostiene delante de la cara, mirándole, sin meterse en los bloques ({@link EncuadreSelfie}).
 * Solo mientras la cámara del móvil está en selfie y para el propio jugador.
 */
@Mixin(Camera.class)
public abstract class SelfieCamaraMixin {

    @Shadow
    protected abstract void setPosition(Vec3 posicion);

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "setup", at = @At("TAIL"))
    private void nova3$selfieDesdeLaMano(BlockGetter nivel, Entity entidad, boolean separada, boolean alReves, float parcial, CallbackInfo ci) {
        if (!separada || !CamaraCliente.selfieActivo() || !(entidad instanceof Player j) || entidad != Minecraft.getInstance().player) return;
        EncuadreSelfie.Encuadre e = EncuadreSelfie.calcular(nivel, j, parcial, CamaraCliente.distancia,
                SelfiesCliente.brazo(j) == HumanoidArm.RIGHT);
        setRotation(e.yaw(), e.pitch());
        setPosition(e.posicion());
    }
}
