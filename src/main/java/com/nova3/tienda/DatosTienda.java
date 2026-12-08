package com.nova3.tienda;

import com.nova3.Nova3;
import com.nova3.movil.datos.ArchivoSeguro;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Predicate;

/**
 * Lo que guarda la tienda, en {@code data/nova3_tienda.dat} dentro del mundo: los productos, la comisión y lo recaudado,
 * el historial de ventas (con tope), lo que cada jugador tiene en «Pendientes» y cuánto ha comprado hoy de cada cosa.
 *
 * <p>Como los demás archivos del mod: lleva número de versión, lo que no entiende (en el archivo, en un producto o en
 * una venta, y los productos o pendientes cuyo objeto ya no existe) se conserva tal cual, se comprueba al abrirlo
 * ({@link ArchivoSeguro}) y va al disco por tandas fuera del hilo del servidor ({@link #volcarSiToca}). <b>Pero lo que
 * mueve dinero u objetos va al disco en el momento</b> ({@link #volcarYa}): tras una compra o al recoger pendientes,
 * igual que el cajero, para que un cuelgue no deje a nadie con el objeto y el dinero.
 *
 * <p>Si el archivo no se puede leer al arrancar, la tienda queda {@link #roto cerrada} hasta que se reinicie, y no se
 * escribe encima: así no se pierden los pendientes de nadie.
 */
public class DatosTienda extends SavedData {

    public static final int VERSION = 1;
    private static final String ARCHIVO = "nova3_tienda";
    /** Cada cuánto se escribe, como mucho, el archivo mientras cambian cosas que no mueven dinero (lo de los admins). */
    public static final long CADA_MS = 5_000L;

    private static MinecraftServer revisado;
    private static DatosTienda abiertos;
    private static boolean roto;
    private static long ultimoFallo, ultimoVolcado;
    private static final Object CERROJO = new Object();
    private static long versionEscrita, versionHecha;

    /** Cuánto ha comprado un jugador de cada producto en un día. */
    static final class Hoy {
        long dia;
        final Map<Long, Integer> comprado = new HashMap<>();
    }

    private CompoundTag original = new CompoundTag();
    private final TreeMap<Long, Producto> productos = new TreeMap<>();
    private final List<Tag> productosRaros = new ArrayList<>();
    /** De la más vieja a la más nueva. */
    private final Deque<Venta> ventas = new ArrayDeque<>();
    private final List<Tag> ventasRaras = new ArrayList<>();
    private final Map<UUID, List<ItemStack>> pendientes = new HashMap<>();
    /** Los pendientes cuyo objeto ya no existe en el juego: se guardan tal cual, por si vuelve el mod que lo tenía. */
    private final Map<UUID, List<Tag>> pendientesRaros = new HashMap<>();
    private final Map<UUID, Hoy> hoy = new HashMap<>();
    private long siguienteProducto = 1, siguienteVenta = 1, recaudado;
    private int comision;

    public static Path archivo(MinecraftServer servidor) {
        return servidor.getWorldPath(LevelResource.ROOT).resolve("data").resolve(ARCHIVO + ".dat");
    }

    public static DatosTienda de(MinecraftServer servidor) {
        if (revisado != servidor) {
            revisado = servidor;
            abiertos = null;
            roto = ArchivoSeguro.comprobar(archivo(servidor)) == ArchivoSeguro.Estado.ROTO;
            if (roto)
                Nova3.LOG.error("[Tienda] El archivo de la tienda ({}) no se puede leer. LA TIENDA QUEDA CERRADA hasta que se reinicie el servidor,"
                        + " y no se escribe encima. Para recuperarlo, para el servidor, copia nova3_tienda.dat.bien (la copia del último arranque"
                        + " bueno) encima de nova3_tienda.dat y arranca.", archivo(servidor));
        }
        if (abiertos != null) return abiertos;
        abiertos = servidor.overworld().getDataStorage().computeIfAbsent(DatosTienda::cargar, DatosTienda::new, ARCHIVO);
        return abiertos;
    }

