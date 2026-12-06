package com.nova3.mixin;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Las recetas del soporte de pociones: en 1.20.1 {@code PotionBrewing.addMix} es privado. */
@Mixin(PotionBrewing.class)
public interface AlquimiaInvoker {

    @Invoker("addMix")
    static void nova3$mezcla(Potion de, Item ingrediente, Potion a) {
        throw new AssertionError();
    }
}
