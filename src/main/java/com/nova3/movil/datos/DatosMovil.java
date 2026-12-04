package com.nova3.movil.datos;

import com.nova3.Nova3;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Lo que el móvil guarda en el servidor: por cada jugador, un trozo por app. Va en {@code data/nova3_movil.dat},
 * dentro del mundo.
 *
 * <p>Cada app es dueña de su trozo ({@link #app}) y decide qué mete; después de cambiarlo llama a {@link #cambiado()}.
 * El archivo lleva número de versión. Si viene de una versión más nueva del mod, o trae cosas que esta no entiende,
 * lo desconocido se conserva tal cual al volver a guardar: nunca se tiran datos por no entenderlos.
 */
public class DatosMovil extends SavedData {

    public static final int VERSION = 1;
    private static final String ARCHIVO = "nova3_movil";
    /** El servidor cuyo archivo ya se ha comprobado (se mira una vez por arranque, antes de abrirlo). */
    private static MinecraftServer revisado;

    /** Lo que venía en el archivo, para devolver al guardar lo que no entendemos. */
    private CompoundTag original = new CompoundTag();
    private final Map<UUID, CompoundTag> jugadores = new HashMap<>();

    public static DatosMovil de(MinecraftServer servidor) {
        if (revisado != servidor) {
            revisado = servidor;
            ArchivoSeguro.respaldarSiEstaRoto(servidor.getWorldPath(LevelResource.ROOT).resolve("data").resolve(ARCHIVO + ".dat"));
        }
        return servidor.overworld().getDataStorage().computeIfAbsent(DatosMovil::cargar, DatosMovil::new, ARCHIVO);
    }

    /** El trozo de esa app para ese jugador. Si no había, se crea vacío. */
    public CompoundTag app(UUID jugador, String app) {
        CompoundTag suyo = jugadores.computeIfAbsent(jugador, u -> new CompoundTag());
        if (!suyo.contains(app, CompoundTag.TAG_COMPOUND)) suyo.put(app, new CompoundTag());
        return suyo.getCompound(app);
    }

    /** Hay que llamarlo después de tocar cualquier trozo, para que se guarde con el mundo. */
    public void cambiado() {
        setDirty();
    }

    public static DatosMovil cargar(CompoundTag tag) {
        DatosMovil d = new DatosMovil();
        d.original = tag.copy();
        int version = tag.getInt("version");
        if (version > VERSION)
            Nova3.LOG.warn("Los datos del móvil son de una versión más nueva ({}): se usa lo que se entiende y el resto se conserva", version);
        CompoundTag js = tag.getCompound("jugadores");
        for (String clave : js.getAllKeys()) {
            try {
                d.jugadores.put(UUID.fromString(clave), js.getCompound(clave).copy());
            } catch (IllegalArgumentException e) {
                // no es un jugador: se queda en "original" y vuelve al archivo tal cual
            }
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        for (String clave : original.getAllKeys()) tag.put(clave, original.get(clave).copy());
        tag.putInt("version", Math.max(VERSION, original.getInt("version")));
        CompoundTag js = tag.getCompound("jugadores");
        jugadores.forEach((id, suyo) -> js.put(id.toString(), suyo.copy()));
        tag.put("jugadores", js);
        return tag;
    }
}
