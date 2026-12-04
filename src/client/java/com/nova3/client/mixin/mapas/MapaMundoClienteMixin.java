package com.nova3.client.mixin.mapas;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.nova3.client.admin.MapasCliente;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/** Cuando un minimapa pide lo que hay a la vista o los jugadores del mundo, no le llegan los que están en vanish. Ver {@link MapasCliente}. */
@Mixin(ClientLevel.class)
public abstract class MapaMundoClienteMixin {

    @ModifyReturnValue(method = "entitiesForRendering", at = @At("RETURN"))
    private Iterable<Entity> nova3$sinVanishParaElMapa(Iterable<Entity> entidades) {
        return MapasCliente.sinOcultosAlRecorrer(entidades);
    }

    @ModifyReturnValue(method = "players", at = @At("RETURN"))
    private List<AbstractClientPlayer> nova3$jugadoresSinVanishParaElMapa(List<AbstractClientPlayer> jugadores) {
        return MapasCliente.sinOcultos(jugadores);
    }
}
