package com.nova3.admin;

import com.mojang.authlib.GameProfile;
import net.minecraft.SharedConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Los rangos de Nova 3 y las dos secciones del panel que los manejan: «Rangos» (crearlos, cambiarlos y borrarlos) y
 * «Jugadores» (dárselos y quitárselos a los conectados). Desde «Rangos» se ve además quién tiene cada uno, esté
 * conectado o no, y se le puede quitar.
 *
 * <p><b>Las dos son solo de op</b>: un rango no puede darlas. Así nadie que no sea op puede repartir permisos ni
 * ampliarse los suyos, por mucho que su rango le abra otras secciones. Entre op no hay jerarquía: cualquiera puede todo.
 */
public final class Rangos {

    private Rangos() {}

    public static final Seccion SECCION = Secciones.registrar(new Seccion(Panel.RANGOS, 20, true));
    public static final Seccion JUGADORES = Secciones.registrar(new Seccion(Panel.JUGADORES, 10, true));

    /** Cuántos rangos puede haber como mucho. */
    public static final int MAX_RANGOS = 32;
    /** Lo máximo que miden el nombre y la etiqueta de un rango. */
    public static final int MAX_NOMBRE = 24, MAX_ETIQUETA = 16;
    /** Los colores que puede tener una etiqueta: los 16 del chat, del 0 (negro) al 15 (blanco). */
    public static final int COLORES = 16, COLOR_BASE = 15;
    /** Cuántos nombres se mandan de una vez al pedir quién tiene un rango. */
    public static final int MIEMBROS_POR_PAGINA = 50;

    /**
     * Deja un texto que viene de un cliente listo para guardarlo: sin espacios (ni nada que no se vea) alrededor.
     *
     * @return el texto, o null si no vale: lleva letras que el chat no admite (saltos de línea, códigos de color «§»...)
     * o caracteres invisibles, es más largo que {@code maximo}, no tiene nada que se vea o está vacío sin poder estarlo
     */
    public static String limpiar(String texto, int maximo, boolean puedeEstarVacio) {
        if (texto == null) return null;
        for (int i = 0; i < texto.length(); i++)
            if (!SharedConstants.isAllowedChatCharacter(texto.charAt(i))) return null;
        String t = texto.strip();
        if (t.isEmpty()) return puedeEstarVacio ? "" : null;
        // nada de caracteres de formato (los de ancho cero): sirven para que dos nombres distintos parezcan el mismo
        if (t.codePoints().anyMatch(Rangos::esDeFormato)) return null;
        // fuera lo que no se ve al principio y al final; si no queda nada, eran solo huecos
        int desde = 0, hasta = t.length();
        while (desde < hasta && !seVe(t.codePointAt(desde))) desde += Character.charCount(t.codePointAt(desde));
        while (hasta > desde && !seVe(t.codePointBefore(hasta))) hasta -= Character.charCount(t.codePointBefore(hasta));
        t = t.substring(desde, hasta);
        if (t.isEmpty() || t.length() > maximo) return null;
        return t;
    }

    private static boolean esDeFormato(int letra) {
        int tipo = Character.getType(letra);
        return tipo == Character.FORMAT || tipo == Character.CONTROL || tipo == Character.PRIVATE_USE || tipo == Character.UNASSIGNED
                || tipo == Character.SURROGATE || tipo == Character.LINE_SEPARATOR || tipo == Character.PARAGRAPH_SEPARATOR;
    }

    /**
     * Si esa letra pinta algo en pantalla. No lo hacen los espacios (hay muchos más que el de la barra), los
     * caracteres de formato, los acentos sueltos ni unos cuantos «rellenos» que el juego dibuja como un hueco.
     */
    public static boolean seVe(int letra) {
        if (Character.isWhitespace(letra) || Character.isSpaceChar(letra) || esDeFormato(letra)) return false;
        int tipo = Character.getType(letra);
        if (tipo == Character.NON_SPACING_MARK || tipo == Character.ENCLOSING_MARK || tipo == Character.COMBINING_SPACING_MARK) return false;
        return switch (letra) {
            case 0x2800, 0x3164, 0x115F, 0x1160, 0xFFA0, 0x034F, 0x17B4, 0x17B5, 0x180B, 0x180C, 0x180D -> false;
            default -> true;
        };
    }

    /** Si la condición no se cumple, la acción se da por mala: se ignora y queda apuntada en el registro. */
    public static void exigir(boolean condicion, String que) {
        if (!condicion) throw new IllegalArgumentException(que);
    }

