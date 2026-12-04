package com.nova3.client.movil.red;

import com.nova3.client.movil.MovilCliente;
import com.nova3.movil.red.Subidas;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.Util;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * La mitad del cliente de {@link Subidas}: sube algo grande al servidor en trozos. Manda como mucho un trozo por tic
 * (unos 580 KB por segundo, por debajo del tope del servidor) y nunca más de {@link #VENTANA} trozos sin que el
 * servidor haya dicho que los tiene: si la conexión va lenta, espera en vez de amontonar.
 *
 * <pre>{@code
 * SubidasCliente.subir("mi_app", "mi_tipo", bytes, motivo -> {
 *     if (motivo == null) ...  // guardado
 *     else ...                  // no: motivo es una palabra (ver Subidas y el receptor del tipo)
 * });
 * }</pre>
 * El aviso de cómo acaba llega en el hilo del juego.
 */
public final class SubidasCliente {

    private SubidasCliente() {}

    /** Trozos que se pueden mandar sin que el servidor haya contestado. */
    public static final int VENTANA = 4;
    /** Tiempo sin noticias del servidor tras el que se da una subida por perdida. */
    public static final long ESPERA_MS = 40_000L;

    private static final class Subida {
        final String app;
        final int ref, n;
        final byte[] datos;
        final Consumer<String> fin;
        int siguiente, confirmados;
        boolean empezada;
        long ultimo = Util.getMillis();

        Subida(String app, int ref, byte[] datos, Consumer<String> fin) {
            this.app = app;
            this.ref = ref;
            this.datos = datos;
            this.n = Subidas.trozos(datos.length);
            this.fin = fin;
        }
    }

    private static final List<Subida> SUBIDAS = new ArrayList<>();
    private static final Set<String> APPS = new HashSet<>();
    private static int refs = 1;
    private static boolean iniciado;

    /** Cuántas subidas hay en marcha. */
    public static int enMarcha() {
        return SUBIDAS.size();
    }

    /** Sube esos bytes como un {@code tipo} de esa app. */
    public static void subir(String app, String tipo, byte[] datos, Consumer<String> fin) {
        iniciar();
        if (APPS.add(app)) MovilCliente.alRecibir(app, "subida", b -> respuesta(app, b));
        Subida s = new Subida(app, refs++, datos, fin);
        SUBIDAS.add(s);
        MovilCliente.accion(app, "subir", b -> {
            b.writeUtf(tipo, Subidas.MAX_TIPO);
            b.writeVarInt(s.ref);
            b.writeVarInt(datos.length);
            b.writeVarInt(s.n);
        });
    }

    private static void iniciar() {
        if (iniciado) return;
        iniciado = true;
        ClientTickEvents.END_CLIENT_TICK.register(mc -> tic());
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(() -> {
            List<Subida> todas = new ArrayList<>(SUBIDAS);
            SUBIDAS.clear();
            for (Subida s : todas) s.fin.accept(Subidas.CADUCADA);
        }));
    }

    private static Subida buscar(String app, int ref) {
        for (Subida s : SUBIDAS)
            if (s.ref == ref && s.app.equals(app)) return s;
        return null;
    }

    private static void respuesta(String app, FriendlyByteBuf b) {
        Subida s = buscar(app, b.readVarInt());
        if (s == null) return;
        int estado = b.readVarInt();
        s.ultimo = Util.getMillis();
        if (estado == Subidas.SIGUE) {
            s.empezada = true;
            s.confirmados = Math.max(s.confirmados, b.readVarInt());
        } else {
            SUBIDAS.remove(s);
            s.fin.accept(estado == Subidas.HECHA ? null : b.readUtf(64));
        }
    }

    private static void tic() {
        if (SUBIDAS.isEmpty()) return;
        long ahora = Util.getMillis();
        for (Subida s : new ArrayList<>(SUBIDAS)) {
            if (ahora - s.ultimo > ESPERA_MS) {
                SUBIDAS.remove(s);
                MovilCliente.accion(s.app, "cancelar", b -> b.writeVarInt(s.ref));
                s.fin.accept(Subidas.CADUCADA);
            }
        }
        // un trozo por tic entre todas
        for (Subida s : SUBIDAS) {
            if (!s.empezada || s.siguiente >= s.n || s.siguiente - s.confirmados >= VENTANA) continue;
            int i = s.siguiente++, desde = i * Subidas.TROZO;
            byte[] trozo = java.util.Arrays.copyOfRange(s.datos, desde, Math.min(s.datos.length, desde + Subidas.TROZO));
            MovilCliente.accion(s.app, "trozo", b -> {
                b.writeVarInt(s.ref);
                b.writeVarInt(i);
                b.writeByteArray(trozo);
            });
            break;
        }
    }
}
