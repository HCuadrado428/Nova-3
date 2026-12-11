package com.nova3.banco;

import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * El dinero en mano: esmeraldas (valen 1) y bloques de esmeralda (valen 9). Solo cuenta lo que hay en las 36 casillas
 * del inventario, y solo esmeraldas corrientes: una con nombre o con datos propios no se toca.
 *
 * <p>Aquí no se crea ni se pierde nada: {@link #cobrar} quita exactamente lo que se le pide o no quita nada, y
 * {@link #dar} dice cuánto ha podido meter de verdad. Nunca se tira nada al suelo.
 */
public final class Dinero {

    private Dinero() {}

    /** Lo que vale un bloque de esmeralda. */
    public static final int VALOR_BLOQUE = 9;

    private static boolean es(ItemStack s, Item que) {
        return !s.isEmpty() && s.is(que) && !s.hasTag();
    }

    private static long contar(Inventory inv, Item que) {
        long n = 0;
        for (ItemStack s : inv.items)
            if (es(s, que)) n += s.getCount();
        return n;
    }

    /**
     * Lo que vale cada unidad de esa pila como dinero para el banco y el cajero: 1 una esmeralda y {@link #VALOR_BLOQUE}
     * un bloque de esmeralda (los dos sin datos propios); 0 si no es dinero.
     */
    public static int valorFacial(ItemStack s) {
        return es(s, Items.EMERALD) ? 1 : es(s, Items.EMERALD_BLOCK) ? VALOR_BLOQUE : 0;
    }

    /** Cuántas esmeraldas sueltas lleva. */
    public static long sueltas(Player j) {
        return contar(j.getInventory(), Items.EMERALD);
    }

    /** Cuántos bloques de esmeralda lleva. */
    public static long bloques(Player j) {
        return contar(j.getInventory(), Items.EMERALD_BLOCK);
    }

    /** Cuánto dinero lleva encima. */
    public static long enInventario(Player j) {
        return sueltas(j) + bloques(j) * VALOR_BLOQUE;
    }

    /** Quita hasta {@code n} objetos de ese tipo, empezando por las últimas casillas. */
    private static void quitar(Inventory inv, Item que, long n) {
        NonNullList<ItemStack> casillas = inv.items;
        for (int i = casillas.size() - 1; i >= 0 && n > 0; i--) {
            ItemStack s = casillas.get(i);
            if (!es(s, que)) continue;
            int k = (int) Math.min(n, s.getCount());
            s.shrink(k);
            n -= k;
            if (s.isEmpty()) casillas.set(i, ItemStack.EMPTY);
        }
    }

    /** Mete hasta {@code n} objetos de ese tipo: primero en montones empezados y luego en casillas vacías. @return cuántos han cabido */
    private static long meter(Inventory inv, Item que, long n) {
        if (n <= 0) return 0;
        NonNullList<ItemStack> casillas = inv.items;
        int tope = que.getMaxStackSize();
        long faltan = n;
        for (int i = 0; i < casillas.size() && faltan > 0; i++) {
            ItemStack s = casillas.get(i);
            if (!es(s, que) || s.getCount() >= tope) continue;
            int k = (int) Math.min(faltan, tope - s.getCount());
            s.grow(k);
            faltan -= k;
        }
        for (int i = 0; i < casillas.size() && faltan > 0; i++) {
            if (!casillas.get(i).isEmpty()) continue;
            int k = (int) Math.min(faltan, tope);
            casillas.set(i, new ItemStack(que, k));
            faltan -= k;
        }
        return n - faltan;
    }

    /**
     * Quita del inventario exactamente {@code n} de dinero. Gasta primero bloques enteros y el resto en esmeraldas
     * sueltas; si no hay sueltas bastantes, rompe un bloque más y devuelve el cambio en esmeraldas. Si el cambio no
     * cabe, no se hace nada y el inventario queda como estaba.
     *
     * @return si se ha quitado (todo o nada)
     */
    public static boolean cobrar(Player j, long n) {
        Inventory inv = j.getInventory();
        long sueltas = contar(inv, Items.EMERALD), bloques = contar(inv, Items.EMERALD_BLOCK);
        if (n <= 0 || n > sueltas + bloques * VALOR_BLOQUE) return false;
        long b = Math.min(bloques, n / VALOR_BLOQUE), e = n - b * VALOR_BLOQUE, cambio = 0;
        if (e > sueltas) {
            // aquí siempre queda algún bloque más: si no, con las sueltas habría bastado
            b++;
            cambio = b * VALOR_BLOQUE - n;
            e = 0;
        }
        List<ItemStack> antes = new ArrayList<>(inv.items.size());
        for (ItemStack s : inv.items) antes.add(s.copy());
        quitar(inv, Items.EMERALD_BLOCK, b);
        quitar(inv, Items.EMERALD, e);
        if (meter(inv, Items.EMERALD, cambio) != cambio) {
            for (int i = 0; i < antes.size(); i++) inv.items.set(i, antes.get(i));
            inv.setChanged();
            return false;
        }
        inv.setChanged();
        return true;
    }

    /**
     * Mete en el inventario hasta {@code n} de dinero con los menos objetos posibles: bloques y, lo que no llega a un
     * bloque, esmeraldas sueltas. Si los bloques no caben, lo que falta se intenta en esmeraldas sueltas. Lo que no
     * quepa no se da.
     *
     * @return cuánto dinero se ha dado de verdad (de 0 a {@code n})
     */
    public static long dar(Player j, long n) {
        if (n <= 0) return 0;
        Inventory inv = j.getInventory();
        long dado = meter(inv, Items.EMERALD_BLOCK, n / VALOR_BLOQUE) * VALOR_BLOQUE;
        dado += meter(inv, Items.EMERALD, n - dado);
        if (dado > 0) inv.setChanged();
        return dado;
    }
}
