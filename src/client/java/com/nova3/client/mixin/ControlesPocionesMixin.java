package com.nova3.client.mixin;

import com.nova3.client.pociones.ControlesCliente;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Controles cambiados, mareo y sedante fuerte: se tocan las teclas justo después de que el juego las lea. */
@Mixin(LocalPlayer.class)
public abstract class ControlesPocionesMixin {

    @Inject(method = "aiStep", at = @At(value = "INVOKE", shift = At.Shift.AFTER, target = "Lnet/minecraft/client/player/Input;tick(ZF)V"))
    private void nova3$controles(CallbackInfo ci) {
        ControlesCliente.cambiar((LocalPlayer) (Object) this);
    }
}
