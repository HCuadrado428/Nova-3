package com.nova3.client.admin;

import com.nova3.Nova3;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * El creativo por rango en el cliente. Dos cosas:
 * <ul>
 *   <li>lo que <b>este jugador</b> puede coger en creativo, según se lo ha dicho el servidor: con eso su pantalla del
 *       creativo no le enseña los objetos ni las pestañas que no puede usar. Es solo para no confundir: quien decide
 *       de verdad es el servidor;</li>
 *   <li>las pestañas del creativo y sus objetos, para el selector del panel (el contenido de las pestañas solo se
 *       calcula en el cliente).</li>
 * </ul>
 */
public final class CreativoCliente {

    private CreativoCliente() {}

    /** Los objetos que este jugador puede coger en creativo, o null si no tiene límite. */
    private static volatile Set<Item> permitidos;
    /** De cada pestaña, la lista de objetos con la que se calculó si se esconde y el resultado. */
    private static final Map<CreativeModeTab, Object[]> ESCONDIDAS = new IdentityHashMap<>();

    static void poner(Set<Item> objetos) {
        permitidos = objetos;
        synchronized (ESCONDIDAS) {
            ESCONDIDAS.clear();
        }
    }

    /** Si el rango de este jugador le limita el creativo. */
    public static boolean limitado() {
        return permitidos != null;
    }

    /** Si este jugador puede coger eso en creativo. */
    public static boolean permitido(ItemStack pila) {
        Set<Item> p = permitidos;
        return p == null || pila.isEmpty() || p.contains(pila.getItem()) && !com.nova3.admin.Creativo.conPocionVetada(pila);
    }

    /** Si esa pestaña del creativo no tiene nada que este jugador pueda coger: entonces no se le enseña. */
    public static boolean escondida(CreativeModeTab pestana, Collection<ItemStack> suyos) {
        Set<Item> p = permitidos;
        if (p == null || pestana.getType() != CreativeModeTab.Type.CATEGORY) return false;
        synchronized (ESCONDIDAS) {
            Object[] antes = ESCONDIDAS.get(pestana);
            if (antes != null && antes[0] == suyos) return (Boolean) antes[1];
            boolean ninguno = true;
            for (ItemStack pila : suyos)
                if (p.contains(pila.getItem())) {
                    ninguno = false;
                    break;
                }
            ESCONDIDAS.put(pestana, new Object[]{suyos, ninguno});
            return ninguno;
        }
    }

    // ------------------------------------------------------------------ para el selector del panel

    /**
     * Las pestañas del creativo que tienen objetos, con su contenido calculado igual que lo calcula la pantalla del
     * creativo de este jugador (así no se recalcula dos veces cada vez que se abre una u otra).
     */
    public static List<CreativeModeTab> pestanas() {
        Minecraft mc = Minecraft.getInstance();
        List<CreativeModeTab> l = new ArrayList<>();
        if (mc.player == null || mc.level == null) return l;
        try {
            CreativeModeTabs.tryRebuildTabContents(mc.player.connection.enabledFeatures(),
                    mc.options.operatorItemsTab().get() && mc.player.canUseGameMasterBlocks(), mc.level.registryAccess());
        } catch (RuntimeException e) {
            // otro mod puede fallar al llenar su pestaña: se sigue con lo que haya
            Nova3.LOG.warn("No se han podido calcular las pestañas del creativo", e);
        }
        for (CreativeModeTab t : CreativeModeTabs.allTabs())
            if (t.getType() == CreativeModeTab.Type.CATEGORY && !t.getDisplayItems().isEmpty()) l.add(t);
        return l;
    }

    /** El id de una pestaña ({@code minecraft:building_blocks}), o "" si no está registrada. */
    public static String id(CreativeModeTab pestana) {
        ResourceLocation id = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(pestana);
        return id == null ? "" : id.toString();
    }

    /** Los objetos de una pestaña, sin repetir (una pestaña puede traer el mismo objeto muchas veces: pociones, libros...). */
    public static List<Item> objetos(CreativeModeTab pestana) {
        Set<Item> l = new LinkedHashSet<>();
        for (ItemStack pila : pestana.getDisplayItems())
            if (!pila.isEmpty()) l.add(pila.getItem());
        return new ArrayList<>(l);
    }
}
