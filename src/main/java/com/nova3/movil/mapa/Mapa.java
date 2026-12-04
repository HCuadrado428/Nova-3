package com.nova3.movil.mapa;

import com.nova3.config.Config;
import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.fotos.Hilos;
import com.nova3.movil.red.MovilRed;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;

/**
 * La app Mapa, en el servidor: los puntos guardados de cada jugador y la puerta de la ubicación compartida
 * ({@link Ubicacion}). El mapa de lo explorado no pasa por aquí: lo dibuja y lo guarda cada cliente.
 *
 * <p>Lo que puede pedir un cliente (app {@code mapa}): {@code pedir} sus puntos (llegan por páginas) y sus ubicaciones
 * compartidas, {@code guardar} un punto, {@code borrar} uno suyo, {@code compartir} su ubicación con alguien de su
 * agenda y {@code parar} de compartirla. Todo se valida aquí: nombres, colores, coordenadas dentro del mundo, topes de
 * puntos y de acciones por segundo.
 *
 * <p>Lo que recibe: al entrar, los {@code limites} del servidor, las ubicaciones que comparte ({@code mias}) y las que
 * le comparten ({@code ubicacion}, una por persona). Después, cada cambio: {@code puntos}, {@code punto},
 * {@code borrado}, {@code mias}, {@code ubicacion}, {@code compartida} (para el aviso) y {@code fin}.
 */
public final class Mapa {

    private Mapa() {}

    public static final AppMovil APP = Apps.registrar(new AppMovil("mapa", 9));

    /** Los colores que puede tener un punto (RGB). El cliente manda el número, nunca el color. */
    public static final int[] COLORES = {0xEF4B4B, 0xF5A33C, 0xF5C84C, 0x35D07F, 0x2FC4C4, 0x4EA4F6, 0x8A56C2, 0xE85AAE};
    /** Lo más que mide el nombre de un punto. */
    public static final int MAX_NOMBRE = 24;
    /** Cuántos puntos van en cada paquete. */
    public static final int POR_PAQUETE = 50;
    /** Cuántas acciones del mapa por segundo se le atienden a un jugador. */
    public static final int ACCIONES_POR_SEGUNDO = 6;

    public static final String PUNTOS = "movil.mapa.puntos_por_jugador", SEGUNDOS = "movil.mapa.segundos_ubicacion",
            COMPARTIR = "movil.mapa.compartir_ubicacion";

    /** El reloj de verdad (milisegundos). Solo se cambia en las pruebas. */
    public static LongSupplier reloj = System::currentTimeMillis;

    /** Donde se escribe el archivo, fuera del hilo del servidor. */
    public static Executor disco = Hilos.grupo("Nova3-Mapa-Disco", 1);

