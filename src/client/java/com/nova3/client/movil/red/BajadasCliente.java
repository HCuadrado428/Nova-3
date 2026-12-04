package com.nova3.client.movil.red;

import com.nova3.client.movil.MovilCliente;
import com.nova3.movil.red.Bajadas;
import com.nova3.movil.red.Subidas;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.Util;
import net.minecraft.network.FriendlyByteBuf;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * La mitad del cliente de {@link Bajadas}: junta los trozos que manda el servidor y, cuando algo llega entero, se lo da
 * a quien lo espera. Lo que manda el servidor se comprueba igual (tamaños y posiciones), y lo que se quede a medias
 * más de un minuto se tira.
 */
public final class BajadasCliente {

    private BajadasCliente() {}

    /** Lo más grande que se acepta. */
    public static final int MAX = 8 * 1024 * 1024;
    private static final long CADUCA_MS = 60_000L;

    private static final class Parcial {
        final byte[] datos;
        final boolean[] llegado;
        int faltan;
        long ultimo = Util.getMillis();

        Parcial(int total) {
            datos = new byte[total];
            llegado = new boolean[Subidas.trozos(total)];
            faltan = llegado.length;
        }
    }

    private static final Map<String, Parcial> PARCIALES = new HashMap<>();
    private static boolean iniciado;

    /** Lo que se hace con lo que llega entero de esa app (clave y bytes), en el hilo del juego. */
    public static void alRecibir(String app, BiConsumer<String, byte[]> receptor) {
        iniciar();
        MovilCliente.alRecibir(app, "bajada", b -> trozo(app, b, receptor));
    }

    private static void iniciar() {
        if (iniciado) return;
        iniciado = true;
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (PARCIALES.isEmpty()) return;
            long limite = Util.getMillis() - CADUCA_MS;
            PARCIALES.values().removeIf(p -> p.ultimo < limite);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(PARCIALES::clear));
    }

    private static void trozo(String app, FriendlyByteBuf b, BiConsumer<String, byte[]> receptor) {
        String clave = b.readUtf(Bajadas.MAX_CLAVE);
        int total = b.readVarInt(), i = b.readVarInt();
        byte[] trozo = b.readByteArray(Subidas.TROZO);
        if (total <= 0 || total > MAX) return;
        String k = app + "\n" + clave;
        Parcial p = PARCIALES.get(k);
        if (p == null || p.datos.length != total) {
            p = new Parcial(total);
            PARCIALES.put(k, p);
        }
        int n = p.llegado.length;
        if (i < 0 || i >= n) return;
        int esperado = i < n - 1 ? Subidas.TROZO : total - Subidas.TROZO * (n - 1);
        if (trozo.length != esperado) return;
        p.ultimo = Util.getMillis();
        if (!p.llegado[i]) {
            p.llegado[i] = true;
            p.faltan--;
            System.arraycopy(trozo, 0, p.datos, i * Subidas.TROZO, trozo.length);
        }
        if (p.faltan > 0) return;
        PARCIALES.remove(k);
        receptor.accept(clave, p.datos);
    }
}
