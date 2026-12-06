package com.nova3.mixin;

import com.nova3.admin.eventos.carrera.Competicion;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/**
 * Avisa a la búsqueda y la carrera cuando un jugador se teletransporta de verdad: todas las formas de
 * {@code teleportTo} de 1.20.1 (comandos, perlas, fruta coral, mods) y {@code teleportRelative}, y cuando cambia de
 * dimensión por un portal. Así no hace falta adivinarlo por la distancia (que falla con lag o con élitros). Solo avisa:
 * no cambia nada del teletransporte.
 */
@Mixin(ServerPlayer.class)
public abstract class TeletransporteMixin {

    private void nova3$avisar() {
        Competicion.teletransportado((ServerPlayer) (Object) this, "teletransporte");
    }

    @Inject(method = "teleportTo(DDD)V", at = @At("HEAD"))
    private void nova3$teletransporte(double x, double y, double z, CallbackInfo ci) {
        nova3$avisar();
    }

    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z", at = @At("HEAD"))
    private void nova3$teletransporteRelativo(ServerLevel l, double x, double y, double z, Set<RelativeMovement> rel, float giro, float inclinacion,
                                              CallbackInfoReturnable<Boolean> cir) {
        nova3$avisar();
    }

    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V", at = @At("HEAD"))
    private void nova3$teletransporteAMundo(ServerLevel l, double x, double y, double z, float giro, float inclinacion, CallbackInfo ci) {
        nova3$avisar();
    }

    @Inject(method = "teleportRelative(DDD)V", at = @At("HEAD"))
    private void nova3$teletransporteDesplazado(double x, double y, double z, CallbackInfo ci) {
        nova3$avisar();
    }

    /** Al volver de un portal (si otro mixin lo cancela, devuelve null y no ha cambiado de dimensión). */
    @Inject(method = "changeDimension", at = @At("RETURN"))
    private void nova3$cambioDeDimension(ServerLevel destino, CallbackInfoReturnable<Entity> cir) {
        if (cir.getReturnValue() != null) Competicion.teletransportado((ServerPlayer) (Object) this, "dimension");
    }
}