    /** Si el archivo de la tienda de ese servidor no se pudo leer al arrancar. */
    public static boolean roto(MinecraftServer servidor) {
        if (revisado != servidor) de(servidor);
        return roto;
    }

    /** Da el archivo por roto (o por bueno). Solo para las pruebas. */
    public static void marcarRoto(MinecraftServer servidor, boolean siRoto) {
        if (revisado != servidor) de(servidor);
        roto = siRoto;
    }

    static void cerrar() {
        revisado = null;
        abiertos = null;
        roto = false;
    }

    public void cambiado() {
        setDirty();
    }

    // ------------------------------------------------------------------ productos

    public Collection<Producto> productos() {
        return productos.values();
    }

    public Producto producto(long id) {
        return productos.get(id);
    }

    public int cuantosProductos() {
        return productos.size();
    }

    Producto nuevo(ItemStack objeto, long precio, int lote, int stock, int tope, String categoria, boolean visible, long cuando, String autor) {
        Producto p = new Producto(siguienteProducto++, objeto, precio, lote, stock, tope, categoria, visible, cuando, autor);
        productos.put(p.id, p);
        setDirty();
        return p;
    }

    boolean quitar(long id) {
        boolean habia = productos.remove(id) != null;
        if (habia) setDirty();
        return habia;
    }

    /** Hasta {@code cuantos} productos con número mayor que {@code desde} que cumplan eso, de menor a mayor. */
    public List<Producto> pagina(Predicate<Producto> cuales, long desde, int cuantos) {
        List<Producto> l = new ArrayList<>();
        for (Producto p : productos.tailMap(desde, false).values()) {
            if (l.size() >= cuantos) break;
            if (cuales.test(p)) l.add(p);
        }
        return l;
    }

    /** Si hay alguno que cumpla eso con número mayor que {@code desde}. */
    public boolean hayDespues(Predicate<Producto> cuales, long desde) {
        for (Producto p : productos.tailMap(desde, false).values())
            if (cuales.test(p)) return true;
        return false;
    }

    // ------------------------------------------------------------------ dinero

    public int comision() {
        return comision;
    }

    void comision(int pct) {
        comision = pct;
        setDirty();
    }

    /** Lo recaudado en comisiones desde siempre (no va a ninguna cuenta: sale de la economía). */
    public long recaudado() {
        return recaudado;
    }

    void recaudar(long n) {
        recaudado = Math.max(0, Math.min(Long.MAX_VALUE / 2, recaudado + n));
        setDirty();
    }

    // ------------------------------------------------------------------ topes de cada día

    /** Cuántas unidades de ese producto ha comprado ese jugador el día {@code dia}. */
    public int compradoHoy(UUID quien, long producto, long dia) {
        Hoy h = hoy.get(quien);
        return h == null || h.dia != dia ? 0 : h.comprado.getOrDefault(producto, 0);
    }

    void sumarHoy(UUID quien, long producto, long dia, int unidades) {
        Hoy h = hoy.computeIfAbsent(quien, u -> new Hoy());
        if (h.dia != dia) {
            h.dia = dia;
            h.comprado.clear();
        }
        h.comprado.merge(producto, unidades, Integer::sum);
        setDirty();
    }

    // ------------------------------------------------------------------ ventas

    Venta anotar(long cuando, UUID comprador, String nombreComprador, Producto p, int unidades, long total, long comision, long pedido, int tope) {
        Venta v = new Venta(siguienteVenta++, cuando, comprador, nombreComprador, p.id, p.idObjeto(),
                p.objeto.hasCustomHoverName() ? p.objeto.getHoverName().getString() : "", unidades, total, comision, pedido, null);
        ventas.addLast(v);
        while (ventas.size() > Math.max(1, tope)) ventas.removeFirst();
        setDirty();
        return v;
    }

    public Collection<Venta> ventas() {
        return ventas;
    }

