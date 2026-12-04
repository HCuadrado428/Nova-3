package com.nova3.admin;

import com.nova3.Nova3;
import com.nova3.movil.datos.ArchivoSeguro;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lo que los admins guardan en el servidor: los rangos, quién tiene cuál y quién está en vanish. Va en
 * {@code data/nova3_rangos.dat}, dentro del mundo.
 *
 * <p>Aquí están también las reglas de lo que vale en un rango ({@link #crear}, {@link #editar}): por mucho que mande un
 * cliente, de aquí no pasa un nombre vacío o larguísimo, un color que no existe o una sección que un rango no puede dar.
 *
 * <p>El archivo lleva número de versión. Si viene de una versión más nueva del mod, o trae cosas que esta no entiende
 * (un dato nuevo en un rango, una sección que aquí no existe), lo desconocido se conserva tal cual al volver a
 * guardar: nunca se tiran datos por no entenderlos.
 */
public class DatosAdmin extends SavedData {

    public static final int VERSION = 1;
    private static final String ARCHIVO = "nova3_rangos";
    /** El servidor cuyo archivo ya se ha comprobado y abierto. */
    private static MinecraftServer abierto;
    private static DatosAdmin datosAbiertos;

    /** Lo que venía en el archivo, para devolver al guardar lo que no entendemos. */
    private CompoundTag original = new CompoundTag();
    private final Map<String, Rango> rangos = new LinkedHashMap<>();
    /** De cada rango, lo que venía en el archivo y las secciones que esta versión no conoce. */
    private final Map<String, CompoundTag> rangoOriginal = new HashMap<>();
    private final Map<String, Set<String>> seccionesAjenas = new HashMap<>();
    /** Entradas de la lista de rangos que no se han podido leer: vuelven al archivo como estaban. */
    private final List<CompoundTag> rangosIlegibles = new ArrayList<>();
    private final Map<UUID, String> jugadores = new HashMap<>();
    private final Set<UUID> vanish = new HashSet<>();
    private int siguiente = 1;

    public static DatosAdmin de(MinecraftServer servidor) {
        if (abierto == servidor && datosAbiertos != null) return datosAbiertos;
        ArchivoSeguro.respaldarSiEstaRoto(servidor.getWorldPath(LevelResource.ROOT).resolve("data").resolve(ARCHIVO + ".dat"));
        datosAbiertos = servidor.overworld().getDataStorage().computeIfAbsent(DatosAdmin::cargar, DatosAdmin::new, ARCHIVO);
        abierto = servidor;
        return datosAbiertos;
    }

    /** Al parar el servidor: el siguiente (otro mundo de un jugador) abre su propio archivo. */
    static void cerrar() {
        abierto = null;
        datosAbiertos = null;
    }

    // ------------------------------------------------------------------ rangos

    /** Todos los rangos, en el orden en que se crearon. */
    public Collection<Rango> rangos() {
        return rangos.values();
    }

    /** El rango con ese id, o null. */
    public Rango rango(String id) {
        return rangos.get(id);
    }

    /** Crea un rango con ese nombre, sin etiqueta ni secciones. @return el rango, o null si el nombre no vale o no caben más */
    public Rango crear(String nombre) {
        String n = Rangos.limpiar(nombre, Rangos.MAX_NOMBRE, false);
        if (n == null || rangos.size() >= Rangos.MAX_RANGOS) return null;
        String id;
        do id = "r" + siguiente++;
        while (rangos.containsKey(id));
        Rango r = new Rango(id, n, "", Rangos.COLOR_BASE, Set.of());
        rangos.put(id, r);
        setDirty();
        return r;
    }

    /** Cambia un rango entero. Si algo no vale, no cambia nada. @return si se ha cambiado */
    public boolean editar(String id, String nombre, String etiqueta, int color, Collection<String> secciones) {
        if (!rangos.containsKey(id)) return false;
        String n = Rangos.limpiar(nombre, Rangos.MAX_NOMBRE, false), e = Rangos.limpiar(etiqueta, Rangos.MAX_ETIQUETA, true);
        if (n == null || e == null || color < 0 || color >= Rangos.COLORES) return false;
        if (secciones == null || secciones.size() > 64) return false;
        Set<String> s = new LinkedHashSet<>();
        for (String seccion : secciones) {
            Seccion existe = Secciones.porId(seccion);
            // un rango no puede dar una sección que no existe ni una que es solo de op
            if (existe == null || existe.soloOp()) return false;
            s.add(seccion);
        }
        rangos.put(id, new Rango(id, n, e, color, Set.copyOf(s)));
        setDirty();
        return true;
    }

    /** Borra un rango; quienes lo tenían se quedan sin rango. @return si existía */
    public boolean borrar(String id) {
        if (rangos.remove(id) == null) return false;
        rangoOriginal.remove(id);
        seccionesAjenas.remove(id);
        jugadores.values().removeIf(id::equals);
        setDirty();
        return true;
    }

    // ------------------------------------------------------------------ quién tiene cuál

    /** Da ese rango a ese jugador (o se lo quita, con ""). @return false si el rango no existe */
    public boolean asignar(UUID jugador, String id) {
        if (id == null || id.isEmpty()) jugadores.remove(jugador);
        else if (!rangos.containsKey(id)) return false;
        else jugadores.put(jugador, id);
        setDirty();
        return true;
    }

    /** El rango de ese jugador, o null. */
    public Rango rangoDe(UUID jugador) {
        String id = jugadores.get(jugador);
        return id == null ? null : rangos.get(id);
    }

    // ------------------------------------------------------------------ vanish

    public boolean enVanish(UUID jugador) {
        return vanish.contains(jugador);
    }

    /** Apunta que ese jugador está (o ya no está) en vanish. @return si ha cambiado algo */
    public boolean vanish(UUID jugador, boolean esta) {
        boolean cambia = esta ? vanish.add(jugador) : vanish.remove(jugador);
        if (cambia) setDirty();
        return cambia;
    }

    // ------------------------------------------------------------------ archivo

    private static String recortar(String s, int max) {
        String t = s.strip();
        return t.length() > max ? t.substring(0, max) : t;
    }

    public static DatosAdmin cargar(CompoundTag tag) {
        DatosAdmin d = new DatosAdmin();
        d.original = tag.copy();
        int version = tag.getInt("version");
        if (version > VERSION)
            Nova3.LOG.warn("Los datos de rangos son de una versión más nueva ({}): se usa lo que se entiende y el resto se conserva", version);
        d.siguiente = Math.max(1, tag.getInt("siguiente"));
        ListTag lista = tag.getList("rangos", Tag.TAG_COMPOUND);
        for (int i = 0; i < lista.size(); i++) {
            CompoundTag r = lista.getCompound(i);
            String id = r.getString("id");
            if (!id.matches("[a-z0-9_]{1,24}") || d.rangos.containsKey(id)) {
                d.rangosIlegibles.add(r.copy());
                continue;
            }
            Set<String> secciones = new LinkedHashSet<>(), ajenas = new LinkedHashSet<>();
            ListTag ss = r.getList("secciones", Tag.TAG_STRING);
            for (int k = 0; k < ss.size(); k++) {
                Seccion s = Secciones.porId(ss.getString(k));
                if (s != null && !s.soloOp()) secciones.add(s.id());
                else ajenas.add(ss.getString(k));
            }
            String nombre = recortar(r.getString("nombre"), Rangos.MAX_NOMBRE);
            int color = r.getInt("color");
            d.rangos.put(id, new Rango(id, nombre.isEmpty() ? id : nombre, recortar(r.getString("etiqueta"), Rangos.MAX_ETIQUETA),
                    color < 0 || color >= Rangos.COLORES ? Rangos.COLOR_BASE : color, Set.copyOf(secciones)));
            d.rangoOriginal.put(id, r.copy());
            d.seccionesAjenas.put(id, ajenas);
            // que un rango nuevo no repita nunca un id que ya está en uso
            if (id.matches("r[0-9]{1,8}")) d.siguiente = Math.max(d.siguiente, Integer.parseInt(id.substring(1)) + 1);
        }
        CompoundTag js = tag.getCompound("jugadores");
        for (String clave : js.getAllKeys()) {
            UUID id = uuid(clave);
            if (id != null) d.jugadores.put(id, js.getString(clave));
        }
        for (String clave : tag.getCompound("vanish").getAllKeys()) {
            UUID id = uuid(clave);
            if (id != null) d.vanish.add(id);
        }
        return d;
    }

    private static UUID uuid(String texto) {
        try {
            return UUID.fromString(texto);
        } catch (IllegalArgumentException e) {
            // no es un jugador: se queda en "original" y vuelve al archivo tal cual
            return null;
        }
    }

    /** Lo que había en ese trozo del archivo y no es de ningún jugador (no lo entendemos, pero no se tira). */
    private CompoundTag soloLoAjeno(String trozo) {
        CompoundTag t = new CompoundTag();
        CompoundTag antes = original.getCompound(trozo);
        for (String clave : antes.getAllKeys())
            if (uuid(clave) == null) t.put(clave, antes.get(clave).copy());
        return t;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        for (String clave : original.getAllKeys()) tag.put(clave, original.get(clave).copy());
        tag.putInt("version", Math.max(VERSION, original.getInt("version")));
        tag.putInt("siguiente", siguiente);

        ListTag lista = new ListTag();
        for (Rango r : rangos.values()) {
            CompoundTag t = rangoOriginal.containsKey(r.id()) ? rangoOriginal.get(r.id()).copy() : new CompoundTag();
            t.putString("id", r.id());
            t.putString("nombre", r.nombre());
            t.putString("etiqueta", r.etiqueta());
            t.putInt("color", r.color());
            ListTag ss = new ListTag();
            for (String s : r.secciones()) ss.add(StringTag.valueOf(s));
            for (String s : seccionesAjenas.getOrDefault(r.id(), Set.of())) ss.add(StringTag.valueOf(s));
            t.put("secciones", ss);
            lista.add(t);
        }
        for (CompoundTag ilegible : rangosIlegibles) lista.add(ilegible.copy());
        tag.put("rangos", lista);

        CompoundTag js = soloLoAjeno("jugadores");
        jugadores.forEach((id, rango) -> js.putString(id.toString(), rango));
        tag.put("jugadores", js);

        CompoundTag v = soloLoAjeno("vanish");
        for (UUID id : vanish) v.putBoolean(id.toString(), true);
        tag.put("vanish", v);
        return tag;
    }
}