    public static void registrar() {
        Config.SERVIDOR.definirEntero(PUNTOS, 50, 1, 500, "Mapa: cuántos puntos guardados puede tener cada jugador.");
        Config.SERVIDOR.definirEntero(SEGUNDOS, 3, 1, 60, "Mapa: cada cuántos segundos se manda la posición de quien comparte su ubicación.");
        Config.SERVIDOR.definirBool(COMPARTIR, true, "Mapa: si los jugadores pueden compartir su ubicación con otros.");

        Movil.alEntrar(APP.id(), Mapa::alEntrar);
        MovilRed.alRecibir(APP.id(), "pedir", (j, b) -> {
            if (dentroDelTope(j)) pedir(j);
        });
        MovilRed.alRecibir(APP.id(), "guardar", (j, b) -> {
            String nombre = b.readUtf(MAX_NOMBRE * 4);
            int color = b.readByte();
            int x = b.readInt(), y = b.readInt(), z = b.readInt();
            String dim = b.readUtf(64);
            if (dentroDelTope(j)) guardar(j, nombre, color, x, y, z, dim);
        });
        MovilRed.alRecibir(APP.id(), "borrar", (j, b) -> {
            long n = b.readVarLong();
            if (dentroDelTope(j)) borrar(j, n);
        });
        MovilRed.alRecibir(APP.id(), "compartir", (j, b) -> {
            UUID a = b.readUUID();
            int minutos = b.readVarInt();
            if (dentroDelTope(j)) Ubicacion.compartir(j, a, minutos);
        });
        MovilRed.alRecibir(APP.id(), "parar", (j, b) -> {
            UUID a = b.readUUID();
            if (dentroDelTope(j)) Ubicacion.parar(j, a);
        });
        Ubicacion.registrar();

        ServerTickEvents.END_SERVER_TICK.register(s -> DatosMapa.volcarSiToca(s, disco));
        ServerLifecycleEvents.SERVER_STOPPING.register(DatosMapa::volcarYa);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            DatosMapa.cerrar();
            Ubicacion.reiniciar();
            reiniciarTopes();
        });
    }

    public static int maxPuntos() {
        return Config.SERVIDOR.entero(PUNTOS);
    }

    public static boolean sePuedeCompartir() {
        return Config.SERVIDOR.bool(COMPARTIR);
    }

    // ------------------------------------------------------------------ topes

    /** Por jugador: en qué segundo del servidor pidió algo por última vez y cuántas cosas lleva en él. */
    private static final Map<UUID, long[]> PEDIDO = new HashMap<>();

    public static void reiniciarTopes() {
        PEDIDO.clear();
    }

    static boolean dentroDelTope(ServerPlayer j) {
        long segundo = j.server.getTickCount() / 20;
        long[] suyo = PEDIDO.computeIfAbsent(j.getUUID(), u -> new long[2]);
        if (suyo[0] != segundo) {
            suyo[0] = segundo;
            suyo[1] = 0;
        }
        return ++suyo[1] <= ACCIONES_POR_SEGUNDO;
    }

    // ------------------------------------------------------------------ el mundo

    /** El mundo de esa dimensión, o null si no existe en este servidor (o el texto no es un nombre válido). */
    public static ServerLevel nivel(MinecraftServer s, String dim) {
        ResourceLocation id = dim == null ? null : ResourceLocation.tryParse(dim);
        return id == null ? null : s.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    /** Si ese sitio está dentro de ese mundo: entre su suelo y su techo de construcción y dentro de su borde. */
    public static boolean dentro(ServerLevel l, int x, int y, int z) {
        return y >= l.getMinBuildHeight() && y < l.getMaxBuildHeight() && l.getWorldBorder().isWithinBounds(new BlockPos(x, y, z));
    }

    // ------------------------------------------------------------------ puntos

    /** Al entrar: los límites (vaciando lo que el cliente tuviera de antes) y las ubicaciones compartidas. Los puntos, al pedirlos. */
    public static void alEntrar(ServerPlayer j) {
        boolean compartir = sePuedeCompartir();
        int max = maxPuntos();
        MovilRed.enviar(j, APP.id(), "limites", b -> {
            b.writeVarInt(max);
            b.writeBoolean(compartir);
        });
        Ubicacion.alEntrar(j);
    }

    /** Manda a ese jugador sus puntos (por paquetes) y lo que comparte. */
    public static void pedir(ServerPlayer j) {
        List<Punto> todos = new ArrayList<>();
        for (DatosMapa.Guardado g : DatosMapa.de(j.server).puntos(j.getUUID()).lista.values()) todos.add(g.punto);
        for (int i = 0; i == 0 || i < todos.size(); i += POR_PAQUETE) {
            boolean primera = i == 0;
            List<Punto> trozo = todos.subList(i, Math.min(todos.size(), i + POR_PAQUETE));
            MovilRed.enviar(j, APP.id(), "puntos", b -> {
                b.writeBoolean(primera);
                b.writeCollection(trozo, (x, p) -> p.escribir(x));
            });
        }
        Ubicacion.enviarMias(j);
    }

    /**
     * Guarda un punto de ese jugador. El nombre se limpia como un mensaje del chat y tiene que quedar algo; el color
     * es uno de {@link #COLORES}; el sitio, dentro de un mundo que exista; y no puede pasarse del tope de puntos.
     *
     * @return el punto, o null si no se ha guardado
     */
    public static Punto guardar(ServerPlayer j, String nombre, int color, int x, int y, int z, String dim) {
        String limpio = Chats.limpiar(nombre);
        if (limpio.isEmpty() || limpio.length() > MAX_NOMBRE) return null;
        if (color < 0 || color >= COLORES.length) return null;
        ServerLevel l = nivel(j.server, dim);
        if (l == null || !dentro(l, x, y, z)) return null;
        DatosMapa d = DatosMapa.de(j.server);
        if (d.puntos(j.getUUID()).lista.size() >= maxPuntos()) return null;
        Punto p = d.nuevoPunto(j.getUUID(), limpio, color, x, y, z, l.dimension().location().toString());
        MovilRed.enviar(j, APP.id(), "punto", p::escribir);
        return p;
    }

    /** Borra un punto de ese jugador (los de otros, ni se ven). @return si existía */
    public static boolean borrar(ServerPlayer j, long n) {
        if (!DatosMapa.de(j.server).borrarPunto(j.getUUID(), n)) return false;
        MovilRed.enviar(j, APP.id(), "borrado", b -> b.writeVarLong(n));
        return true;
    }
}
