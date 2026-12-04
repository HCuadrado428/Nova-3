package com.nova3.mixin;

import com.nova3.admin.Vanish;
import net.minecraft.commands.CommandSourceStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

/** Al completar nombres de jugadores en un comando, el servidor no propone los de quienes están en vanish. */
@Mixin(CommandSourceStack.class)
public abstract class FuenteComandosMixin {

    @Inject(method = "getOnlinePlayerNames", at = @At("RETURN"), cancellable = true)
    private void nova3$sinVanishAlCompletar(CallbackInfoReturnable<Collection<String>> cir) {
        Collection<String> antes = cir.getReturnValue();
        Collection<String> ahora = Vanish.nombresSinVanish((CommandSourceStack) (Object) this, antes);
        if (ahora != antes) cir.setReturnValue(ahora);
    }
}
