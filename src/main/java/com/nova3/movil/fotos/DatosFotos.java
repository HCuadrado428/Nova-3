package com.nova3.movil.fotos;

import com.nova3.Nova3;
import com.nova3.movil.datos.ArchivoSeguro;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * El índice de las fotos: de quién es cada una, cuándo se hizo, cuánto ocupa, qué mide y a qué chats se ha mandado.
 * Las fotos en sí NO van aquí: cada una es un archivo aparte ({@code nova3/fotos/<id>.jpg} y su miniatura
 * {@code <id>.min.jpg}, dentro del mundo). Este índice va en {@code data/nova3_fotos.dat}.
 *
 * <p>Lleva número de versión. Lo que venga de una versión más nueva, o que esta no entienda, se conserva tal cual al
 * volver a guardar (en el archivo y en cada foto). Se comprueba al abrirlo ({@link ArchivoSeguro}) y se escribe al
 * disco al acabar el tic en que cambia ({@link #volcar}), justo después de escribir o borrar el archivo de la foto: un
 * cierre brusco no deja una foto guardada sin apuntar durante minutos.
 *
 * <p>Esta clase solo guarda: las reglas (quién puede ver o borrar qué) están en {@link Fotos}.
 */
public class DatosFotos extends SavedData {

    public static final int VERSION = 1;
    private static final String ARCHIVO = "nova3_fotos";
    private static final String[] CONOCIDAS = {"id", "dueno", "n", "cuando", "bytes", "ancho", "alto", "chats"};
    private static MinecraftServer revisado;
    private static DatosFotos abiertos;
    private static long ultimoFallo;

    /** Una foto guardada. */
    public static final class Foto {
        public final String id;
        public final UUID dueno;
        public final long n, cuando;
        public final int bytes, ancho, alto;
        /** Los chats a los que se ha mandado: su gente también puede verla. */
        public final Set<Integer> chats = new LinkedHashSet<>();
        private CompoundTag otros;

        public Foto(String id, UUID dueno, long n, long cuando, int bytes, int ancho, int alto) {
            this.id = id;
            this.dueno = dueno;
            this.n = n;
            this.cuando = cuando;
            this.bytes = bytes;
            this.ancho = ancho;
            this.alto = alto;
        }

        public FotoInfo info() {
            return new FotoInfo(id, n, cuando, ancho, alto);
        }
    }

    private CompoundTag original = new CompoundTag();
    private final Map<String, Foto> fotos = new LinkedHashMap<>();
    private final List<Tag> ilegibles = new ArrayList<>();
    private long siguiente = 1;
    /** Las de cada uno, por número (no se guarda: sale de las fotos). */
    private final Map<UUID, TreeMap<Long, Foto>> deCadaUno = new HashMap<>();

    public static Path archivo(MinecraftServer servidor) {
        return servidor.getWorldPath(LevelResource.ROOT).resolve("data").resolve(ARCHIVO + ".dat");
    }

    /** La carpeta de las fotos de ese mundo. */
    public static Path carpeta(MinecraftServer servidor) {
        return servidor.getWorldPath(LevelResource.ROOT).resolve("nova3").resolve("fotos");
    }

    public static DatosFotos de(MinecraftServer servidor) {
        if (revisado != servidor) {
            revisado = servidor;
            abiertos = null;
            ArchivoSeguro.respaldarSiEstaRoto(archivo(servidor));
        }
        DatosFotos d = servidor.overworld().getDataStorage().computeIfAbsent(DatosFotos::cargar, DatosFotos::new, ARCHIVO);
        abiertos = d;
        return d;
    }

    static void cerrar() {
        revisado = null;
        abiertos = null;
    }

    public void cambiado() {
        setDirty();
    }

    /** Escribe el índice en el disco ahora mismo, si ha cambiado. @return si se ha escrito */
    public static boolean volcar(MinecraftServer servidor) {
        DatosFotos d = revisado == servidor ? abiertos : null;
        if (d == null || !d.isDirty()) return false;
        Path destino = archivo(servidor), temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
        try {
            CompoundTag raiz = new CompoundTag();
            raiz.put("data", d.save(new CompoundTag()));
            NbtUtils.addCurrentDataVersion(raiz);
            Files.createDirectories(destino.getParent());
            NbtIo.writeCompressed(raiz, temporal.toFile());
            ArchivoSeguro.mover(temporal, destino);
            d.setDirty(false);
            return true;
        } catch (IOException | RuntimeException e) {
            long ahora = System.currentTimeMillis();
            if (ahora - ultimoFallo > 60_000L) {
                ultimoFallo = ahora;
                Nova3.LOG.error("[Fotos] No se ha podido escribir el índice de las fotos {} (se sigue intentando)", destino, e);
            }
            return false;
        }
    }

    // ------------------------------------------------------------------ fotos

    public Foto foto(String id) {
        return id == null ? null : fotos.get(id);
    }

    public Collection<Foto> todas() {
        return fotos.values();
    }

    /** Cuántas fotos tiene esa persona. */
    public int cuantas(UUID quien) {
        TreeMap<Long, Foto> suyas = deCadaUno.get(quien);
        return suyas == null ? 0 : suyas.size();
    }

    /** Hasta {@code cuantas} fotos de esa persona con número menor que {@code antesDe}, de la más nueva a la más vieja. */
    public List<Foto> pagina(UUID quien, long antesDe, int cuantas) {
        List<Foto> l = new ArrayList<>();
        TreeMap<Long, Foto> suyas = deCadaUno.get(quien);
        if (suyas == null) return l;
        for (Foto f : suyas.headMap(antesDe, false).descendingMap().values()) {
            if (l.size() >= cuantas) break;
            l.add(f);
        }
        return l;
    }

    /** Si esa persona tiene alguna foto con número menor que ese. */
    public boolean hayAntes(UUID quien, long n) {
        TreeMap<Long, Foto> suyas = deCadaUno.get(quien);
        return suyas != null && !suyas.headMap(n, false).isEmpty();
    }

    /** Apunta una foto nueva (su archivo ya tiene que estar escrito). No comprueba límites: eso es cosa de {@link Fotos}. */
    public Foto nueva(String id, UUID dueno, long cuando, int bytes, int ancho, int alto) {
        Foto f = new Foto(id, dueno, siguiente++, cuando, bytes, ancho, alto);
        meter(f);
        setDirty();
        return f;
    }

    private void meter(Foto f) {
        fotos.put(f.id, f);
        deCadaUno.computeIfAbsent(f.dueno, u -> new TreeMap<>()).put(f.n, f);
    }

    /** Quita una foto del índice (su archivo lo borra {@link Fotos}). */
    public void quitar(Foto f) {
        fotos.remove(f.id);
        TreeMap<Long, Foto> suyas = deCadaUno.get(f.dueno);
        if (suyas != null) {
            suyas.remove(f.n);
            if (suyas.isEmpty()) deCadaUno.remove(f.dueno);
        }
        setDirty();
    }

    // ------------------------------------------------------------------ archivo

    public static DatosFotos cargar(CompoundTag tag) {
        DatosFotos d = new DatosFotos();
        d.original = tag.copy();
        d.original.remove("fotos");
        int version = tag.getInt("version");
        if (version > VERSION)
            Nova3.LOG.warn("Las fotos guardadas son de una versión más nueva ({}): se usa lo que se entiende y el resto se conserva", version);
        long mayor = 0;
        for (Tag t : tag.getList("fotos", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            String id = c.getString("id");
            if (!Fotos.idValido(id) || !c.hasUUID("dueno") || !c.contains("n", Tag.TAG_LONG) || d.fotos.containsKey(id)) {
                d.ilegibles.add(t.copy());
                continue;
            }
            Foto f = new Foto(id, c.getUUID("dueno"), c.getLong("n"), c.getLong("cuando"), c.getInt("bytes"), c.getInt("ancho"), c.getInt("alto"));
            for (int chat : c.getIntArray("chats")) f.chats.add(chat);
            CompoundTag resto = c.copy();
            for (String clave : CONOCIDAS) resto.remove(clave);
            f.otros = resto.isEmpty() ? null : resto;
            d.meter(f);
            mayor = Math.max(mayor, f.n);
        }
        d.siguiente = Math.max(Math.max(1, tag.getLong("siguiente")), mayor + 1);
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        for (String clave : original.getAllKeys()) tag.put(clave, original.get(clave).copy());
        tag.putInt("version", Math.max(VERSION, original.getInt("version")));
        tag.putLong("siguiente", siguiente);
        ListTag l = new ListTag();
        for (Foto f : fotos.values()) {
            CompoundTag c = f.otros == null ? new CompoundTag() : f.otros.copy();
            c.putString("id", f.id);
            c.putUUID("dueno", f.dueno);
            c.putLong("n", f.n);
            c.putLong("cuando", f.cuando);
            c.putInt("bytes", f.bytes);
            c.putInt("ancho", f.ancho);
            c.putInt("alto", f.alto);
            c.put("chats", new IntArrayTag(f.chats.stream().mapToInt(Integer::intValue).toArray()));
            l.add(c);
        }
        for (Tag raro : ilegibles) l.add(raro.copy());
        tag.put("fotos", l);
        return tag;
    }
}
