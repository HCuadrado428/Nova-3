package com.nova3.mixin;

import com.nova3.pociones.Golpes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Niebla viviente: un monstruo no fija como objetivo, de lejos, a quien la lleva. */
@Mixin(Mob.class)
public abstract class MobPocionesMixin {

    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void nova3$niebla(LivingEntity objetivo, CallbackInfo ci) {
        Mob yo = (Mob) (Object) this;
        if (!yo.level().isClientSide && !Golpes.loVe(yo, objetivo)) ci.cancel();
    }
}
