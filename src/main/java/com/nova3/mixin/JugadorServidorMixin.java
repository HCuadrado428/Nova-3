package com.nova3.mixin;

import com.nova3.admin.Etiquetas;
import com.nova3.admin.Vanish;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** El nombre del jugador en el tabulador (con su etiqueta) y el mensaje de su muerte si está en vanish. */
@Mixin(ServerPlayer.class)
public abstract class JugadorServidorMixin {

    @Inject(method = "getTabListDisplayName", at = @At("HEAD"), cancellable = true)
    private void nova3$nombreEnElTabulador(CallbackInfoReturnable<Component> cir) {
        Component nombre = Etiquetas.nombreTab((ServerPlayer) (Object) this);
        if (nombre != null) cir.setReturnValue(nombre);
    }

    @WrapOperation(method = "die", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void nova3$muerteEnVanish(PlayerList lista, Component mensaje, boolean barra, Operation<Void> original) {
        ServerPlayer yo = (ServerPlayer) (Object) this;
        if (Vanish.esta(yo)) Vanish.soloAQuienVe(yo, mensaje);
        else original.call(lista, mensaje, barra);
    }
}
