package com.nova3.client.mixin;

import com.nova3.client.movil.fotos.SelfiesCliente;
import com.nova3.movil.fotos.Selfies;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Quien se hace un selfie con el móvil se dibuja con el brazo del móvil levantado y estirado hacia él (con el palo,
 * hacia la punta del palo). Se pone al final de la pose de siempre; el modelo del jugador copia luego el brazo a la manga.
 */
@Mixin(HumanoidModel.class)
public abstract class PoseSelfieMixin {

    @Shadow
    @Final
    public ModelPart rightArm;

    @Shadow
    @Final
    public ModelPart leftArm;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void nova3$brazoDelSelfie(LivingEntity entidad, float paso, float cuantoPaso, float edad, float yawCabeza, float pitchCabeza, CallbackInfo ci) {
        if (!(entidad instanceof Player j) || SelfiesCliente.modo(j) == Selfies.NADA) return;
        boolean derecho = SelfiesCliente.brazo(j) == HumanoidArm.RIGHT;
        // la fracción del tic que se dibuja (la edad que recibe el modelo son los tics más esa fracción)
        float parcial = Math.max(0.0F, Math.min(1.0F, edad - j.tickCount));
        SelfiesCliente.posar(j, derecho ? rightArm : leftArm, derecho, yawCabeza, pitchCabeza, parcial);
    }
}
