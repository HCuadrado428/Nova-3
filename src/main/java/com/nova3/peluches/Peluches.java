package com.nova3.peluches;

import com.nova3.Nova3;
import com.nova3.registro.Pestanas;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * La lista de peluches del staff.
 *
 * <p>Para añadir uno nuevo basta con poner su nombre al final de {@link #NOMBRES} y dejar sus recursos como los de
 * los demás ({@code blockstates}, {@code models}, {@code textures/block/peluche_<nombre>.png}, tabla de botín) y su
 * nombre en los dos idiomas ({@code block.nova3.peluche_<nombre>}). El bloque, el objeto y la pestaña salen solos.
 * {@code herramientas/comprobar_recursos.py} avisa de lo que falte.
 */
public final class Peluches {

    private Peluches() {}

    /**
     * Los peluches que existen. El orden es el que sale en la pestaña del creativo, y la posición de cada uno decide
     * su tono de voz: los nuevos, siempre al final.
     */
    public static final String[] NOMBRES = {
            "doug", "nikki", "aaron", "nova", "yayi", "cloud", "kyo",
    };

    /** Bloques ya registrados, por nombre. Se rellena en {@link #registrar()}. */
    public static final Map<String, PeluchePersonaBlock> BLOQUES = new LinkedHashMap<>();
    /** Objetos ya registrados, por nombre. Se rellena en {@link #registrar()}. */
    public static final Map<String, PeluchePersonaItem> OBJETOS = new LinkedHashMap<>();

    /** El peluche por los aires, cuando se lanza. Se rellena en {@link #registrar()}. */
    public static EntityType<PelucheVueloEntity> VUELO;

    /** El id de registro de un peluche. */
    public static String id(String nombre) {
        return "peluche_" + nombre;
    }

    /** Si eso es un peluche del staff. */
    public static boolean esPeluche(ItemStack st) {
        return !st.isEmpty() && st.getItem() instanceof PeluchePersonaItem;
    }

    /** Si el jugador lleva algún peluche encima: en el inventario, en la cabeza o en la mano secundaria. */
    public static boolean llevaPeluche(Player j) {
        for (ItemStack st : j.getInventory().items)
            if (esPeluche(st)) return true;
        return esPeluche(j.getItemBySlot(EquipmentSlot.HEAD)) || esPeluche(j.getOffhandItem());
    }

    public static void registrar() {
        for (int i = 0; i < NOMBRES.length; i++) {
            String n = NOMBRES[i];
            PeluchePersonaBlock bloque = Registry.register(BuiltInRegistries.BLOCK, Nova3.id(id(n)),
                    new PeluchePersonaBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOL).strength(0.5F)
                            .sound(SoundType.WOOL).noOcclusion(), i));
            PeluchePersonaItem objeto = Registry.register(BuiltInRegistries.ITEM, Nova3.id(id(n)),
                    new PeluchePersonaItem(bloque, new Item.Properties().rarity(Rarity.RARE), i));
            BLOQUES.put(n, bloque);
            OBJETOS.put(n, objeto);
        }
        ItemGroupEvents.modifyEntriesEvent(Pestanas.PRINCIPAL).register(pestana -> OBJETOS.values().forEach(pestana::accept));
        VUELO = Registry.register(BuiltInRegistries.ENTITY_TYPE, Nova3.id("peluche_vuelo"),
                EntityType.Builder.<PelucheVueloEntity>of(PelucheVueloEntity::new, MobCategory.MISC)
                        .sized(0.4F, 0.4F).clientTrackingRange(8).updateInterval(1).noSummon().build("peluche_vuelo"));
    }
}
