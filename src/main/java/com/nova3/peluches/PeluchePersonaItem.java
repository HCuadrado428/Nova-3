package com.nova3.peluches;

import com.nova3.registro.Sonidos;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * El peluche en la mano. Agachado te lo pones en la cabeza. Portado de Miscelánea.
 */
public class PeluchePersonaItem extends BlockItem implements Equipable {

    /** Cuál de los peluches es, para que cada uno suene distinto. */
    private final int indice;

    public PeluchePersonaItem(Block b, Properties p, int indice) {
        super(b, p);
        this.indice = indice;
    }

    /** Su posición en {@link Peluches#NOMBRES}. */
    public int indice() {
        return indice;
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    @Override
    public SoundEvent getEquipSound() {
        return Sonidos.PEL_ABRAZO;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level l, Player j, InteractionHand m) {
        // agachado: se lo pone en la cabeza
        if (j.isShiftKeyDown()) return swapWithEquipmentSlot(this, l, j, m);
        return InteractionResultHolder.pass(j.getItemInHand(m));
    }

    @Override
    public void appendHoverText(ItemStack s, @Nullable Level l, List<Component> t, TooltipFlag f) {
        for (int i = 1; i <= 3; i++)
            t.add(Component.translatable("tooltip.nova3.peluche.ayuda" + i).withStyle(ChatFormatting.GRAY));
    }
}
