package com.nova3.admin.eventos.carrera;

import com.nova3.Nova3;
import com.nova3.movil.datos.ArchivoSeguro;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Lo que los admins han preparado para la búsqueda y la carrera, y que tiene que sobrevivir a un reinicio: dónde van
 * los cofres del tesoro (y quién puso cada uno: ese no participa), el recorrido de la carrera (salida, puntos de control
 * en orden y meta) y cuánto dinero de premio ha dado hoy cada uno (para el tope diario). Lo que pasa mientras dura un
 * evento no se guarda: si el servidor se apaga, se acaba.
 *
 * <p>Los cofres son solo sitios: el bloque se pone al empezar la búsqueda y se quita al acabar.
 *
 * <p>Como los demás datos del mod: lleva versión, lo que no entiende (de una versión más nueva) se conserva tal cual al
 * volver a guardar, y si el archivo está roto se guarda una copia antes de que el juego lo pise.
 */
public class DatosCompeticion extends SavedData {

    public static final int VERSION = 1;
    private static final String ARCHIVO = "nova3_competicion";
    private static final String[] CONOCIDAS = {"version", "cofres", "salida", "meta", "puntos", "dinero"};

    private static MinecraftServer revisado;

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
            return id == null || !t.contains("pos", Tag.TAG_LONG) ? null
                    : new Sitio(ResourceKey.create(Registries.DIMENSION, id), BlockPos.of(t.getLong("pos")));
        }
    }

    /** Un cofre del tesoro preparado desde el panel: dónde, quién lo puso y hacia dónde mira. */
    public record Cofre(Sitio sitio, UUID puesto, Direction hacia) {}

    final List<Cofre> cofres = new ArrayList<>();
    Sitio salida, meta;
    final List<Sitio> puntos = new ArrayList<>();
    /** Por quién lanzó: {día, dinero de premio pagado ese día}. */
    private final Map<UUID, long[]> dinero = new LinkedHashMap<>();
    /** Lo que había en el archivo, para conservar lo que no se entiende. */
    private CompoundTag original = new CompoundTag();

    public static Path archivo(MinecraftServer s) {
        return s.getWorldPath(LevelResource.ROOT).resolve("data").resolve(ARCHIVO + ".dat");
    }

    public static DatosCompeticion de(MinecraftServer s) {
        if (revisado != s) {
            revisado = s;
            ArchivoSeguro.respaldarSiEstaRoto(archivo(s));
        }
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

    /** El dinero de premio que ha dado hoy quien lanzó eventos con ese id. */
    public long dineroHoy(UUID quien) {
        long[] v = dinero.get(quien);
        return v == null || v[0] != Premio.hoy.getAsLong() ? 0 : v[1];
    }

    void sumarDinero(UUID quien, long cuanto) {
        if (quien == null || cuanto <= 0) return;
        long hoy = Premio.hoy.getAsLong();
        long[] v = dinero.get(quien);
        if (v == null || v[0] != hoy) v = new long[]{hoy, 0};
        v[1] += cuanto;
        dinero.put(quien, v);
        setDirty();
    }

    /** Lo deja todo vacío (las pruebas). Los bloques del mundo no se tocan. */
    public void vaciar() {
        cofres.clear();
        puntos.clear();
        salida = meta = null;
        dinero.clear();
        setDirty();
    }

    public static DatosCompeticion cargar(CompoundTag tag) {
        DatosCompeticion d = new DatosCompeticion();
        d.original = tag.copy();
        for (String clave : CONOCIDAS) d.original.remove(clave);
        int version = tag.getInt("version");
        if (version > VERSION)
            Nova3.LOG.warn("Los datos de la búsqueda y la carrera son de una versión más nueva ({}): se usa lo que se entiende y el resto se conserva", version);
        d.original.putInt("version", Math.max(VERSION, version));
        for (Tag t : tag.getList("cofres", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Sitio s = Sitio.cargar(c);
            Direction hacia = Direction.from2DDataValue(c.getInt("hacia"));
            if (s != null && c.hasUUID("puesto") && d.cofre(s) == null) d.cofres.add(new Cofre(s, c.getUUID("puesto"), hacia));
        }
        if (tag.contains("salida", Tag.TAG_COMPOUND)) d.salida = Sitio.cargar(tag.getCompound("salida"));
        if (tag.contains("meta", Tag.TAG_COMPOUND)) d.meta = Sitio.cargar(tag.getCompound("meta"));
        for (Tag t : tag.getList("puntos", Tag.TAG_COMPOUND)) {
            Sitio s = Sitio.cargar((CompoundTag) t);
            if (s != null && d.puntos.size() < Carrera.MAX_PUNTOS) d.puntos.add(s);
        }
        for (Tag t : tag.getList("dinero", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (c.hasUUID("id")) d.dinero.put(c.getUUID("id"), new long[]{c.getLong("dia"), Math.max(0, c.getLong("total"))});
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        for (String clave : original.getAllKeys()) tag.put(clave, original.get(clave).copy());
        tag.putInt("version", Math.max(VERSION, original.getInt("version")));
        ListTag cs = new ListTag();
        for (Cofre c : cofres) {
            CompoundTag t = c.sitio().guardar();
            t.putUUID("puesto", c.puesto());
            t.putInt("hacia", c.hacia().get2DDataValue());
            cs.add(t);
        }
        tag.put("cofres", cs);
        if (salida != null) tag.put("salida", salida.guardar());
        if (meta != null) tag.put("meta", meta.guardar());
        ListTag ps = new ListTag();
        for (Sitio s : puntos) ps.add(s.guardar());
        tag.put("puntos", ps);
        // solo lo de hoy: lo de otros días ya no cuenta para nada
        long hoy = Premio.hoy.getAsLong();
        ListTag ds = new ListTag();
        dinero.forEach((id, v) -> {
            if (v[0] != hoy) return;
            CompoundTag t = new CompoundTag();
            t.putUUID("id", id);
            t.putLong("dia", v[0]);
            t.putLong("total", v[1]);
            ds.add(t);
        });
        tag.put("dinero", ds);
        return tag;
    }
}
