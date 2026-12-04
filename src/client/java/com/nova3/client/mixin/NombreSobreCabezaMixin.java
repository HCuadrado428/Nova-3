package com.nova3.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nova3.admin.Etiquetas;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A quien está en vanish no se le pinta el nombre encima de la cabeza, salvo para quien puede verlo. */
@Mixin(PlayerRenderer.class)
public abstract class NombreSobreCabezaMixin {

    @Inject(method = "renderNameTag(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/network/chat/Component;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true)
    private void nova3$sinNombreEnVanish(AbstractClientPlayer jugador, Component nombre, PoseStack pila, MultiBufferSource bufer, int luz, CallbackInfo ci) {
        if (!Etiquetas.clienteVeVanish && Etiquetas.CLIENTE_VANISH.contains(jugador.getUUID())) ci.cancel();
    }
}
