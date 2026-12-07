package com.nova3.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.nova3.pociones.ObjetoSuelto;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Imán: lo que suelta un jugador al morir es suyo (el juego no lo apunta), para que el imán de otro no se lo lleve. */
@Mixin(Inventory.class)
public abstract class InventarioPocionesMixin {

    @WrapOperation(method = "dropAll", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;"))
    private ItemEntity nova3$alMorir(Player jugador, ItemStack objeto, boolean alrededor, boolean conNombre, Operation<ItemEntity> original) {
        ItemEntity suelto = original.call(jugador, objeto, alrededor, conNombre);
        if (suelto != null) ((ObjetoSuelto) suelto).nova3$deMuerto(jugador.getUUID());
        return suelto;
    }
}
