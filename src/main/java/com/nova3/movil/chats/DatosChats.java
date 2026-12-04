package com.nova3.movil.chats;

import com.nova3.Nova3;
import com.nova3.movil.datos.ArchivoSeguro;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lo que la agenda y los chats guardan en el servidor, para todos los jugadores: quién llevaba móvil la última vez
 * que se le vio, y los chats con sus mensajes. Va en {@code data/nova3_chats.dat}, dentro del mundo, aparte de los
 * datos por jugador del móvil: si un día este archivo se estropea, no se lleva por delante lo demás (y al revés).
 *
 * <p>Lleva número de versión. Lo que venga de una versión más nueva, o que esta no entienda, se conserva tal cual al
 * volver a guardar (en el archivo, en cada chat, en cada mensaje y en cada persona).
 */
public class DatosChats extends SavedData {

    public static final int VERSION = 1;
    private static final String ARCHIVO = "nova3_chats";
    private static final String[] CONOCIDAS_PERSONA = {"nombre", "movil", "visto"};
    /** El servidor cuyo archivo ya se ha comprobado (se mira una vez por arranque, antes de abrirlo). */
    private static MinecraftServer revisado;

    /** Alguien a quien el servidor ha visto alguna vez. */
    public static final class Persona {
        public final UUID id;
        public String nombre = "";
        /** Si llevaba un móvil encima la última vez que se miró (al salir, se queda como estaba). */
        public boolean movil;
        /** Cuándo se le vio por última vez (hora de verdad). */
        public long visto;
        private CompoundTag otros;

        Persona(UUID id) {
            this.id = id;
        }
    }

    /** Lo que venía en el archivo, para devolver al guardar lo que no entendemos. */
    private CompoundTag original = new CompoundTag();
    private final Map<UUID, Persona> personas = new HashMap<>();
    private final Map<Integer, Chat> chats = new LinkedHashMap<>();
    private final List<Tag> chatsIlegibles = new ArrayList<>();
    private int siguiente = 1;

    // índices (no se guardan: salen de los chats)
    private final Map<UUID, Set<Integer>> deCadaUno = new HashMap<>();
    private final Map<String, Integer> privados = new HashMap<>();

    public static DatosChats de(MinecraftServer servidor) {
        if (revisado != servidor) {
            revisado = servidor;
            ArchivoSeguro.respaldarSiEstaRoto(servidor.getWorldPath(LevelResource.ROOT).resolve("data").resolve(ARCHIVO + ".dat"));
        }
        return servidor.overworld().getDataStorage().computeIfAbsent(DatosChats::cargar, DatosChats::new, ARCHIVO);
    }

    /** Hay que llamarlo después de cambiar cualquier cosa, para que se guarde con el mundo. */
    public void cambiado() {
        setDirty();
    }

    /** Una copia de ese trozo sin las claves que sí se entienden, o null si no sobra nada. */
    static CompoundTag sobrante(CompoundTag t, String... conocidas) {
        CompoundTag resto = t.copy();
        for (String clave : conocidas) resto.remove(clave);
        return resto.isEmpty() ? null : resto;
    }

    // ------------------------------------------------------------------ personas

    /** Lo que se sabe de esa persona, o null si nunca se la ha visto. */
    public Persona persona(UUID id) {
        return personas.get(id);
    }

    public Collection<Persona> personas() {
        return personas.values();
    }

    /** Apunta cómo se llama esa persona y si lleva móvil. */
    public Persona recordar(UUID id, String nombre, boolean movil) {
        Persona p = personas.computeIfAbsent(id, Persona::new);
        p.nombre = nombre;
        p.movil = movil;
        p.visto = System.currentTimeMillis();
        setDirty();
        return p;
    }

    /** El nombre de esa persona ({@code ?} si nunca se la ha visto). */
    public String nombre(UUID id) {
        Persona p = personas.get(id);
        return p == null || p.nombre.isEmpty() ? "?" : p.nombre;
    }

    // ------------------------------------------------------------------ chats

    public Chat chat(int id) {
        return chats.get(id);
    }

    public Collection<Chat> chats() {
        return chats.values();
    }

    /** Los chats en los que está esa persona. */
    public List<Chat> de(UUID quien) {
        List<Chat> l = new ArrayList<>();
        for (int id : deCadaUno.getOrDefault(quien, Set.of())) {
            Chat c = chats.get(id);
            if (c != null) l.add(c);
        }
        return l;
    }

    /** En cuántos grupos está esa persona. */
    public int grupos(UUID quien) {
        int n = 0;
        for (Chat c : de(quien)) if (c.grupo) n++;
        return n;
    }

    private static String clave(UUID a, UUID b) {
        return a.compareTo(b) < 0 ? a + "/" + b : b + "/" + a;
    }

