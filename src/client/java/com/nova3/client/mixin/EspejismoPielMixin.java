package com.nova3.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.nova3.client.pociones.EspejismoCliente;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Espejismo: quien imita a otro se dibuja con la piel, el modelo (fino o ancho) y la capa del imitado. El modelo decide
 * también qué dibujante usa el juego, así que con esto basta para que salga entero como el otro.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class EspejismoPielMixin {

    @ModifyReturnValue(method = "getSkinTextureLocation", at = @At("RETURN"))
    private ResourceLocation nova3$piel(ResourceLocation piel) {
        PlayerInfo otro = EspejismoCliente.imitado((AbstractClientPlayer) (Object) this);
        return otro == null ? piel : otro.getSkinLocation();
    }

    @ModifyReturnValue(method = "getModelName", at = @At("RETURN"))
    private String nova3$modelo(String modelo) {
        PlayerInfo otro = EspejismoCliente.imitado((AbstractClientPlayer) (Object) this);
        return otro == null ? modelo : otro.getModelName();
    }

    @ModifyReturnValue(method = "getCloakTextureLocation", at = @At("RETURN"))
    private ResourceLocation nova3$capa(ResourceLocation capa) {
        PlayerInfo otro = EspejismoCliente.imitado((AbstractClientPlayer) (Object) this);
        return otro == null ? capa : otro.getCapeLocation();
    }
}
