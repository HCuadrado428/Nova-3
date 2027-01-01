package com.hcuadrado.vinilos;

import net.minecraft.client.item.TooltipContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;

import java.util.List;

/** Un único objeto para todos los discos; cuál es va en el NBT "Album". */
public class ViniloItem extends Item {
    private static final String CLAVE = "Album";

    public ViniloItem(Settings ajustes) {
        super(ajustes);
    }

    public static ItemStack de(Album a) {
        ItemStack s = new ItemStack(Vinilos.VINILO);
        s.getOrCreateNbt().putString(CLAVE, a.id());
        return s;
    }

    public static String idAlbum(ItemStack s) {
        NbtCompound n = s.getNbt();
        return n != null && n.contains(CLAVE) ? n.getString(CLAVE) : null;
    }

    public static Album album(ItemStack s) {
        return Biblioteca.buscar(idAlbum(s));
    }

    @Override
    public Text getName(ItemStack s) {
        Album a = album(s);
        if (a != null) return Text.literal(a.titulo());
        String id = idAlbum(s);
        return id == null ? super.getName(s) : Text.translatable("vinilos.desconocido", id);
    }

    @Override
    public void appendTooltip(ItemStack s, World mundo, List<Text> lineas, TooltipContext contexto) {
        Album a = album(s);
        if (a == null) return;
        if (!a.artista().isEmpty()) lineas.add(Text.literal(a.artista()).formatted(Formatting.GRAY));
        int total = a.canciones().size();
        lineas.add(Text.translatable("vinilos.canciones", total).formatted(Formatting.DARK_GRAY));
        int listas = a.conAudio();
        if (listas == 0) lineas.add(Text.translatable("vinilos.sin_audio", a.id()).formatted(Formatting.RED));
        else if (listas < total) lineas.add(Text.translatable("vinilos.audio_parcial", listas, total).formatted(Formatting.YELLOW));
    }
}
