package com.nova3.movil.mapa;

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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Lo que el mapa guarda en el servidor: los puntos de cada jugador, las ubicaciones que se están compartiendo y la
 * última posición que se pudo enseñar de cada uno que comparte. Va en {@code data/nova3_mapa.dat}, dentro del mundo.
 * Lo explorado NO va aquí: es de cada cliente y se guarda en su ordenador.
 *
 * <p>Lleva número de versión. Lo que venga de una versión más nueva, o que esta no entienda, se conserva tal cual al
 * volver a guardar (en el archivo, en cada punto y en cada ubicación compartida). Se comprueba al abrirlo
 * ({@link ArchivoSeguro}).
 *
 * <p><b>Por tandas.</b> Cuando cambia, como mucho cada {@link #CADA_MS} ms se copia en el hilo del servidor y se escribe
 * fuera de él ({@link #volcarSiToca}), a un temporal que luego ocupa su sitio de una vez; además se guarda con el mundo
 * y al parar. Cada copia lleva un número y nunca se escribe una más vieja encima de una más nueva.
 *
 * <p>Esta clase solo guarda: las reglas están en {@link Mapa} y {@link Ubicacion}.
 */
public class DatosMapa extends SavedData {

    public static final int VERSION = 1;
    private static final String ARCHIVO = "nova3_mapa";
    /** Cada cuánto se escribe, como mucho, el archivo mientras cambia. */
    public static final long CADA_MS = 5_000L;
    private static final String[] CONOCIDAS_PUNTO = {"n", "nombre", "color", "x", "y", "z", "dim"};
    private static final String[] CONOCIDAS_COMPARTIDA = {"de", "a", "hasta"};
    private static final String[] CONOCIDAS_POSICION = {"x", "y", "z", "dim", "cuando"};

    private static MinecraftServer revisado;
    private static DatosMapa abiertos;
    private static long ultimoFallo, ultimoVolcado;
    private static final Object CERROJO = new Object();
    private static long versionEscrita, versionHecha;

    /** Un punto guardado por un jugador, con lo que no se entiende de él. */
    public static final class Guardado {
        public final Punto punto;
        final CompoundTag otros;

        Guardado(Punto punto, CompoundTag otros) {
            this.punto = punto;
            this.otros = otros;
        }
    }

    /** Los puntos de un jugador, por número, y el número que llevará el siguiente. */
    public static final class Puntos {
        public final LinkedHashMap<Long, Guardado> lista = new LinkedHashMap<>();
        public long siguiente = 1;
        private final List<Tag> ilegibles = new ArrayList<>();
        private CompoundTag otros;
    }

    /** Una ubicación compartida: quién, con quién y hasta cuándo (milisegundos de verdad). */
    public static final class Compartida {
        public final UUID de, a;
        public long hasta;
        private CompoundTag otros;

        public Compartida(UUID de, UUID a, long hasta) {
            this.de = de;
            this.a = a;
            this.hasta = hasta;
        }
    }

    /** La última posición que se pudo enseñar de alguien (la que ven los demás si se va o deja de verse). */
    public record Posicion(int x, int y, int z, String dim, long cuando) {}

    private CompoundTag original = new CompoundTag();
    private final Map<UUID, Puntos> puntos = new HashMap<>();
    /** Por quien comparte, y dentro por quien recibe. */
    private final Map<UUID, LinkedHashMap<UUID, Compartida>> compartidas = new LinkedHashMap<>();
    private final Map<UUID, Posicion> posiciones = new HashMap<>();
    private final Map<UUID, CompoundTag> otrosPosicion = new HashMap<>();
    private final List<Tag> compartidasIlegibles = new ArrayList<>();

    public static Path archivo(MinecraftServer servidor) {
        return servidor.getWorldPath(LevelResource.ROOT).resolve("data").resolve(ARCHIVO + ".dat");
    }

    public static DatosMapa de(MinecraftServer servidor) {
        if (revisado != servidor) {
            revisado = servidor;
            abiertos = null;
            ArchivoSeguro.comprobar(archivo(servidor));
        }
        DatosMapa d = servidor.overworld().getDataStorage().computeIfAbsent(DatosMapa::cargar, DatosMapa::new, ARCHIVO);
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

    // ------------------------------------------------------------------ puntos

    /** Los puntos de ese jugador (vacíos si no tiene). */
    public Puntos puntos(UUID quien) {
        return puntos.computeIfAbsent(quien, u -> new Puntos());
    }

    /** Apunta un punto nuevo con el número que le toca. No comprueba nada: eso es cosa de {@link Mapa}. */
    public Punto nuevoPunto(UUID quien, String nombre, int color, int x, int y, int z, String dim) {
        Puntos p = puntos(quien);
        Punto nuevo = new Punto(p.siguiente++, nombre, color, x, y, z, dim);
        p.lista.put(nuevo.n(), new Guardado(nuevo, null));
        setDirty();
        return nuevo;
    }

    /** Borra un punto de ese jugador. @return si existía */
    public boolean borrarPunto(UUID quien, long n) {
        Puntos p = puntos.get(quien);
        if (p == null || p.lista.remove(n) == null) return false;
        setDirty();
        return true;
    }

    // ------------------------------------------------------------------ compartir

    /** Las que comparte esa persona (por quien las recibe). */
    public Map<UUID, Compartida> de(UUID quien) {
        Map<UUID, Compartida> m = compartidas.get(quien);
        return m == null ? Map.of() : m;
    }

    /** Todas, de todos. */
    public List<Compartida> todas() {
        List<Compartida> l = new ArrayList<>();
        for (Map<UUID, Compartida> m : compartidas.values()) l.addAll(m.values());
        return l;
    }

    /** Las que recibe esa persona. */
    public List<Compartida> para(UUID quien) {
        List<Compartida> l = new ArrayList<>();
        for (Map<UUID, Compartida> m : compartidas.values()) {
            Compartida c = m.get(quien);
            if (c != null) l.add(c);
        }
        return l;
    }

    public Compartida compartida(UUID de, UUID a) {
        return de(de).get(a);
    }

    /** Empieza (o alarga) una ubicación compartida. */
    public Compartida compartir(UUID de, UUID a, long hasta) {
        Compartida c = compartidas.computeIfAbsent(de, u -> new LinkedHashMap<>()).computeIfAbsent(a, u -> new Compartida(de, a, hasta));
        c.hasta = hasta;
        setDirty();
        return c;
    }

    /** Quita una ubicación compartida. Si quien compartía ya no comparte con nadie, se olvida su última posición. */
    public boolean dejar(UUID de, UUID a) {
        Map<UUID, Compartida> m = compartidas.get(de);
        if (m == null || m.remove(a) == null) return false;
        if (m.isEmpty()) {
            compartidas.remove(de);
            posiciones.remove(de);
            otrosPosicion.remove(de);
        }
        setDirty();
        return true;
    }

    /** Quienes comparten con alguien. */
    public Collection<UUID> quienesComparten() {
        return new ArrayList<>(compartidas.keySet());
    }

    public Posicion posicion(UUID quien) {
        return posiciones.get(quien);
    }

    /**
     * Apunta la última posición de alguien. Si sigue en el mismo sitio solo se pone al día la hora, y como mucho una vez
     * por minuto: así quien está quieto no hace que se escriba el archivo cada pocos segundos.
     */
    public void posicion(UUID quien, Posicion p) {
        Posicion antes = posiciones.get(quien);
        if (antes != null && antes.x() == p.x() && antes.y() == p.y() && antes.z() == p.z() && antes.dim().equals(p.dim())
                && p.cuando() - antes.cuando() < 60_000L) return;
        posiciones.put(quien, p);
        setDirty();
    }

    /** Olvida todas las últimas posiciones (el compartir se ha apagado). @return si había alguna */
    public boolean olvidarPosiciones() {
        if (posiciones.isEmpty()) return false;
        posiciones.clear();
        otrosPosicion.clear();
        setDirty();
        return true;
    }

    // ------------------------------------------------------------------ disco

    /** Una copia de lo que hay que escribir. Se hace en el hilo del servidor. */
    private CompoundTag copia() {
        CompoundTag raiz = new CompoundTag();
        raiz.put("data", save(new CompoundTag()));
        NbtUtils.addCurrentDataVersion(raiz);
        return raiz;
    }

    /** Escribe esa copia (si no hay ya escrita una más nueva). Desde cualquier hilo. */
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
                    Nova3.LOG.error("[Mapa] No se ha podido escribir {} (se sigue intentando)", destino, e);
                }
                return false;
            }
        }
    }

    /** Si ha cambiado y hace al menos {@link #CADA_MS} ms del último volcado, lo copia aquí y lo escribe en {@code disco}. */
    public static void volcarSiToca(MinecraftServer servidor, java.util.concurrent.Executor disco) {
        DatosMapa d = revisado == servidor ? abiertos : null;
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
        DatosMapa d = revisado == servidor ? abiertos : null;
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

    private static CompoundTag sobrante(CompoundTag t, String... conocidas) {
        CompoundTag resto = t.copy();
        for (String clave : conocidas) resto.remove(clave);
        return resto.isEmpty() ? null : resto;
    }

    private static UUID uuid(String texto) {
        try {
            return UUID.fromString(texto);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static DatosMapa cargar(CompoundTag tag) {
        DatosMapa d = new DatosMapa();
        d.original = tag.copy();
        int version = tag.getInt("version");
        if (version > VERSION)
            Nova3.LOG.warn("Los datos del mapa son de una versión más nueva ({}): se usa lo que se entiende y el resto se conserva", version);

        CompoundTag ps = tag.getCompound("puntos");
        for (String clave : ps.getAllKeys()) {
            UUID quien = uuid(clave);
            // lo que no es de un jugador se queda en "original" y vuelve al archivo tal cual
            if (quien == null || !ps.contains(clave, Tag.TAG_COMPOUND)) continue;
            CompoundTag t = ps.getCompound(clave);
            Puntos p = new Puntos();
            long mayor = 0;
            for (Tag x : t.getList("lista", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                Punto punto = c.contains("n", Tag.TAG_LONG) ? new Punto(c.getLong("n"), c.getString("nombre"), c.getInt("color"),
                        c.getInt("x"), c.getInt("y"), c.getInt("z"), c.getString("dim")) : null;
                if (punto == null || punto.nombre().isEmpty() || p.lista.containsKey(punto.n())) {
                    p.ilegibles.add(c.copy());
                    continue;
                }
                p.lista.put(punto.n(), new Guardado(punto, sobrante(c, CONOCIDAS_PUNTO)));
                mayor = Math.max(mayor, punto.n());
            }
            p.siguiente = Math.max(Math.max(1, t.getLong("siguiente")), mayor + 1);
            p.otros = sobrante(t, "lista", "siguiente");
            d.puntos.put(quien, p);
        }

        for (Tag x : tag.getList("compartidas", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            if (!c.hasUUID("de") || !c.hasUUID("a") || !c.contains("hasta", Tag.TAG_LONG)) {
                d.compartidasIlegibles.add(c.copy());
                continue;
            }
            Compartida comp = new Compartida(c.getUUID("de"), c.getUUID("a"), c.getLong("hasta"));
            comp.otros = sobrante(c, CONOCIDAS_COMPARTIDA);
            d.compartidas.computeIfAbsent(comp.de, u -> new LinkedHashMap<>()).put(comp.a, comp);
        }

        CompoundTag pos = tag.getCompound("posiciones");
        for (String clave : pos.getAllKeys()) {
            UUID quien = uuid(clave);
            if (quien == null || !pos.contains(clave, Tag.TAG_COMPOUND)) continue;
            CompoundTag c = pos.getCompound(clave);
            d.posiciones.put(quien, new Posicion(c.getInt("x"), c.getInt("y"), c.getInt("z"), c.getString("dim"), c.getLong("cuando")));
            CompoundTag resto = sobrante(c, CONOCIDAS_POSICION);
            if (resto != null) d.otrosPosicion.put(quien, resto);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        for (String clave : original.getAllKeys()) tag.put(clave, original.get(clave).copy());
        tag.putInt("version", Math.max(VERSION, original.getInt("version")));

        CompoundTag ps = tag.getCompound("puntos");
        // los jugadores que ya no tienen puntos se quitan (salvo que traigan algo que no se entiende)
        for (UUID quien : puntos.keySet()) ps.remove(quien.toString());
        puntos.forEach((quien, p) -> {
            if (p.lista.isEmpty() && p.ilegibles.isEmpty() && p.otros == null && p.siguiente == 1) return;
            CompoundTag t = p.otros == null ? new CompoundTag() : p.otros.copy();
            t.putLong("siguiente", p.siguiente);
            ListTag l = new ListTag();
            for (Guardado g : p.lista.values()) {
                CompoundTag c = g.otros == null ? new CompoundTag() : g.otros.copy();
                Punto x = g.punto;
                c.putLong("n", x.n());
                c.putString("nombre", x.nombre());
                c.putInt("color", x.color());
                c.putInt("x", x.x());
                c.putInt("y", x.y());
                c.putInt("z", x.z());
                c.putString("dim", x.dim());
                l.add(c);
            }
            for (Tag raro : p.ilegibles) l.add(raro.copy());
            t.put("lista", l);
            ps.put(quien.toString(), t);
        });
        tag.put("puntos", ps);

        ListTag cs = new ListTag();
        for (Map<UUID, Compartida> m : compartidas.values())
            for (Compartida c : m.values()) {
                CompoundTag t = c.otros == null ? new CompoundTag() : c.otros.copy();
                t.putUUID("de", c.de);
                t.putUUID("a", c.a);
                t.putLong("hasta", c.hasta);
                cs.add(t);
            }
        for (Tag raro : compartidasIlegibles) cs.add(raro.copy());
        tag.put("compartidas", cs);

        CompoundTag pos = new CompoundTag();
        // lo que no era de un jugador vuelve tal cual
        CompoundTag antes = original.getCompound("posiciones");
        for (String clave : antes.getAllKeys())
            if (uuid(clave) == null || !antes.contains(clave, Tag.TAG_COMPOUND)) pos.put(clave, antes.get(clave).copy());
        posiciones.forEach((quien, p) -> {
            CompoundTag c = otrosPosicion.containsKey(quien) ? otrosPosicion.get(quien).copy() : new CompoundTag();
            c.putInt("x", p.x());
            c.putInt("y", p.y());
            c.putInt("z", p.z());
            c.putString("dim", p.dim());
            c.putLong("cuando", p.cuando());
            pos.put(quien.toString(), c);
        });
        tag.put("posiciones", pos);
        return tag;
    }
}
