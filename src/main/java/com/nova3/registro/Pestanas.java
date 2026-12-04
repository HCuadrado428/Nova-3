package com.nova3.registro;

import com.nova3.Nova3;
import com.nova3.peluches.Peluches;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

/** Las pestañas del creativo. Todo objeto nuevo se mete en una. */
public final class Pestanas {

    private Pestanas() {}

    public static final ResourceKey<CreativeModeTab> PRINCIPAL =
            ResourceKey.create(Registries.CREATIVE_MODE_TAB, Nova3.id("principal"));

    /** Hay que llamarlo después de registrar los objetos que salen en las pestañas. */
    public static void registrar() {
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, PRINCIPAL, FabricItemGroup.builder()
                .title(Component.translatable("itemGroup.nova3.principal"))
                .icon(() -> new ItemStack(Peluches.OBJETOS.get("nova")))
                .displayItems((parametros, salida) -> Peluches.OBJETOS.values().forEach(salida::accept))
                .build());
    }
}
