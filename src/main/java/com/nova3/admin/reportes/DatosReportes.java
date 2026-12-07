package com.nova3.admin.reportes;

import com.nova3.Nova3;
import com.nova3.movil.datos.ArchivoSeguro;
import net.minecraft.nbt.CompoundTag;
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
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Los reportes guardados, en {@code data/nova3_reportes.dat} dentro del mundo. Los abiertos no se borran nunca; de los
 * cerrados se guardan como mucho los que diga la configuración (los más viejos se van).
 *
 * <p>Como los demás archivos del mod: lleva número de versión, lo que no entiende (en el archivo o en un reporte) se
 * conserva tal cual al volver a guardar, se comprueba al abrirlo ({@link ArchivoSeguro}) y va al disco por tandas,
 * fuera del hilo del servidor ({@link #volcarSiToca}), nunca una copia más vieja encima de una más nueva.
 *
 * <p>Esta clase solo guarda: quién puede ver o hacer qué está en {@link Reportes}.
 */
public class DatosReportes extends SavedData {

    public static final int VERSION = 1;
    private static final String ARCHIVO = "nova3_reportes";
    /** Cada cuánto se escribe, como mucho, el archivo al disco mientras cambia. */
    public static final long CADA_MS = 5_000L;

    private static MinecraftServer revisado;
    private static DatosReportes abiertos;
    private static long ultimoFallo, ultimoVolcado;
    private static final Object CERROJO = new Object();
    private static long versionEscrita, versionHecha;

    private CompoundTag original = new CompoundTag();
    /** Todos, por su número (de menor a mayor: del más viejo al más nuevo). */
    private final TreeMap<Long, Reporte> reportes = new TreeMap<>();
    private final List<Tag> ilegibles = new ArrayList<>();
    private long siguiente = 1;

    public static Path archivo(MinecraftServer servidor) {
        return servidor.getWorldPath(LevelResource.ROOT).resolve("data").resolve(ARCHIVO + ".dat");
    }

    public static DatosReportes de(MinecraftServer servidor) {
        if (revisado != servidor) {
            revisado = servidor;
            abiertos = null;
            ArchivoSeguro.respaldarSiEstaRoto(archivo(servidor));
        }
        if (abiertos != null) return abiertos;
        abiertos = servidor.overworld().getDataStorage().computeIfAbsent(DatosReportes::cargar, DatosReportes::new, ARCHIVO);
        return abiertos;
    }

    static void cerrar() {
        revisado = null;
        abiertos = null;
    }

    /** Hay que llamarlo después de cambiar cualquier cosa. */
    public void cambiado() {
        setDirty();
    }

    // ------------------------------------------------------------------ reportes

    /**
     * Apunta un reporte nuevo y, si con él hay más cerrados de la cuenta, se van los cerrados más viejos.
     *
     * @return el reporte, ya con su número
     */
    public Reporte nuevo(long cuando, UUID autor, String autorNombre, int tipo, UUID contra, String contraNombre, boolean contraAdmin,
                         String texto, String foto, String dimension, int x, int y, int z, int topeCerrados) {
        Reporte r = new Reporte(siguiente++, cuando, autor, autorNombre, tipo, contra, contraNombre, contraAdmin, texto, foto, dimension, x, y, z);
        reportes.put(r.n, r);
        recortar(topeCerrados);
        setDirty();
        return r;
    }

    /**
     * Quita los que se cerraron antes (por la hora de cierre, no por el número: uno viejo que se acaba de cerrar se
     * queda) hasta que no haya más de {@code tope} cerrados. Los abiertos no se tocan.
     *
     * @return cuántos se han ido
     */
    public int recortar(int tope) {
        List<Reporte> cerrados = new ArrayList<>();
        for (Reporte r : reportes.values())
            if (r.cerrado()) cerrados.add(r);
        int quitar = cerrados.size() - Math.max(0, tope);
        if (quitar <= 0) return 0;
        cerrados.sort(java.util.Comparator.comparingLong((Reporte r) -> r.cerrado).thenComparingLong(r -> r.n));
        for (int i = 0; i < quitar; i++) reportes.remove(cerrados.get(i).n);
        setDirty();
        return quitar;
    }

    /** El reporte con ese número, o null. */
    public Reporte reporte(long n) {
        return reportes.get(n);
    }

    public Collection<Reporte> todos() {
        return reportes.values();
    }

    /** Hasta {@code cuantos} reportes anteriores al número {@code antesDe} que cumplan eso, del más nuevo al más viejo. */
    public List<Reporte> pagina(Predicate<Reporte> cuales, long antesDe, int cuantos) {
        List<Reporte> l = new ArrayList<>();
        for (Reporte r : reportes.headMap(antesDe, false).descendingMap().values()) {
            if (l.size() >= cuantos) break;
            if (cuales.test(r)) l.add(r);
        }
        return l;
    }

    /** Si hay alguno que cumpla eso anterior al número {@code n}. */
    public boolean hayAntes(Predicate<Reporte> cuales, long n) {
        for (Reporte r : reportes.headMap(n, false).values())
            if (cuales.test(r)) return true;
        return false;
    }

    /** Cuántos cumplen eso. */
    public int cuantos(Predicate<Reporte> cuales) {
        int k = 0;
        for (Reporte r : reportes.values())
            if (cuales.test(r)) k++;
        return k;
    }

    /** Borra los reportes de ese autor (solo para las pruebas). @return cuántos */
    public int borrarDe(UUID autor) {
        int antes = reportes.size();
        reportes.values().removeIf(r -> r.autor.equals(autor));
        if (antes != reportes.size()) setDirty();
        return antes - reportes.size();
    }

    // ------------------------------------------------------------------ al disco, por tandas

    private CompoundTag copia() {
        CompoundTag raiz = new CompoundTag();
        raiz.put("data", save(new CompoundTag()));
        NbtUtils.addCurrentDataVersion(raiz);
        return raiz;
    }

    private static boolean escribir(CompoundTag raiz, long version, Path destino) {
        synchronized (CERROJO) {
            if (version <= versionEscrita) return true;
            Path temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
            try {
                Files.createDirectories(destino.getParent());
                NbtIo.writeCompressed(raiz, temporal.toFile());
                ArchivoSeguro.mover(temporal, destino);
                versionEscrita = version;
                return true;
            } catch (IOException | RuntimeException e) {
                long ahora = System.currentTimeMillis();
                if (ahora - ultimoFallo > 60_000L) {
                    ultimoFallo = ahora;
                    Nova3.LOG.error("[Reportes] No se ha podido escribir {} (se sigue intentando)", destino, e);
                }
                return false;
            }
        }
    }

    /** Si ha cambiado y hace al menos {@link #CADA_MS} del último volcado, lo copia aquí y lo escribe en {@code disco}. */
    public static void volcarSiToca(MinecraftServer servidor, java.util.concurrent.Executor disco) {
        DatosReportes d = revisado == servidor ? abiertos : null;
        long ahora = net.minecraft.Util.getMillis();
        if (d == null || !d.isDirty() || ahora - ultimoVolcado < CADA_MS) return;
        ultimoVolcado = ahora;
        CompoundTag raiz = d.copia();
        long version = ++versionHecha;
        Path destino = archivo(servidor);
        d.setDirty(false);
        disco.execute(() -> {
            if (!escribir(raiz, version, destino)) servidor.execute(() -> d.setDirty(true));
        });
    }

    /** Lo escribe ahora mismo y en este hilo, si ha cambiado (al parar; en las pruebas). @return si queda escrito */
    public static boolean volcarYa(MinecraftServer servidor) {
        DatosReportes d = revisado == servidor ? abiertos : null;
        if (d == null || !d.isDirty()) return true;
        CompoundTag raiz = d.copia();
        long version = ++versionHecha;
        d.setDirty(false);
        boolean bien = escribir(raiz, version, archivo(servidor));
        if (!bien) d.setDirty(true);
        return bien;
    }

    @Override
    public void save(java.io.File archivo) {
        if (!isDirty()) return;
        CompoundTag raiz = copia();
        long version = ++versionHecha;
        setDirty(false);
        if (!escribir(raiz, version, archivo.toPath())) setDirty(true);
    }

    // ------------------------------------------------------------------ archivo

    public static DatosReportes cargar(CompoundTag tag) {
        DatosReportes d = new DatosReportes();
        d.original = tag.copy();
        d.original.remove("reportes");
        int version = tag.getInt("version");
        if (version > VERSION)
            Nova3.LOG.warn("Los reportes son de una versión más nueva ({}): se usa lo que se entiende y el resto se conserva", version);
        long mayor = 0;
        for (Tag t : tag.getList("reportes", Tag.TAG_COMPOUND)) {
            Reporte r = Reporte.cargar((CompoundTag) t);
            if (r == null || d.reportes.containsKey(r.n)) {
                d.ilegibles.add(t.copy());
                continue;
            }
            d.reportes.put(r.n, r);
            mayor = Math.max(mayor, r.n);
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
        for (Tag raro : ilegibles) l.add(raro.copy());
        for (Reporte r : reportes.values()) l.add(r.guardar());
        tag.put("reportes", l);
        return tag;
    }
}