    /** Hasta {@code cuantas} ventas anteriores al número {@code antesDe} que cumplan eso, de la más nueva a la más vieja. */
    public List<Venta> ventas(Predicate<Venta> cuales, long antesDe, int cuantas) {
        List<Venta> l = new ArrayList<>();
        Iterator<Venta> it = ventas.descendingIterator();
        while (it.hasNext() && l.size() < cuantas) {
            Venta v = it.next();
            if (v.n() < antesDe && cuales.test(v)) l.add(v);
        }
        return l;
    }

    /** Si hay alguna que cumpla eso anterior al número {@code n}. */
    public boolean hayAntes(Predicate<Venta> cuales, long n) {
        for (Venta v : ventas)
            if (v.n() < n && cuales.test(v)) return true;
        return false;
    }

    // ------------------------------------------------------------------ pendientes

    /** Lo que tiene pendiente de recoger ese jugador (se puede cambiar: luego, {@link #cambiado}). */
    public List<ItemStack> pendientes(UUID quien) {
        return pendientes.computeIfAbsent(quien, u -> new ArrayList<>());
    }

    /** Cuántas pilas tiene pendientes ese jugador (sin crear nada). */
    public int cuantosPendientes(UUID quien) {
        List<ItemStack> l = pendientes.get(quien);
        return l == null ? 0 : l.size();
    }

