package com.nova3.movil;

import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/** Teñir la carcasa: un móvil y un tinte, en cualquier sitio de la mesa. Se puede volver a teñir las veces que haga falta. */
public class MovilTinteReceta extends CustomRecipe {

    public MovilTinteReceta(ResourceLocation id, CraftingBookCategory categoria) {
        super(id, categoria);
    }

    /** El móvil y el tinte que hay en la mesa, o null si no hay exactamente uno de cada y nada más. */
    private static ItemStack[] buscar(CraftingContainer mesa) {
        ItemStack movil = ItemStack.EMPTY, tinte = ItemStack.EMPTY;
        for (int i = 0; i < mesa.getContainerSize(); i++) {
            ItemStack s = mesa.getItem(i);
            if (s.isEmpty()) continue;
            if (s.is(Movil.MOVIL) && movil.isEmpty()) movil = s;
            else if (s.getItem() instanceof DyeItem && tinte.isEmpty()) tinte = s;
            else return null;
        }
        return movil.isEmpty() || tinte.isEmpty() ? null : new ItemStack[]{movil, tinte};
    }

    @Override
    public boolean matches(CraftingContainer mesa, Level l) {
        return buscar(mesa) != null;
    }

    @Override
    public ItemStack assemble(CraftingContainer mesa, RegistryAccess acceso) {
        ItemStack[] r = buscar(mesa);
        if (r == null) return ItemStack.EMPTY;
        ItemStack pintado = r[0].copyWithCount(1);
        pintado.getOrCreateTag().putInt(MovilItem.COLOR, MovilItem.colorDeTinte(((DyeItem) r[1].getItem()).getDyeColor()));
        return pintado;
    }

    @Override
    public boolean canCraftInDimensions(int ancho, int alto) {
        return ancho * alto >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return Movil.TINTE;
    }
}
