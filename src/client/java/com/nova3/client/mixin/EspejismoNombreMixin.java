package com.nova3.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.nova3.client.pociones.EspejismoCliente;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Score;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Espejismo: el nombre de encima de la cabeza es el del imitado (sin etiqueta de rango), y la puntuación de debajo, la suya. */
@Mixin(PlayerRenderer.class)
public abstract class EspejismoNombreMixin {

    @ModifyVariable(method = "renderNameTag(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/network/chat/Component;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), argsOnly = true)
    private Component nova3$nombre(Component nombre, @Local(argsOnly = true) AbstractClientPlayer jugador) {
        return EspejismoCliente.nombre(jugador, nombre);
    }

    @WrapOperation(method = "renderNameTag(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/network/chat/Component;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/scores/Scoreboard;getOrCreatePlayerScore(Ljava/lang/String;Lnet/minecraft/world/scores/Objective;)Lnet/minecraft/world/scores/Score;"))
    private Score nova3$puntuacion(Scoreboard marcador, String nombre, Objective objetivo, Operation<Score> original,
                                   @Local(argsOnly = true) AbstractClientPlayer jugador) {
        return original.call(marcador, EspejismoCliente.nombrePuntuacion(jugador, nombre), objetivo);
    }
}
