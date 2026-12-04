package com.nova3.movil.linterna;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * El registro de las luces que ha puesto la linterna, guardado con el mundo ({@code data/nova3_linterna.dat}).
 * Sirve para dos cosas: saber que una luz es nuestra antes de quitarla, y poder quitar las que quedaron puestas si el
 * servidor se cerró de golpe.
 */
public class LucesGuardadas extends SavedData {

    private static final String ARCHIVO = "nova3_linterna";

    private final Map<ResourceKey<Level>, Set<BlockPos>> luces = new HashMap<>();

    public static LucesGuardadas de(MinecraftServer servidor) {
        return servidor.overworld().getDataStorage().computeIfAbsent(LucesGuardadas::cargar, LucesGuardadas::new, ARCHIVO);
    }

    public void apuntar(ResourceKey<Level> dimension, BlockPos pos) {
        if (luces.computeIfAbsent(dimension, d -> new HashSet<>()).add(pos.immutable())) setDirty();
    }

    public void quitar(ResourceKey<Level> dimension, BlockPos pos) {
        Set<BlockPos> suyas = luces.get(dimension);
        if (suyas != null && suyas.remove(pos)) setDirty();
    }

    public boolean contiene(ResourceKey<Level> dimension, BlockPos pos) {
        return luces.getOrDefault(dimension, Collections.emptySet()).contains(pos);
    }

    /** Las luces apuntadas en esa dimensión (no se puede cambiar desde fuera). */
    public Set<BlockPos> de(ResourceKey<Level> dimension) {
        return Collections.unmodifiableSet(luces.getOrDefault(dimension, Collections.emptySet()));
    }

    public static LucesGuardadas cargar(CompoundTag tag) {
        LucesGuardadas l = new LucesGuardadas();
        for (String clave : tag.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(clave);
            if (id == null) continue;
            Set<BlockPos> suyas = new HashSet<>();
            for (long p : tag.getLongArray(clave)) suyas.add(BlockPos.of(p));
            if (!suyas.isEmpty()) l.luces.put(ResourceKey.create(Registries.DIMENSION, id), suyas);
        }
        return l;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        luces.forEach((dimension, suyas) -> {
            if (!suyas.isEmpty()) tag.putLongArray(dimension.location().toString(), suyas.stream().mapToLong(BlockPos::asLong).toArray());
        });
        return tag;
    }
}
