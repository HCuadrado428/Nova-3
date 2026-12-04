package com.nova3.client.movil.mapa;

import com.nova3.client.movil.AppCliente;
import com.nova3.client.movil.AppsCliente;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.chats.AvisoChat;
import com.nova3.client.movil.chats.VistaChat;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.mapa.Mapa;
import com.nova3.movil.mapa.Punto;
import com.nova3.registro.Sonidos;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * La app Mapa en el cliente: lo que el servidor le ha contado (mis puntos, con quién comparto y quién me comparte) y el
 * destino del GPS. Lo explorado está en {@link Explorado}; la flecha del HUD, en {@link Gps}.
 */
public final class MapaCliente {

    private MapaCliente() {}

    // glifos de la hoja de iconos que usa el mapa
    public static final int G_PIN = 30, G_CENTRO = 35, G_LISTA = 38, G_PERSONA_MAS = 34;

    /** Una ubicación que me comparten, como la ha mandado el servidor. */
    public record Recibida(UUID de, String nombre, long hasta, boolean hay, int x, int y, int z, String dim, long cuando, boolean directo) {
        static Recibida leer(FriendlyByteBuf b) {
            UUID de = b.readUUID();
            String nombre = b.readUtf();
            long hasta = b.readLong();
            if (!b.readBoolean()) return new Recibida(de, nombre, hasta, false, 0, 0, 0, "", 0, false);
            return new Recibida(de, nombre, hasta, true, b.readInt(), b.readInt(), b.readInt(), b.readUtf(), b.readLong(), b.readBoolean());
        }
    }

    /** Con quién comparto yo, y hasta cuándo. */
    public record Mia(UUID a, String nombre, long hasta) {}

    /** A dónde lleva el GPS: un punto mío, la ubicación de alguien (que se va moviendo) o un sitio tocado en el mapa. */
    public record Destino(String nombre, long punto, UUID amigo, int x, int y, int z, String dim) {}

    /** Mis puntos, por número. */
    public static final Map<Long, Punto> PUNTOS = new LinkedHashMap<>();
    public static boolean puntosRecibidos;
    public static final Map<UUID, Recibida> RECIBIDAS = new LinkedHashMap<>();
    public static List<Mia> mias = List.of();
    public static int maxPuntos = 50;
    public static boolean sePuedeCompartir = true;
    /** El destino del GPS, o null. */
    public static Destino destino;

    public static String app() {
        return Mapa.APP.id();
    }

    public static boolean activa() {
        return MovilCliente.APPS_ACTIVAS.contains(app());
    }

    private static void limpiar() {
        PUNTOS.clear();
        puntosRecibidos = false;
        RECIBIDAS.clear();
        mias = List.of();
        destino = null;
    }

    public static void pedir() {
        MovilCliente.accion(app(), "pedir", b -> {});
    }

    public static void guardar(String nombre, int color, int x, int y, int z, String dim) {
        MovilCliente.accion(app(), "guardar", b -> {
            b.writeUtf(nombre);
            b.writeByte(color);
            b.writeInt(x);
            b.writeInt(y);
            b.writeInt(z);
            b.writeUtf(dim);
        });
    }

    public static void borrar(long n) {
        MovilCliente.accion(app(), "borrar", b -> b.writeVarLong(n));
    }

    public static void compartir(UUID con, int minutos) {
        MovilCliente.accion(app(), "compartir", b -> {
            b.writeUUID(con);
            b.writeVarInt(minutos);
        });
    }

    public static void parar(UUID con) {
        MovilCliente.accion(app(), "parar", b -> b.writeUUID(con));
    }

    /** Con quién comparto ahora, o null. */
    public static Mia mia(UUID con) {
        for (Mia m : mias) if (m.a().equals(con)) return m;
        return null;
    }

    /** Pone el GPS hacia un punto mío. */
    public static void irA(Punto p) {
        destino = new Destino(p.nombre(), p.n(), null, p.x(), p.y(), p.z(), p.dim());
    }

    /** Pone el GPS hacia alguien que me comparte su ubicación. */
    public static void irA(Recibida r) {
        if (r.hay()) destino = new Destino(r.nombre(), -1, r.de(), r.x(), r.y(), r.z(), r.dim());
    }

    /** Pone el GPS hacia un sitio cualquiera. */
    public static void irA(String nombre, int x, int y, int z, String dim) {
        destino = new Destino(nombre, -1, null, x, y, z, dim);
    }

    /** Minutos que quedan hasta ese momento (redondeando hacia arriba), según el reloj de este ordenador. */
    public static long minutosHasta(long hasta) {
        return Math.max(0, (hasta - System.currentTimeMillis() + 59_999L) / 60_000L);
    }

    /** El nombre de una dimensión para enseñar. */
    public static String nombreDimension(String dim) {
        String clave = "movil.nova3.mapa.dim." + dim.replace(':', '.');
        return I18n.exists(clave) ? I18n.get(clave) : dim;
    }

    public static void registrar() {
        AppsCliente.registrar(new AppCliente(Mapa.APP, Ui.APP_MAPA, VistaMapa::new));
        Explorado.registrar();
        Gps.registrar();
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(MapaCliente::limpiar));
        // en un chat entre dos, un botón para compartirle la ubicación
        VistaChat.registrarBotonPrivado(new VistaChat.BotonCabecera(G_PIN, r -> activa() && sePuedeCompartir,
                (movil, r) -> movil.abrir(new VistaCompartir(r.quien(), r.nombre()))));

        String app = app();
        MovilCliente.alRecibir(app, "limites", b -> {
            limpiar();
            maxPuntos = b.readVarInt();
            sePuedeCompartir = b.readBoolean();
        });
        MovilCliente.alRecibir(app, "puntos", b -> {
            if (b.readBoolean()) PUNTOS.clear();
            for (Punto p : b.readList(Punto::leer)) PUNTOS.put(p.n(), p);
            puntosRecibidos = true;
        });
        MovilCliente.alRecibir(app, "punto", b -> {
            Punto p = Punto.leer(b);
            PUNTOS.put(p.n(), p);
        });
        MovilCliente.alRecibir(app, "borrado", b -> {
            long n = b.readVarLong();
            PUNTOS.remove(n);
            if (destino != null && destino.punto() == n) destino = null;
        });
        MovilCliente.alRecibir(app, "mias", b -> {
            List<Mia> l = new ArrayList<>();
            int n = b.readVarInt();
            for (int i = 0; i < n; i++) l.add(new Mia(b.readUUID(), b.readUtf(), b.readLong()));
            mias = l;
        });
        MovilCliente.alRecibir(app, "ubicacion", b -> {
            Recibida r = Recibida.leer(b);
            RECIBIDAS.put(r.de(), r);
            // el GPS que va hacia esa persona sigue su posición nueva
            if (destino != null && r.de().equals(destino.amigo())) irA(r);
        });
        MovilCliente.alRecibir(app, "fin", b -> {
            UUID de = b.readUUID();
            RECIBIDAS.remove(de);
            if (destino != null && de.equals(destino.amigo())) destino = null;
        });
        MovilCliente.alRecibir(app, "compartida", b -> {
            b.readUUID();
            String nombre = b.readUtf();
            int minutos = b.readVarInt();
            AvisoChat.mostrar(Ui.APP_MAPA, nombre, I18n.get("movil.nova3.mapa.aviso", minutos));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(Sonidos.MOVIL_MENSAJE, 1.0F));
        });
    }
}