    // ------------------------------------------------------------------ al disco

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
                    Nova3.LOG.error("[Tienda] No se ha podido escribir {} (se sigue intentando)", destino, e);
                }
                return false;
            }
        }
    }

    /** Si ha cambiado y hace al menos {@link #CADA_MS} del último volcado, lo copia aquí y lo escribe en {@code disco}. */
    public static void volcarSiToca(MinecraftServer servidor, Executor disco) {
        DatosTienda d = revisado == servidor ? abiertos : null;
        long ahora = net.minecraft.Util.getMillis();
        if (d == null || roto || !d.isDirty() || ahora - ultimoVolcado < CADA_MS) return;
        ultimoVolcado = ahora;
        CompoundTag raiz = d.copia();
        long version = ++versionHecha;
        Path destino = archivo(servidor);
        d.setDirty(false);
        disco.execute(() -> {
            if (!escribir(raiz, version, destino)) servidor.execute(() -> d.setDirty(true));
        });
    }

    /**
     * Lo escribe ahora mismo y en este hilo, si ha cambiado (tras una compra, al recoger pendientes, al parar). Pasa
     * delante de cualquier volcado por tandas que vaya de camino: ese ya no se escribe encima. @return si queda escrito
     */
    public static boolean volcarYa(MinecraftServer servidor) {
        DatosTienda d = revisado == servidor ? abiertos : null;
        if (d == null || roto || !d.isDirty()) return true;
        CompoundTag raiz = d.copia();
        long version = ++versionHecha;
        d.setDirty(false);
        boolean bien = escribir(raiz, version, archivo(servidor));
        if (!bien) d.setDirty(true);
        return bien;
    }

    @Override
    public void save(java.io.File archivo) {
        if (roto || !isDirty()) return;
        CompoundTag raiz = copia();
        long version = ++versionHecha;
        setDirty(false);
        if (!escribir(raiz, version, archivo.toPath())) setDirty(true);
    }

    // ------------------------------------------------------------------ archivo

    public static DatosTienda cargar(CompoundTag tag) {
        DatosTienda d = new DatosTienda();
        d.original = tag.copy();
        for (String clave : new String[]{"productos", "ventas", "pendientes", "hoy"}) d.original.remove(clave);
        int version = tag.getInt("version");
        if (version > VERSION)
            Nova3.LOG.warn("La tienda es de una versión más nueva ({}): se usa lo que se entiende y el resto se conserva", version);
        long mayor = 0;
        for (Tag t : tag.getList("productos", Tag.TAG_COMPOUND)) {
            Producto p = Producto.cargar((CompoundTag) t);
            if (p == null || d.productos.containsKey(p.id)) {
                d.productosRaros.add(t.copy());
                // aunque no se entienda, su número no se vuelve a dar
                mayor = Math.max(mayor, ((CompoundTag) t).getLong("id"));
                continue;
            }
            d.productos.put(p.id, p);
            mayor = Math.max(mayor, p.id);
        }
        d.siguienteProducto = Math.max(Math.max(1, tag.getLong("siguiente_producto")), mayor + 1);
        mayor = 0;
        for (Tag t : tag.getList("ventas", Tag.TAG_COMPOUND)) {
            Venta v = Venta.cargar((CompoundTag) t);
            if (v == null) {
                d.ventasRaras.add(t.copy());
                continue;
            }
            d.ventas.addLast(v);
            mayor = Math.max(mayor, v.n());
        }
        d.siguienteVenta = Math.max(Math.max(1, tag.getLong("siguiente_venta")), mayor + 1);
        d.comision = Math.max(0, Math.min(Tienda.COMISION_MAX, tag.getInt("comision")));
        d.recaudado = Math.max(0, tag.getLong("recaudado"));
        CompoundTag ps = tag.getCompound("pendientes");
        for (String clave : ps.getAllKeys()) {
            UUID id;
            try {
                id = UUID.fromString(clave);
            } catch (IllegalArgumentException e) {
                d.original.put("pendientes_raros_" + clave, ps.get(clave).copy());
                continue;
            }
            for (Tag t : ps.getList(clave, Tag.TAG_COMPOUND)) {
                ItemStack s = ItemStack.of((CompoundTag) t);
                if (s.isEmpty()) d.pendientesRaros.computeIfAbsent(id, u -> new ArrayList<>()).add(t.copy());
                else d.pendientes(id).add(s);
            }
        }
        CompoundTag hs = tag.getCompound("hoy");
        for (String clave : hs.getAllKeys()) {
            UUID id;
            try {
                id = UUID.fromString(clave);
            } catch (IllegalArgumentException e) {
                continue;
            }
            CompoundTag t = hs.getCompound(clave);
            Hoy h = new Hoy();
            h.dia = t.getLong("dia");
            CompoundTag c = t.getCompound("comprado");
            for (String p : c.getAllKeys()) {
                try {
                    h.comprado.put(Long.parseLong(p), Math.max(0, c.getInt(p)));
                } catch (NumberFormatException ignorado) {
                    // un producto con un número que no se entiende: no cuenta
                }
            }
            d.hoy.put(id, h);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        for (String clave : original.getAllKeys()) tag.put(clave, original.get(clave).copy());
        tag.putInt("version", Math.max(VERSION, original.getInt("version")));
        tag.putLong("siguiente_producto", siguienteProducto);
        tag.putLong("siguiente_venta", siguienteVenta);
        tag.putInt("comision", comision);
        tag.putLong("recaudado", recaudado);
        ListTag lp = new ListTag();
        for (Tag raro : productosRaros) lp.add(raro.copy());
        for (Producto p : productos.values()) lp.add(p.guardar());
        tag.put("productos", lp);
        ListTag lv = new ListTag();
        for (Tag raro : ventasRaras) lv.add(raro.copy());
        for (Venta v : ventas) lv.add(v.guardar());
        tag.put("ventas", lv);
        CompoundTag ps = new CompoundTag();
        java.util.Set<UUID> quienes = new java.util.HashSet<>(pendientes.keySet());
        quienes.addAll(pendientesRaros.keySet());
        for (UUID id : quienes) {
            ListTag l = new ListTag();
            for (ItemStack s : pendientes.getOrDefault(id, List.of()))
                if (!s.isEmpty()) l.add(s.save(new CompoundTag()));
            for (Tag raro : pendientesRaros.getOrDefault(id, List.of())) l.add(raro.copy());
            if (!l.isEmpty()) ps.put(id.toString(), l);
        }
        tag.put("pendientes", ps);
        CompoundTag hs = new CompoundTag();
        hoy.forEach((id, h) -> {
            CompoundTag t = new CompoundTag();
            t.putLong("dia", h.dia);
            CompoundTag c = new CompoundTag();
            h.comprado.forEach((p, n) -> c.putInt(Long.toString(p), n));
            t.put("comprado", c);
            hs.put(id.toString(), t);
        });
        tag.put("hoy", hs);
        return tag;
    }
}
