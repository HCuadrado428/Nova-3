package com.nova3.registro;

import com.nova3.Nova3;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

/**
 * Las pestañas del creativo. Aquí solo está la pestaña; cada sistema mete sus objetos por su cuenta con
 * {@code ItemGroupEvents.modifyEntriesEvent(Pestanas.PRINCIPAL)}, en el orden en que se registran en {@code Nova3}.
 */
public final class Pestanas {

    private Pestanas() {}

    public static final ResourceKey<CreativeModeTab> PRINCIPAL =
            ResourceKey.create(Registries.CREATIVE_MODE_TAB, Nova3.id("principal"));

    public static void registrar() {
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, PRINCIPAL, FabricItemGroup.builder()
                .title(Component.translatable("itemGroup.nova3.principal"))
                // el icono es el peluche de Nova; se busca por su id para no depender de los peluches
                .icon(() -> new ItemStack(BuiltInRegistries.ITEM.get(Nova3.id("peluche_nova"))))
                .build());
    }
}
