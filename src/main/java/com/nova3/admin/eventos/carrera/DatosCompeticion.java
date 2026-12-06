package com.nova3.admin.eventos.carrera;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Lo que los admins han preparado para la búsqueda y la carrera, y que tiene que sobrevivir a un reinicio: dónde están
 * los cofres del tesoro (y quién puso cada uno: ese no participa) y el recorrido de la carrera (salida, puntos de
 * control en orden y meta). Lo que pasa mientras dura un evento no se guarda: si el servidor se apaga, se acaba.
 */
public class DatosCompeticion extends SavedData {

    private static final String ARCHIVO = "nova3_competicion";

    /** Un bloque de un mundo. */
    public record Sitio(ResourceKey<Level> dimension, BlockPos pos) {

        CompoundTag guardar() {
            CompoundTag t = new CompoundTag();
            t.putString("dim", dimension.location().toString());
            t.putLong("pos", pos.asLong());
            return t;
        }

        static Sitio cargar(CompoundTag t) {
            ResourceLocation id = ResourceLocation.tryParse(t.getString("dim"));
            return id == null ? null : new Sitio(ResourceKey.create(Registries.DIMENSION, id), BlockPos.of(t.getLong("pos")));
        }
    }

    /** Un cofre del tesoro colocado desde el panel. */
    public record Cofre(Sitio sitio, UUID puesto) {}

    final List<Cofre> cofres = new ArrayList<>();
    Sitio salida, meta;
    final List<Sitio> puntos = new ArrayList<>();

    public static DatosCompeticion de(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(DatosCompeticion::cargar, DatosCompeticion::new, ARCHIVO);
    }

    public List<Cofre> cofres() {
        return List.copyOf(cofres);
    }

    public Sitio salida() {
        return salida;
    }

    public Sitio meta() {
        return meta;
    }

    public List<Sitio> puntos() {
        return List.copyOf(puntos);
    }

    /** El cofre que hay en ese sitio, o null. */
    public Cofre cofre(Sitio s) {
        for (Cofre c : cofres)
            if (c.sitio().equals(s)) return c;
        return null;
    }

    boolean quitarCofre(Sitio s) {
        boolean quitado = cofres.removeIf(c -> c.sitio().equals(s));
        if (quitado) setDirty();
        return quitado;
    }

    /** El recorrido entero, en orden: salida, puntos y meta (lo que falte no sale). */
    public List<Sitio> ruta() {
        List<Sitio> l = new ArrayList<>();
        if (salida != null) l.add(salida);
        l.addAll(puntos);
        if (meta != null) l.add(meta);
        return l;
    }

    /** Lo deja todo vacío (las pruebas). Los bloques del mundo no se tocan. */
    public void vaciar() {
        cofres.clear();
        puntos.clear();
        salida = meta = null;
        setDirty();
    }

    private static DatosCompeticion cargar(CompoundTag tag) {
        DatosCompeticion d = new DatosCompeticion();
        for (Tag t : tag.getList("cofres", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Sitio s = Sitio.cargar(c);
            if (s != null && c.hasUUID("puesto")) d.cofres.add(new Cofre(s, c.getUUID("puesto")));
        }
        if (tag.contains("salida", Tag.TAG_COMPOUND)) d.salida = Sitio.cargar(tag.getCompound("salida"));
        if (tag.contains("meta", Tag.TAG_COMPOUND)) d.meta = Sitio.cargar(tag.getCompound("meta"));
        for (Tag t : tag.getList("puntos", Tag.TAG_COMPOUND)) {
            Sitio s = Sitio.cargar((CompoundTag) t);
            if (s != null) d.puntos.add(s);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag cs = new ListTag();
        for (Cofre c : cofres) {
            CompoundTag t = c.sitio().guardar();
            t.putUUID("puesto", c.puesto());
            cs.add(t);
        }
        tag.put("cofres", cs);
        if (salida != null) tag.put("salida", salida.guardar());
        if (meta != null) tag.put("meta", meta.guardar());
        ListTag ps = new ListTag();
        for (Sitio s : puntos) ps.add(s.guardar());
        tag.put("puntos", ps);
        return tag;
    }
}
