package com.nova3.mixin;

import com.nova3.admin.moderar.Moderacion;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ServerboundPickItemPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.server.network.FilteredText;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.List;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundTeleportToEntityPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lo que el servidor no le deja hacer a un jugador congelado ({@link Moderacion#congelado}), mire lo que mire su
 * cliente: aquí llega cada paquete que manda, y lo que no vale se tira antes de que el juego lo atienda.
 * <ul>
 *   <li>moverse: se le devuelve a su sitio (el que tiene en el servidor);</li>
 *   <li>romper, soltar o cambiar objetos de mano, poner bloques y usar objetos: no pasa nada y su cliente vuelve a ver
 *       el bloque y su inventario como están de verdad;</li>
 *   <li>pegar o usar entidades, mover objetos en un inventario, moverse en una montura o saltar a otro en espectador;</li>
 *   <li>escribir en un cartel o en un libro, y coger un bloque con la rueda (en creativo).</li>
 * </ul>
 * Los carteles y los libros tampoco los escribe uno silenciado ({@link Moderacion#silenciadoConAviso}): los leen los demás.
 * Los comandos los corta {@code ComandosMixin} y los portales, {@code CongelarJugadorMixin}. Como el servidor ya no
 * atiende sus movimientos, tampoco se le echa por «volar» si se quedó en el aire (ni él ni su montura).
 *
 * <p>Cada paquete llega primero en el hilo de red y el juego lo vuelve a mandar al hilo del servidor: se mira en el
 * segundo.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class CongelarMixin {

    @Shadow
    public ServerPlayer player;

    @Shadow
    private boolean clientIsFloating;

    @Shadow
    private boolean clientVehicleIsFloating;

    @Unique
    private boolean nova3$congelado() {
        return player.server.isSameThread() && Moderacion.congelado(player);
    }

    @Unique
    private void nova3$volverASuSitio() {
        ((ServerGamePacketListenerImpl) (Object) this).teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
    }

    /** Lo que su cliente cree que ha cambiado en ese bloque (y en el de al lado) vuelve a como está de verdad. */
    @Unique
    private void nova3$bloqueComoEstaba(BlockPos pos, int secuencia) {
        ServerGamePacketListenerImpl yo = (ServerGamePacketListenerImpl) (Object) this;
        yo.send(new ClientboundBlockUpdatePacket(player.level(), pos));
        yo.send(new ClientboundBlockChangedAckPacket(secuencia));
    }

    @Unique
    private void nova3$inventarioComoEstaba() {
        player.inventoryMenu.sendAllDataToRemote();
        if (player.containerMenu != player.inventoryMenu) player.containerMenu.sendAllDataToRemote();
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void nova3$noVuelaSiEstaCongelado(CallbackInfo ci) {
        if (Moderacion.congelado(player)) {
            clientIsFloating = false;
            clientVehicleIsFloating = false;
        }
    }

    /** Ni congelado ni silenciado escribe en un cartel: su cliente vuelve a ver el cartel como está. */
    @Inject(method = "updateSignText", at = @At("HEAD"), cancellable = true)
    private void nova3$noEscribeCarteles(ServerboundSignUpdatePacket paquete, List<FilteredText> lineas, CallbackInfo ci) {
        if (!nova3$congelado() && !(player.server.isSameThread() && Moderacion.silenciadoConAviso(player))) return;
        ci.cancel();
        BlockEntity cartel = player.level().getBlockEntity(paquete.getPos());
        if (cartel != null) {
            Packet<ClientGamePacketListener> como = cartel.getUpdatePacket();
            if (como != null) ((ServerGamePacketListenerImpl) (Object) this).send(como);
        }
    }

    /** Ni congelado ni silenciado escribe (ni firma) un libro. */
    @Inject(method = "updateBookContents", at = @At("HEAD"), cancellable = true)
    private void nova3$noEscribeLibros(List<FilteredText> paginas, int hueco, CallbackInfo ci) {
        if (!nova3$congelado() && !(player.server.isSameThread() && Moderacion.silenciadoConAviso(player))) return;
        ci.cancel();
        nova3$inventarioComoEstaba();
    }

    @Inject(method = "signBook", at = @At("HEAD"), cancellable = true)
    private void nova3$noFirmaLibros(FilteredText titulo, List<FilteredText> paginas, int hueco, CallbackInfo ci) {
        if (!nova3$congelado() && !(player.server.isSameThread() && Moderacion.silenciadoConAviso(player))) return;
        ci.cancel();
        nova3$inventarioComoEstaba();
    }

    @Inject(method = "handlePickItem", at = @At("HEAD"), cancellable = true)
    private void nova3$noCogeConLaRueda(ServerboundPickItemPacket paquete, CallbackInfo ci) {
        if (!nova3$congelado()) return;
        ci.cancel();
        nova3$inventarioComoEstaba();
    }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"), cancellable = true)
    private void nova3$quieto(ServerboundMovePlayerPacket paquete, CallbackInfo ci) {
        if (!nova3$congelado()) return;
        ci.cancel();
        double x = paquete.getX(player.getX()), y = paquete.getY(player.getY()), z = paquete.getZ(player.getZ());
        if (Math.abs(x - player.getX()) > 1.0E-4 || Math.abs(y - player.getY()) > 1.0E-4 || Math.abs(z - player.getZ()) > 1.0E-4)
            nova3$volverASuSitio();
    }

    @Inject(method = "handleMoveVehicle", at = @At("HEAD"), cancellable = true)
    private void nova3$quietoMontado(ServerboundMoveVehiclePacket paquete, CallbackInfo ci) {
        if (nova3$congelado()) ci.cancel();
    }

    @Inject(method = "handleTeleportToEntityPacket", at = @At("HEAD"), cancellable = true)
    private void nova3$noSaltaAOtro(ServerboundTeleportToEntityPacket paquete, CallbackInfo ci) {
        if (nova3$congelado()) ci.cancel();
    }

    @Inject(method = "handlePlayerAction", at = @At("HEAD"), cancellable = true)
    private void nova3$noRompeNiSuelta(ServerboundPlayerActionPacket paquete, CallbackInfo ci) {
        if (!nova3$congelado()) return;
        ci.cancel();
        switch (paquete.getAction()) {
            case START_DESTROY_BLOCK, ABORT_DESTROY_BLOCK, STOP_DESTROY_BLOCK -> nova3$bloqueComoEstaba(paquete.getPos(), paquete.getSequence());
            default -> nova3$inventarioComoEstaba();
        }
    }

    @Inject(method = "handleUseItemOn", at = @At("HEAD"), cancellable = true)
    private void nova3$noPone(ServerboundUseItemOnPacket paquete, CallbackInfo ci) {
        if (!nova3$congelado()) return;
        ci.cancel();
        BlockPos pos = paquete.getHitResult().getBlockPos();
        nova3$bloqueComoEstaba(pos.relative(paquete.getHitResult().getDirection()), paquete.getSequence());
        nova3$bloqueComoEstaba(pos, paquete.getSequence());
        nova3$inventarioComoEstaba();
    }

    @Inject(method = "handleUseItem", at = @At("HEAD"), cancellable = true)
    private void nova3$noUsa(ServerboundUseItemPacket paquete, CallbackInfo ci) {
        if (!nova3$congelado()) return;
        ci.cancel();
        ((ServerGamePacketListenerImpl) (Object) this).send(new ClientboundBlockChangedAckPacket(paquete.getSequence()));
        nova3$inventarioComoEstaba();
    }

    @Inject(method = "handleInteract", at = @At("HEAD"), cancellable = true)
    private void nova3$noToca(ServerboundInteractPacket paquete, CallbackInfo ci) {
        if (nova3$congelado()) ci.cancel();
    }

    @Inject(method = "handleContainerClick", at = @At("HEAD"), cancellable = true)
    private void nova3$noMueveObjetos(ServerboundContainerClickPacket paquete, CallbackInfo ci) {
        if (!nova3$congelado()) return;
        ci.cancel();
        nova3$inventarioComoEstaba();
    }
}
