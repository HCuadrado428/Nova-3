package com.nova3.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.nova3.client.pociones.EspejismoCliente;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Espejismo: el nombre de encima de la cabeza es el del imitado (con su etiqueta de rango, si la tiene). */
@Mixin(PlayerRenderer.class)
public abstract class EspejismoNombreMixin {

    @ModifyVariable(method = "renderNameTag(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/network/chat/Component;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), argsOnly = true)
    private Component nova3$nombre(Component nombre, @Local(argsOnly = true) AbstractClientPlayer jugador) {
        return EspejismoCliente.nombre(jugador, nombre);
    }
}