    public static void registrar() {
        PanelRed.alRecibir(Panel.RANGOS, "crear", (j, b) -> {
            String nombre = b.readUtf(MAX_NOMBRE * 2);
            exigir(DatosAdmin.de(j.server).crear(nombre) != null, "no se puede crear ese rango");
            Panel.refrescar(j.server);
        });
        PanelRed.alRecibir(Panel.RANGOS, "editar", (j, b) -> {
            String id = b.readUtf(PanelRed.MAX_NOMBRE), nombre = b.readUtf(MAX_NOMBRE * 2), etiqueta = b.readUtf(MAX_ETIQUETA * 2);
            int color = b.readVarInt();
            int cuantas = b.readVarInt();
            exigir(cuantas >= 0 && cuantas <= 64, "demasiadas secciones");
            String[] secciones = new String[cuantas];
            for (int i = 0; i < cuantas; i++) secciones[i] = b.readUtf(PanelRed.MAX_NOMBRE);
            exigir(DatosAdmin.de(j.server).editar(id, nombre, etiqueta, color, List.of(secciones)), "ese cambio de rango no vale");
            Panel.refrescar(j.server);
        });
        PanelRed.alRecibir(Panel.RANGOS, "borrar", (j, b) -> {
            exigir(DatosAdmin.de(j.server).borrar(b.readUtf(PanelRed.MAX_NOMBRE)), "ese rango no existe");
            Panel.refrescar(j.server);
        });
        PanelRed.alRecibir(Panel.JUGADORES, "rango", (j, b) -> {
            UUID aQuien = b.readUUID();
            String id = b.readUtf(PanelRed.MAX_NOMBRE);
            DatosAdmin datos = DatosAdmin.de(j.server);
            exigir(datos.asignar(aQuien, id), "ese rango no existe");
            // se apunta su nombre: así sale en la lista de quién tiene el rango aunque no esté conectado
            ServerPlayer suyo = j.server.getPlayerList().getPlayer(aQuien);
            if (suyo != null) datos.recordar(aQuien, suyo.getGameProfile().getName());
            Panel.refrescar(j.server);
        });
        // quién tiene un rango, conectado o no: por páginas, y solo cuando el op lo pide
        PanelRed.alRecibir(Panel.RANGOS, "pedir_miembros", (j, b) -> {
            String id = b.readUtf(PanelRed.MAX_NOMBRE);
            int pagina = b.readVarInt();
            DatosAdmin datos = DatosAdmin.de(j.server);
            exigir(datos.rango(id) != null && pagina >= 0 && pagina <= 10000, "ese rango no existe");
            List<Miembro> todos = miembros(j.server, id);
            int desde = Math.min(todos.size(), pagina * MIEMBROS_POR_PAGINA), hasta = Math.min(todos.size(), desde + MIEMBROS_POR_PAGINA);
            PanelRed.enviar(j, Panel.RANGOS, "miembros", o -> {
                o.writeUtf(id);
                o.writeVarInt(pagina);
                o.writeVarInt(todos.size());
                o.writeCollection(todos.subList(desde, hasta), (oo, m) -> {
                    oo.writeUUID(m.id());
                    oo.writeUtf(m.nombre());
                    oo.writeBoolean(m.conectado());
                });
            });
        });
    }

    /** Alguien que tiene un rango: quién es, cómo se llama (o se llamaba la última vez) y si está conectado. */
    public record Miembro(UUID id, String nombre, boolean conectado) {}

    /** Quiénes tienen ese rango, conectados o no, por orden alfabético. */
    public static List<Miembro> miembros(MinecraftServer s, String rango) {
        DatosAdmin datos = DatosAdmin.de(s);
        List<Miembro> l = new ArrayList<>();
        for (UUID id : datos.miembros(rango)) {
            ServerPlayer j = s.getPlayerList().getPlayer(id);
            String nombre = j != null ? j.getGameProfile().getName() : datos.nombreDe(id);
            if (nombre == null && s.getProfileCache() != null)
                nombre = s.getProfileCache().get(id).map(GameProfile::getName).orElse(null);
            // de quien no se sabe el nombre (datos de antes de que se apuntaran) se enseña el principio de su id
            if (nombre == null || nombre.isEmpty()) nombre = id.toString().substring(0, 8);
            l.add(new Miembro(id, nombre, j != null));
        }
        l.sort(Comparator.comparing(Miembro::nombre, String.CASE_INSENSITIVE_ORDER));
        return l;
    }

    /** El rango de ese jugador, o null. */
    public static Rango de(ServerPlayer j) {
        return DatosAdmin.de(j.server).rangoDe(j.getUUID());
    }
}
