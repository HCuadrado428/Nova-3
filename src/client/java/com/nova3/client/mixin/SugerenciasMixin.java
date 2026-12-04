package com.nova3.client.mixin;

import com.nova3.client.admin.PanelCliente;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

/** Al completar nombres en el chat, el cliente no propone los de quienes están en vanish (los tiene en su lista para pintar la piel). */
@Mixin(ClientSuggestionProvider.class)
public abstract class SugerenciasMixin {

    @Inject(method = "getOnlinePlayerNames", at = @At("RETURN"), cancellable = true)
    private void nova3$sinVanishAlCompletar(CallbackInfoReturnable<Collection<String>> cir) {
        Collection<String> antes = cir.getReturnValue();
        Collection<String> ahora = PanelCliente.nombresSinVanish(antes);
        if (ahora != antes) cir.setReturnValue(ahora);
    }
}
