package com.nova3.movil.chats;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Un chat guardado en el servidor: entre dos personas o de grupo. Solo lo tocan {@link Chats} y {@link DatosChats}:
 * quien quiera cambiar algo pasa por {@link Chats}, que es quien comprueba los permisos.
 */
public final class Chat {

    private static final String[] CONOCIDAS = {"id", "grupo", "nombre", "creador", "creado", "siguiente", "miembros", "mensajes"};
    private static final String[] CONOCIDAS_MIEMBRO = {"id", "leido"};

    public final int id;
    public final boolean grupo;
    /** El nombre del grupo (vacío en un chat entre dos: cada uno ve el nombre del otro). */
    public String nombre = "";
    /** Quien lo abrió. En un grupo es quien puede añadir y quitar gente. */
    public UUID creador;
    /** Cuándo se creó (hora de verdad). */
    public long creado;
    /** El número que llevará el siguiente mensaje. */
    public long siguiente = 1;
    /** La gente del chat, por orden de llegada, y hasta qué mensaje ha leído cada uno. */
    public final Map<UUID, Long> miembros = new LinkedHashMap<>();
    /** Los mensajes, del más viejo al más nuevo. */
    public final List<Mensaje> mensajes = new ArrayList<>();

    /** Lo guardado que esta versión no entiende: se devuelve tal cual al guardar. */
    private CompoundTag otros;
    private final Map<UUID, CompoundTag> otrosDeMiembro = new HashMap<>();
    private final List<Tag> ilegibles = new ArrayList<>();

    Chat(int id, boolean grupo) {
        this.id = id;
        this.grupo = grupo;
    }

    public boolean es(UUID quien) {
        return miembros.containsKey(quien);
    }

    /** En un chat entre dos, la otra persona (null si no hay). */
    public UUID otro(UUID yo) {
        for (UUID m : miembros.keySet())
            if (!m.equals(yo)) return m;
        return null;
    }

    public Mensaje ultimo() {
        return mensajes.isEmpty() ? null : mensajes.get(mensajes.size() - 1);
    }

    /** Cuántos mensajes de otros hay después del último que esa persona ha leído. */
    public int sinLeer(UUID quien) {
        long leido = miembros.getOrDefault(quien, Long.MAX_VALUE);
        int n = 0;
        for (int i = mensajes.size() - 1; i >= 0 && mensajes.get(i).n() > leido; i--)
            if (!mensajes.get(i).autor().equals(quien)) n++;
        return n;
    }

    /**
     * Apunta un mensaje nuevo. Si con él se pasa del tope, se van los más viejos. Quien lo escribe lo da por leído.
     *
     * @param tope cuántos mensajes se guardan como mucho
     */
    public Mensaje anotar(UUID autor, String nombreAutor, String texto, long cuando, CompoundTag adjunto, int tope) {
        Mensaje m = new Mensaje(siguiente++, autor, nombreAutor, texto, cuando, adjunto, null);
        mensajes.add(m);
        while (mensajes.size() > Math.max(1, tope)) mensajes.remove(0);
        if (miembros.containsKey(autor)) miembros.put(autor, m.n());
        return m;
    }

    /** Los últimos {@code cuantos} mensajes anteriores al número {@code antesDe}, del más viejo al más nuevo. */
    public List<Mensaje> pagina(long antesDe, int cuantos) {
        int fin = mensajes.size();
        while (fin > 0 && mensajes.get(fin - 1).n() >= antesDe) fin--;
        return new ArrayList<>(mensajes.subList(Math.max(0, fin - cuantos), fin));
    }

    /** Si queda algún mensaje anterior a ese número. */
    public boolean hayAntes(long n) {
        return !mensajes.isEmpty() && mensajes.get(0).n() < n;
    }

    CompoundTag guardar() {
        CompoundTag t = otros == null ? new CompoundTag() : otros.copy();
        t.putInt("id", id);
        t.putBoolean("grupo", grupo);
        t.putString("nombre", nombre);
        if (creador != null) t.putUUID("creador", creador);
        t.putLong("creado", creado);
        t.putLong("siguiente", siguiente);
        ListTag ms = new ListTag();
        miembros.forEach((quien, leido) -> {
            CompoundTag m = otrosDeMiembro.containsKey(quien) ? otrosDeMiembro.get(quien).copy() : new CompoundTag();
            m.putUUID("id", quien);
            m.putLong("leido", leido);
            ms.add(m);
        });
        t.put("miembros", ms);
        ListTag msj = new ListTag();
        for (Mensaje m : mensajes) msj.add(m.guardar());
        for (Tag raro : ilegibles) msj.add(raro.copy());
        t.put("mensajes", msj);
        return t;
    }

    /** @return el chat, o null si ese trozo no es un chat que se entienda */
    static Chat cargar(CompoundTag t) {
        if (!t.contains("id", CompoundTag.TAG_INT) || !t.contains("miembros", CompoundTag.TAG_LIST)) return null;
        Chat c = new Chat(t.getInt("id"), t.getBoolean("grupo"));
        c.nombre = t.getString("nombre");
        c.creador = t.hasUUID("creador") ? t.getUUID("creador") : null;
        c.creado = t.getLong("creado");
        c.otros = DatosChats.sobrante(t, CONOCIDAS);
        for (Tag tm : t.getList("miembros", CompoundTag.TAG_COMPOUND)) {
            CompoundTag m = (CompoundTag) tm;
            if (!m.hasUUID("id")) continue;
            UUID quien = m.getUUID("id");
            c.miembros.put(quien, m.getLong("leido"));
            CompoundTag resto = DatosChats.sobrante(m, CONOCIDAS_MIEMBRO);
            if (resto != null) c.otrosDeMiembro.put(quien, resto);
        }
        long mayor = 0;
        for (Tag tm : t.getList("mensajes", CompoundTag.TAG_COMPOUND)) {
            Mensaje m = Mensaje.cargar((CompoundTag) tm);
            if (m == null) c.ilegibles.add(tm.copy());
            else {
                c.mensajes.add(m);
                mayor = Math.max(mayor, m.n());
            }
        }
        c.mensajes.sort((a, b) -> Long.compare(a.n(), b.n()));
        c.siguiente = Math.max(t.getLong("siguiente"), mayor + 1);
        return c;
    }

    /** Al quitar a alguien se va también lo que se guardaba de él sin entenderlo. */
    void olvidar(UUID quien) {
        miembros.remove(quien);
        otrosDeMiembro.remove(quien);
    }
}
