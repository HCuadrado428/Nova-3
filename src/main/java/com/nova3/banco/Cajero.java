package com.nova3.banco;

import com.nova3.Nova3;
import com.nova3.config.Config;
import com.nova3.mixin.ListaJugadoresInvoker;
import com.nova3.movil.red.MovilRed;
import com.nova3.registro.Pestanas;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * El cajero automático: el único sitio donde el dinero pasa de esmeraldas a saldo y al revés. No depende del móvil:
 * funciona aunque no se lleve uno.
 *
 * <p>El cliente solo pide («quiero ingresar N en el cajero de ahí»). El servidor comprueba <b>en cada acción</b>, no
 * al abrir la pantalla, que el jugador sigue delante de un cajero que sigue ahí ({@link #delante}), mira su inventario
 * de verdad en ese momento y hace el movimiento entero o no lo hace.
 *
 * <p><b>En creativo no hay cajero</b> (ni ingresar ni retirar): ahí las esmeraldas salen de la nada. Y si el archivo del
 * banco no se pudo leer al arrancar, tampoco, hasta que se reinicie. En los dos casos la pantalla se abre diciéndolo.
 *
 * <p>Quien mueve efectivo queda guardado en disco al acabar ese tic, a la vez que el archivo del banco
 * ({@link Banco#alFinalDelTic}): si el servidor se cae justo después, inventario y saldo cuentan lo mismo.
 *
 * <p>Tiene su propia red, aparte de la del móvil, y su propio tope: {@link #MAX_POR_SEGUNDO} acciones por segundo y
 * jugador; a la primera que pasa se le contesta «más despacio» y las demás se tiran. Los canales: {@link #ACCION} del cliente al servidor ({@code ingresar},
 * {@code ingresar_todo}, {@code retirar}, {@code retirar_todo}, todas con la posición del cajero) y {@link #ESTADO} del
 * servidor al cliente ({@code abrir} la pantalla y el {@code resultado} de cada operación con el saldo que queda).
 */
public final class Cajero {

    private Cajero() {}

    public static final ResourceLocation ACCION = Nova3.id("cajero_accion"), ESTADO = Nova3.id("cajero_estado");

    /** A cuántos bloques del cajero (de los ojos al centro del bloque) se puede usar. */
    public static final double ALCANCE = 5.0D;
    /** Lo máximo que puede ocupar lo que manda un cliente en una acción. */
    private static final int MAX_BYTES = 64;
    private static final String ACTIVO = "banco.cajero.activo";
    private static final Set<String> ACCIONES_QUE_HAY = Set.of("ingresar", "ingresar_todo", "retirar", "retirar_todo");

    /** Cuántas acciones por segundo se le atienden a un jugador en el cajero. */
    public static final int MAX_POR_SEGUNDO = 5;

    /** Cómo se guarda en disco a un jugador que acaba de mover efectivo. Solo se cambia en las pruebas. */
    public static Consumer<ServerPlayer> guardarJugador = j -> ((ListaJugadoresInvoker) j.server.getPlayerList()).nova3Guardar(j);

    /** Por jugador: en qué segundo del servidor hizo su última acción y cuántas lleva en él. */
    private static final Map<UUID, long[]> ACCIONES = new HashMap<>();
    /** Lo que ha llegado de cada jugador en este segundo, contado en el hilo de red: un primer filtro, más ancho. */
    private static final Map<UUID, AtomicInteger> RECIBIDAS = new ConcurrentHashMap<>();
    /** Quién ha movido efectivo en este tic: se le guarda al acabar. */
    private static final Map<UUID, ServerPlayer> POR_GUARDAR = new LinkedHashMap<>();

    /** Pone a cero el tope de acciones por segundo (para las pruebas, que hacen muchas seguidas). */
    public static void reiniciarTopes() {
        ACCIONES.clear();
        RECIBIDAS.clear();
    }

    /** Cuenta una acción más de ese jugador en este segundo. @return cuántas lleva */
    private static int contar(ServerPlayer j) {
        long segundo = j.server.getTickCount() / 20;
        long[] suyo = ACCIONES.computeIfAbsent(j.getUUID(), u -> new long[2]);
        if (suyo[0] != segundo) {
            suyo[0] = segundo;
            suyo[1] = 0;
        }
        return (int) Math.min(Integer.MAX_VALUE, ++suyo[1]);
    }

    /** Guarda en disco a quienes han movido efectivo desde la última vez. Lo llama el banco al acabar cada tic. */
    static void guardarPendientes() {
        if (POR_GUARDAR.isEmpty()) return;
        List<ServerPlayer> quienes = new ArrayList<>(POR_GUARDAR.values());
        POR_GUARDAR.clear();
        for (ServerPlayer j : quienes) {
            // a quien ya ha salido lo ha guardado el juego al salir, con el inventario como quedó
            if (j.hasDisconnected()) continue;
            try {
                guardarJugador.accept(j);
            } catch (RuntimeException e) {
                Nova3.LOG.error("[Banco] No se ha podido guardar a {} después de usar el cajero", j.getGameProfile().getName(), e);
            }
        }
    }

    /**
     * Deja a ese jugador para guardarlo en disco al acabar este tic, a la vez que el archivo del banco: para otros sistemas
     * que cambian su inventario junto con su saldo (la tienda), igual que hace el cajero.
     */
    public static void guardarAlAcabarElTic(ServerPlayer j) {
        POR_GUARDAR.put(j.getUUID(), j);
    }

    static void olvidar(UUID jugador) {
        ACCIONES.remove(jugador);
        RECIBIDAS.remove(jugador);
    }

    static void vaciar() {
        ACCIONES.clear();
        RECIBIDAS.clear();
        POR_GUARDAR.clear();
    }

    public static CajeroBlock BLOQUE;
    public static BlockItem OBJETO;

    /** Por dónde sale lo que se manda a un cliente. Solo se cambia en las pruebas, para ver qué se envía. */
    public static BiConsumer<ServerPlayer, FriendlyByteBuf> salida = (j, buf) -> ServerPlayNetworking.send(j, ESTADO, buf);

    /**
     * Cómo ha acabado una operación del cajero.
     *
     * @param pedido lo que se pidió mover
     * @param hecho  lo que se ha movido de verdad (0 si no se ha hecho nada)
     */
    public record Operacion(Resultado resultado, long pedido, long hecho) {}

    static void registrar() {
        Config.SERVIDOR.definirBool(ACTIVO, true, "Banco: los cajeros automáticos funcionan.");
        BLOQUE = Registry.register(BuiltInRegistries.BLOCK, Nova3.id("cajero"), new CajeroBlock(BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL).strength(3.5F, 1200.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()
                .lightLevel(s -> 6)));
        OBJETO = Registry.register(BuiltInRegistries.ITEM, Nova3.id("cajero"), new BlockItem(BLOQUE, new Item.Properties()));
        ItemGroupEvents.modifyEntriesEvent(Pestanas.PRINCIPAL).register(pestana -> pestana.accept(OBJETO));

        ServerPlayNetworking.registerGlobalReceiver(ACCION, (servidor, jugador, conexion, buf, respuesta) -> {
            // esto corre en el hilo de red: se copia lo que llega y se atiende en el hilo del servidor. Aquí solo se tira
            // lo que pasa muy de largo del tope; el tope de verdad lo lleva despachar, que es quien contesta
            if (RECIBIDAS.computeIfAbsent(jugador.getUUID(), u -> new AtomicInteger()).incrementAndGet() > MAX_POR_SEGUNDO * 4) return;
            if (buf.readableBytes() > MAX_BYTES + MovilRed.MAX_NOMBRE * 4 + 5) return;
            String accion;
            byte[] datos;
            try {
                accion = buf.readUtf(MovilRed.MAX_NOMBRE);
                datos = new byte[buf.readableBytes()];
                buf.readBytes(datos);
            } catch (RuntimeException e) {
                return;
            }
            servidor.execute(() -> despachar(jugador, accion, new FriendlyByteBuf(Unpooled.wrappedBuffer(datos))));
        });
        ServerTickEvents.END_SERVER_TICK.register(servidor -> {
            if (servidor.getTickCount() % 20 == 0) RECIBIDAS.clear();
        });
    }

    /** Si los cajeros están encendidos en la configuración. */
    public static boolean activo() {
        return Config.SERVIDOR.bool(ACTIVO);
    }

    // ------------------------------------------------------------------ la red

    /**
     * Atiende una acción como llega de un cliente. Lo que no se entiende (acción que no existe, datos cortos) se
     * ignora sin tocar nada.
     *
     * @return si era una acción del cajero bien formada (aunque el banco haya dicho que no)
     */
    public static boolean despachar(ServerPlayer jugador, String accion, FriendlyByteBuf datos) {
        if (datos.readableBytes() > MAX_BYTES || jugador.hasDisconnected()) return false;
        if (!ACCIONES_QUE_HAY.contains(accion)) return false;
        // el tope: a la primera que pasa se le dice «más despacio»; a las siguientes ya ni eso
        int van = contar(jugador);
        if (van > MAX_POR_SEGUNDO) {
            if (van == MAX_POR_SEGUNDO + 1) responder(jugador, Resultado.DEPRISA, 0, 0);
            return false;
        }
        try {
            switch (accion) {
                case "ingresar" -> ingresar(jugador, datos.readBlockPos(), datos.readVarLong());
                case "ingresar_todo" -> ingresarTodo(jugador, datos.readBlockPos());
                case "retirar" -> retirar(jugador, datos.readBlockPos(), datos.readVarLong());
                case "retirar_todo" -> retirarTodo(jugador, datos.readBlockPos());
                default -> {
                    return false;
                }
            }
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void enviar(ServerPlayer j, String tipo, Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(tipo, MovilRed.MAX_NOMBRE);
        escribir.accept(buf);
        salida.accept(j, buf);
    }

    /** Dice al cliente cómo ha acabado la operación y cuánto saldo queda; si ha cambiado, se entera también su móvil. */
    private static Operacion responder(ServerPlayer j, Resultado r, long pedido, long hecho) {
        long saldo = Banco.saldo(j.server, j.getUUID());
        enviar(j, "resultado", b -> {
            b.writeVarInt(r.ordinal());
            b.writeVarLong(Math.max(0, pedido));
            b.writeVarLong(hecho);
            b.writeVarLong(saldo);
        });
        if (hecho > 0) {
            Banco.enviarEstado(j);
            // ha cambiado lo que lleva encima: se le guarda al acabar el tic, a la vez que el banco
            POR_GUARDAR.put(j.getUUID(), j);
        }
        return new Operacion(r, pedido, hecho);
    }

    // ------------------------------------------------------------------ las reglas

    /**
     * Si ese jugador puede usar ahora mismo el cajero de esa posición: los cajeros están encendidos, él está vivo y
     * no es espectador, en ese sitio de su mundo hay un cajero (y el trozo está cargado) y lo tiene a su alcance.
     */
    public static boolean delante(ServerPlayer j, BlockPos pos) {
        if (pos == null || !activo() || !j.isAlive() || j.isSpectator() || j.hasDisconnected()) return false;
        if (!j.level().isLoaded(pos) || !(j.level().getBlockState(pos).getBlock() instanceof CajeroBlock)) return false;
        return j.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= ALCANCE * ALCANCE;
    }

    /**
     * Por qué ese jugador no puede mover efectivo ahora mismo aunque esté delante de un cajero, o null si puede: el
     * banco está cerrado (su archivo no se pudo leer al arrancar) o él está en creativo.
     */
    public static Resultado impedimento(ServerPlayer j) {
        if (Banco.cerrado(j.server)) return Resultado.CERRADO;
        if (j.isCreative()) return Resultado.CREATIVO;
        return null;
    }

    /** El jugador ha usado el bloque: se le abre la pantalla con su saldo y, si no va a poder usarlo, el motivo. */
    public static void abrir(ServerPlayer j, BlockPos pos) {
        if (!delante(j, pos)) return;
        long saldo = Banco.saldo(j.server, j.getUUID());
        Resultado no = impedimento(j);
        enviar(j, "abrir", b -> {
            b.writeBlockPos(pos);
            b.writeVarLong(saldo);
            // 0: todo en orden; si no, el motivo (su número de orden más uno)
            b.writeVarInt(no == null ? 0 : no.ordinal() + 1);
        });
    }

    /** Ingresa {@code n} de lo que lleva en el inventario: se le quita exactamente eso y se suma a su saldo, o nada. */
    public static Operacion ingresar(ServerPlayer j, BlockPos pos, long n) {
        if (!delante(j, pos)) return responder(j, Resultado.LEJOS, n, 0);
        Resultado no = impedimento(j);
        if (no != null) return responder(j, no, n, 0);
        if (n <= 0) return responder(j, Resultado.IMPORTE, n, 0);
        if (n > Dinero.enInventario(j)) return responder(j, Resultado.SIN_EFECTIVO, n, 0);
        DatosBanco d = DatosBanco.de(j.server);
        DatosBanco.Cuenta c = d.cuenta(j.getUUID());
        if (n > Banco.SALDO_MAXIMO - c.saldo) return responder(j, Resultado.LLENO, n, 0);
        if (!Dinero.cobrar(j, n)) return responder(j, Resultado.SIN_HUECO, n, 0);
        c.saldo += n;
        d.anotar(c, Movimiento.INGRESO, null, "", n, "", Banco.tope());
        d.cambiado();
        Banco.apuntar(j.getGameProfile().getName() + " ingresa " + n + " en el cajero de " + lugar(j, pos) + " (saldo " + c.saldo + ")");
        return responder(j, Resultado.HECHO, n, n);
    }

    /** Ingresa todo el dinero que lleva encima (o lo que quepa en la cuenta). */
    public static Operacion ingresarTodo(ServerPlayer j, BlockPos pos) {
        if (!delante(j, pos)) return responder(j, Resultado.LEJOS, 0, 0);
        Resultado no = impedimento(j);
        if (no != null) return responder(j, no, 0, 0);
        long hay = Dinero.enInventario(j);
        if (hay <= 0) return responder(j, Resultado.SIN_EFECTIVO, 0, 0);
        long cabe = Banco.SALDO_MAXIMO - Banco.saldo(j.server, j.getUUID());
        if (cabe <= 0) return responder(j, Resultado.LLENO, hay, 0);
        return ingresar(j, pos, Math.min(hay, cabe));
    }

    /**
     * Retira {@code n} del saldo en bloques y esmeraldas, con los menos objetos posibles. Si no cabe todo en el
     * inventario, se da lo que cabe y el resto se queda en el saldo: nada va al suelo.
     */
    public static Operacion retirar(ServerPlayer j, BlockPos pos, long n) {
        if (!delante(j, pos)) return responder(j, Resultado.LEJOS, n, 0);
        Resultado no = impedimento(j);
        if (no != null) return responder(j, no, n, 0);
        if (n <= 0) return responder(j, Resultado.IMPORTE, n, 0);
        DatosBanco d = DatosBanco.de(j.server);
        DatosBanco.Cuenta c = d.cuenta(j.getUUID());
        if (n > c.saldo) return responder(j, Resultado.SIN_SALDO, n, 0);
        long dado = Dinero.dar(j, n);
        if (dado <= 0) return responder(j, Resultado.SIN_HUECO, n, 0);
        c.saldo -= dado;
        d.anotar(c, Movimiento.RETIRADA, null, "", -dado, "", Banco.tope());
        d.cambiado();
        Banco.apuntar(j.getGameProfile().getName() + " retira " + dado + (dado < n ? " de " + n + " pedidos" : "") + " en el cajero de "
                + lugar(j, pos) + " (saldo " + c.saldo + ")");
        return responder(j, dado == n ? Resultado.HECHO : Resultado.PARCIAL, n, dado);
    }

    /** Retira todo el saldo (o lo que quepa en el inventario). */
    public static Operacion retirarTodo(ServerPlayer j, BlockPos pos) {
        if (!delante(j, pos)) return responder(j, Resultado.LEJOS, 0, 0);
        Resultado no = impedimento(j);
        if (no != null) return responder(j, no, 0, 0);
        long saldo = Banco.saldo(j.server, j.getUUID());
        if (saldo <= 0) return responder(j, Resultado.SIN_SALDO, 0, 0);
        return retirar(j, pos, saldo);
    }

    private static String lugar(ServerPlayer j, BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ() + " (" + j.level().dimension().location() + ")";
    }
}
