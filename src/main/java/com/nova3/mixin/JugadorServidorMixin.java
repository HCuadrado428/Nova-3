package com.nova3.mixin;

import com.nova3.admin.Etiquetas;
import com.nova3.admin.Vanish;
import com.nova3.admin.eventos.Pinata;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.damagesource.DamageSource;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * El nombre del jugador en el tabulador (con su etiqueta), el mensaje de su muerte si está en vanish, y el daño que
 * recibe mientras hay una piñata (se mira lo primero de todo: antes que el PvP, los equipos o el creativo).
 */
@Mixin(ServerPlayer.class)
public abstract class JugadorServidorMixin {

    @Inject(method = "getTabListDisplayName", at = @At("HEAD"), cancellable = true)
    private void nova3$nombreEnElTabulador(CallbackInfoReturnable<Component> cir) {
        Component nombre = Etiquetas.nombreTab((ServerPlayer) (Object) this);
        if (nombre != null) cir.setReturnValue(nombre);
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void nova3$pinata(DamageSource fuente, float cantidad, CallbackInfoReturnable<Boolean> cir) {
        if (!Pinata.EVENTO.permitirDano((ServerPlayer) (Object) this, fuente)) cir.setReturnValue(false);
    }

    @WrapOperation(method = "die", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void nova3$muerteEnVanish(PlayerList lista, Component mensaje, boolean barra, Operation<Void> original) {
        ServerPlayer yo = (ServerPlayer) (Object) this;
        if (Vanish.esta(yo)) Vanish.soloAQuienVe(yo, mensaje);
        else original.call(lista, mensaje, barra);
    }
}
