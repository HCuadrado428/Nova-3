package com.nova3.admin;

import net.minecraft.SharedConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;

/**
 * Los rangos de Nova 3 y las dos secciones del panel que los manejan: «Rangos» (crearlos, cambiarlos y borrarlos) y
 * «Jugadores» (dárselos y quitárselos a los conectados).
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

    /**
     * Deja un texto que viene de un cliente listo para guardarlo: sin espacios alrededor.
     *
     * @return el texto, o null si no vale: lleva letras que el chat no admite (saltos de línea, códigos de color «§»...),
     * es más largo que {@code maximo} o está vacío sin poder estarlo
     */
    public static String limpiar(String texto, int maximo, boolean puedeEstarVacio) {
        if (texto == null) return null;
        for (int i = 0; i < texto.length(); i++)
            if (!SharedConstants.isAllowedChatCharacter(texto.charAt(i))) return null;
        String t = texto.strip();
        if (t.length() > maximo || (t.isEmpty() && !puedeEstarVacio)) return null;
        return t;
    }

    /** Si la condición no se cumple, la acción se da por mala: se ignora y queda apuntada en el registro. */
    static void exigir(boolean condicion, String que) {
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
            exigir(DatosAdmin.de(j.server).asignar(aQuien, id), "ese rango no existe");
            Panel.refrescar(j.server);
        });
    }

    /** El rango de ese jugador, o null. */
    public static Rango de(ServerPlayer j) {
        return DatosAdmin.de(j.server).rangoDe(j.getUUID());
    }
}
