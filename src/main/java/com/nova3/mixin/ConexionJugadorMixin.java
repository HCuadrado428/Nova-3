package com.nova3.mixin;

import com.nova3.admin.Creativo;
import com.nova3.admin.Vanish;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lo que entra y sale por la conexión de un jugador:
 * <ul>
 *   <li>quien sale en vanish no se anuncia: el «ha abandonado la partida» solo les llega a quienes pueden verlo;</li>
 *   <li>las entradas de la lista de jugadores que se le mandan van sin los que están en vanish, si no puede verlos;</li>
 *   <li>lo que su cliente dice coger en creativo pasa por el límite de su rango.</li>
 * </ul>
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ConexionJugadorMixin {

    @Shadow
    public ServerPlayer player;

    @WrapOperation(method = "onDisconnect", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void nova3$salidaEnVanish(PlayerList lista, Component mensaje, boolean barra, Operation<Void> original) {
        if (Vanish.esta(player)) Vanish.avisarAQuienVe(player, mensaje);
        else original.call(lista, mensaje, barra);
    }

    @ModifyVariable(method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V", at = @At("HEAD"), argsOnly = true)
    private Packet<?> nova3$listaSinVanish(Packet<?> paquete) {
        return paquete instanceof ClientboundPlayerInfoUpdatePacket lista ? Vanish.paraQuien(player, lista) : paquete;
    }

    @Inject(method = "handleSetCreativeModeSlot", at = @At("HEAD"), cancellable = true)
    private void nova3$creativoPorRango(ServerboundSetCreativeModeSlotPacket paquete, CallbackInfo ci) {
        // esto llega primero en el hilo de red: el juego lo vuelve a llamar en el del servidor, y ahí es donde se mira
        if (!player.server.isSameThread()) return;
        if (!Creativo.dejarPoner(player, paquete.getSlotNum(), paquete.getItem())) ci.cancel();
    }

    @Inject(method = "handleContainerClick", at = @At("HEAD"), cancellable = true)
    private void nova3$clonarPorRango(ServerboundContainerClickPacket paquete, CallbackInfo ci) {
        if (!player.server.isSameThread()) return;
        if (!Creativo.dejarClonar(player, paquete.getContainerId(), paquete.getClickType(), paquete.getSlotNum(), paquete.getButtonNum())) ci.cancel();
    }
}
