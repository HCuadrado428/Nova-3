package com.nova3.client.mixin.mapas;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.nova3.client.admin.MapasCliente;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * Cuando un minimapa busca entidades en una zona del mundo del cliente, no le llegan los que están en vanish. Ver
 * {@link MapasCliente}. (El mundo del servidor de una partida de un jugador pasa por aquí también: se deja como está.)
 */
@Mixin(Level.class)
public abstract class MapaMundoMixin {

    @ModifyReturnValue(method = "getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;",
            at = @At("RETURN"))
    private List<Entity> nova3$sinVanishParaElMapa(List<Entity> entidades) {
        return ((Level) (Object) this).isClientSide ? MapasCliente.sinOcultos(entidades) : entidades;
    }

    @ModifyReturnValue(method = "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;",
            at = @At("RETURN"))
    private <T extends Entity> List<T> nova3$sinVanishPorTipoParaElMapa(List<T> entidades) {
        return ((Level) (Object) this).isClientSide ? MapasCliente.sinOcultos(entidades) : entidades;
    }
}