    /** El chat entre esas dos personas, o null si no han abierto ninguno. */
    public Chat privado(UUID a, UUID b) {
        Integer id = privados.get(clave(a, b));
        return id == null ? null : chats.get(id);
    }

    /** Crea el chat entre dos personas (si ya existía, devuelve ese). No comprueba permisos: eso es cosa de {@link Chats}. */
    public Chat nuevoPrivado(UUID creador, UUID otro) {
        Chat ya = privado(creador, otro);
        if (ya != null) return ya;
        Chat c = nuevo(false, creador);
        meter(c, creador);
        meter(c, otro);
        privados.put(clave(creador, otro), c.id);
        return c;
    }

    /** Crea un grupo con solo quien lo crea dentro. No comprueba permisos ni límites: eso es cosa de {@link Chats}. */
    public Chat nuevoGrupo(String nombre, UUID creador) {
        Chat c = nuevo(true, creador);
        c.nombre = nombre;
        meter(c, creador);
        return c;
    }

    private Chat nuevo(boolean grupo, UUID creador) {
        Chat c = new Chat(siguiente++, grupo);
        c.creador = creador;
        c.creado = System.currentTimeMillis();
        chats.put(c.id, c);
        setDirty();
        return c;
    }

    /** Mete a alguien en un chat. Lo que había antes lo da por leído. */
    public void meter(Chat c, UUID quien) {
        c.miembros.putIfAbsent(quien, c.siguiente - 1);
        deCadaUno.computeIfAbsent(quien, u -> new LinkedHashSet<>()).add(c.id);
        setDirty();
    }

    /**
     * Saca a alguien de un chat. Si era quien lo creó, el grupo pasa al que más tiempo lleva; si no queda nadie, el
     * chat se borra.
     */
    public void sacar(Chat c, UUID quien) {
        c.olvidar(quien);
        Set<Integer> suyos = deCadaUno.get(quien);
        if (suyos != null) suyos.remove(c.id);
        if (c.miembros.isEmpty()) chats.remove(c.id);
        else if (quien.equals(c.creador)) c.creador = c.miembros.keySet().iterator().next();
        setDirty();
    }

    private void indexar(Chat c) {
        for (UUID m : c.miembros.keySet()) deCadaUno.computeIfAbsent(m, u -> new LinkedHashSet<>()).add(c.id);
        if (!c.grupo && c.miembros.size() == 2) {
            UUID[] dos = c.miembros.keySet().toArray(new UUID[0]);
            privados.put(clave(dos[0], dos[1]), c.id);
        }
    }

    // ------------------------------------------------------------------ archivo

    public static DatosChats cargar(CompoundTag tag) {
        DatosChats d = new DatosChats();
        d.original = tag.copy();
        d.original.remove("chats");
        int version = tag.getInt("version");
        if (version > VERSION)
            Nova3.LOG.warn("Los chats guardados son de una versión más nueva ({}): se usa lo que se entiende y el resto se conserva", version);
        CompoundTag ps = tag.getCompound("personas");
        for (String clave : ps.getAllKeys()) {
            try {
                Persona p = new Persona(UUID.fromString(clave));
                CompoundTag t = ps.getCompound(clave);
                p.nombre = t.getString("nombre");
                p.movil = t.getBoolean("movil");
                p.visto = t.getLong("visto");
                p.otros = sobrante(t, CONOCIDAS_PERSONA);
                d.personas.put(p.id, p);
            } catch (IllegalArgumentException e) {
                // no es una persona: se queda en "original" y vuelve al archivo tal cual
            }
        }
        int mayor = 0;
        for (Tag t : tag.getList("chats", CompoundTag.TAG_COMPOUND)) {
            Chat c = Chat.cargar((CompoundTag) t);
            if (c == null || d.chats.containsKey(c.id)) {
                d.chatsIlegibles.add(t.copy());
                continue;
            }
            d.chats.put(c.id, c);
            d.indexar(c);
            mayor = Math.max(mayor, c.id);
        }
        d.siguiente = Math.max(Math.max(1, tag.getInt("siguiente")), mayor + 1);
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        for (String clave : original.getAllKeys()) tag.put(clave, original.get(clave).copy());
        tag.putInt("version", Math.max(VERSION, original.getInt("version")));
        tag.putInt("siguiente", siguiente);
        CompoundTag ps = tag.getCompound("personas");
        personas.forEach((id, p) -> {
            CompoundTag t = p.otros == null ? new CompoundTag() : p.otros.copy();
            t.putString("nombre", p.nombre);
            t.putBoolean("movil", p.movil);
            t.putLong("visto", p.visto);
            ps.put(id.toString(), t);
        });
        tag.put("personas", ps);
        ListTag cs = new ListTag();
        for (Chat c : chats.values()) cs.add(c.guardar());
        for (Tag raro : chatsIlegibles) cs.add(raro.copy());
        tag.put("chats", cs);
        return tag;
    }
}
