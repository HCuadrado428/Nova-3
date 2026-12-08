package com.nova3.tienda;

import com.nova3.Nova3;
import com.nova3.admin.Creativo;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Rangos;
import com.nova3.admin.Seccion;
import com.nova3.admin.Secciones;
import com.nova3.admin.moderar.Moderacion;
import com.nova3.banco.Banco;
import com.nova3.banco.Cajero;
import com.nova3.banco.DatosBanco;
import com.nova3.config.Config;
import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import com.nova3.movil.Movil;
import com.nova3.movil.red.MovilRed;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.GameMasterBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * La tienda del servidor: los admins ponen cosas a la venta desde el panel (sección «Tienda»: precio, lote, stock, tope
 * por jugador y día, categoría, visible, y una comisión global) y los jugadores las compran desde el móvil (app
 * «Tienda») pagando con el banco.
 *
 * <p><b>El servidor decide todo, en su hilo y en el momento de comprar</b> ({@link #comprar}): que el producto siga a la
 * venta con el precio y la comisión que vio el jugador, la cantidad, el stock, el tope del día y el saldo. Se cobra con
 * {@link Banco#mover} y, solo si se ha cobrado, baja el stock y se entrega una <b>copia</b> del producto: al inventario y,
 * lo que no quepa, a «Pendientes» (nunca al suelo). Dos compras a la vez por la última unidad no pueden salir las dos:
 * van una detrás de otra en el mismo hilo. El mismo paquete repetido (mismo número de pedido) no cobra dos veces.
 *
 * <p><b>Un cuelgue no duplica.</b> Tras cobrar y entregar, en ese mismo momento se escriben al disco el banco y la
 * tienda (por ese orden) y el jugador queda para guardarse al acabar el tic ({@link Cajero#guardarAlAcabarElTic}). Si
 * el servidor se cae entre medias, como mucho se pierde la compra entera; nunca queda el objeto sin cobrar. Igual al
 * recoger pendientes: primero la tienda (sin esos pendientes) y luego el jugador.
 *
 * <p>Las reglas del móvil siguen: sin móvil o con el móvil retenido no se compra; silenciado o en vanish, sí.
 */
public final class Tienda {

    private Tienda() {}

    public static final String ID = "tienda";
    public static final AppMovil APP = Apps.registrar(new AppMovil(ID, 12));
    public static final Seccion SECCION = Secciones.registrar(new Seccion(ID, 55, false));

    // las opciones de la configuración
    public static final String ACTIVA = "tienda.activa", MAX_PRODUCTOS = "tienda.max_productos", MAX_POR_COMPRA = "tienda.max_por_compra",
            HISTORIAL = "tienda.historial_max", PRECIO_MAX = "tienda.precio_maximo";

    /** Lo que se cobra de comisión, como mucho (%). */
    public static final int COMISION_MAX = 50;
    /** Lo más que miden una categoría y cuántas distintas se le mandan al móvil. */
    public static final int MAX_CATEGORIA = 16, MAX_CATEGORIAS = 24;
    /** Lo más que puede haber de stock y de tope por jugador y día. */
    public static final int MAX_STOCK = 1_000_000, MAX_TOPE_DIA = 10_000;
    /** Cuántos productos van en cada página del móvil y del panel, y cuántas ventas. */
    public static final int POR_PAGINA = 20, POR_PAGINA_PANEL = 40, VENTAS_POR_PAGINA = 20;
    /** Cuántas pilas puede tener un jugador en «Pendientes»: con más, no compra hasta que recoja. */
    public static final int MAX_PENDIENTES = 256;
    /** Cuántas pilas de pendientes se le enseñan de una vez. */
    public static final int PENDIENTES_A_LA_VISTA = 54;
    /** Cuántas compras por segundo se le atienden a un jugador. */
    public static final int COMPRAS_POR_SEGUNDO = 4;
    /** De cuántos números de pedido se acuerda el servidor por jugador (para no cobrar dos veces el mismo paquete). */
    public static final int PEDIDOS_RECORDADOS = 64;
    /** Quién sale como autor del cobro en el registro del banco. */
    public static final String AUTOR = "Tienda";

    /** Por dónde sale cada línea del registro del servidor. Solo se cambia en las pruebas. */
    public static Consumer<String> registro = linea -> Nova3.LOG.info(linea);
    /** El día de hoy (días desde 1970, hora del servidor), para el tope por jugador y día. Solo se cambia en las pruebas. */
    public static LongSupplier hoy = () -> LocalDate.now().toEpochDay();
    /** La hora de verdad (ms). Solo se cambia en las pruebas. */
    public static LongSupplier ahora = System::currentTimeMillis;

    /** Objetos que no se venden nunca, tengan los datos que tengan: los de admin. */
    private static final Set<Item> PROHIBIDOS = Set.of(Items.BARRIER, Items.STRUCTURE_VOID, Items.LIGHT, Items.DEBUG_STICK, Items.KNOWLEDGE_BOOK,
            Items.SPAWNER, Items.COMMAND_BLOCK_MINECART, Items.BEDROCK, Items.END_PORTAL_FRAME, Items.REINFORCED_DEEPSLATE, Items.PETRIFIED_OAK_SLAB);

    /** Por jugador: los últimos números de pedido y cómo acabaron. */
    private static final Map<UUID, LinkedHashMap<Long, ResultadoCompra>> PEDIDOS = new HashMap<>();
    /** Por jugador: en qué segundo del servidor hizo su última compra y cuántas lleva en él. */
    private static final Map<UUID, long[]> COMPRAS = new HashMap<>();

    public static void registrar() {
        Config.SERVIDOR.definirBool(ACTIVA, true, "Tienda: la tienda del servidor está abierta (comprar desde el móvil y gestionarla desde el panel).");
        Config.SERVIDOR.definirEntero(MAX_PRODUCTOS, 200, 1, 5000, "Tienda: cuántos productos puede haber a la venta a la vez.");
        Config.SERVIDOR.definirEntero(MAX_POR_COMPRA, 64, 1, 2304, "Tienda: cuántas unidades se pueden comprar de una vez.");
        Config.SERVIDOR.definirEntero(HISTORIAL, 2000, 50, 100000, "Tienda: cuántas ventas se guardan en el historial. Al pasar de ahí se borran las más viejas.");
        Config.SERVIDOR.definirEntero(PRECIO_MAX, 1_000_000, 1, 1_000_000_000, "Tienda: lo más que puede costar una unidad de un producto.");

        String a = APP.id();
        Movil.alEntrar(a, Tienda::enviarEstado);
        MovilRed.alRecibir(a, "estado", (j, b) -> enviarEstado(j));
        MovilRed.alRecibir(a, "pedir", (j, b) -> enviarCatalogo(j, b.readUtf(MAX_CATEGORIA * 4), b.readVarLong()));
        MovilRed.alRecibir(a, "comprar", (j, b) -> {
            long id = b.readVarLong();
            int unidades = b.readVarInt();
            long precio = b.readVarLong();
            int comision = b.readVarInt();
            long pedido = b.readLong();
            ResultadoCompra r = comprar(j, id, unidades, precio, comision, pedido);
            responderCompra(j, pedido, r, id);
        });
        MovilRed.alRecibir(a, "pedir_pendientes", (j, b) -> enviarPendientes(j));
        MovilRed.alRecibir(a, "recoger", (j, b) -> {
            int movidas = recoger(j);
            MovilRed.enviar(j, a, "recogido", x -> {
                x.writeVarInt(movidas);
                x.writeVarInt(DatosTienda.de(j.server).cuantosPendientes(j.getUUID()));
            });
            enviarPendientes(j);
            enviarEstado(j);
        });
        MovilRed.alRecibir(a, "pedir_compras", (j, b) -> enviarCompras(j, b.readLong()));

        String s = SECCION.id();
        PanelRed.alRecibir(s, "pedir_lista", (j, b) -> enviarLista(j, b.readVarLong()));
        PanelRed.alRecibir(s, "pedir_ventas", (j, b) -> enviarVentas(j, b.readLong()));
        PanelRed.alRecibir(s, "anadir", (j, b) -> {
            Datos d = Datos.leer(b);
            contestar(j, anadir(j, d.precio, d.lote, d.stock, d.tope, d.categoria, d.visible));
        });
        PanelRed.alRecibir(s, "editar", (j, b) -> {
            long id = b.readVarLong();
            Datos d = Datos.leer(b);
            contestar(j, editar(j, id, d.precio, d.lote, d.stock, d.tope, d.categoria, d.visible));
        });
        PanelRed.alRecibir(s, "reponer", (j, b) -> {
            long id = b.readVarLong();
            contestar(j, reponer(j, id, b.readVarInt()));
        });
        PanelRed.alRecibir(s, "quitar", (j, b) -> contestar(j, quitar(j, b.readVarLong())));
        PanelRed.alRecibir(s, "comision", (j, b) -> contestar(j, ponerComision(j, b.readVarInt())));

        ServerLifecycleEvents.SERVER_STARTED.register(DatosTienda::de);
        ServerLifecycleEvents.SERVER_STOPPING.register(DatosTienda::volcarYa);
        ServerLifecycleEvents.SERVER_STOPPED.register(sv -> {
            DatosTienda.cerrar();
            PEDIDOS.clear();
            COMPRAS.clear();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((conexion, sv) -> {
            UUID id = conexion.player.getUUID();
            Runnable alSalir = () -> {
                PEDIDOS.remove(id);
                COMPRAS.remove(id);
            };
            if (sv.isSameThread()) alSalir.run();
            else sv.execute(alSalir);
        });
        ServerTickEvents.END_SERVER_TICK.register(sv -> DatosTienda.volcarSiToca(sv, Moderacion.disco));
    }

    /** Lo que trae del panel un producto nuevo o editado. */
    private record Datos(long precio, int lote, int stock, int tope, String categoria, boolean visible) {
        static Datos leer(FriendlyByteBuf b) {
            return new Datos(b.readVarLong(), b.readVarInt(), b.readInt(), b.readVarInt(), b.readUtf(MAX_CATEGORIA * 4), b.readBoolean());
        }
    }

    // ------------------------------------------------------------------ piezas

    /** Si la tienda está abierta: encendida y con sus datos y los del banco leídos bien. */
    public static boolean abierta(MinecraftServer s) {
        return Config.SERVIDOR.bool(ACTIVA) && !DatosTienda.roto(s) && !Banco.cerrado(s);
    }

    public static int maxPorCompra() {
        return Config.SERVIDOR.entero(MAX_POR_COMPRA);
    }

    /** La comisión de un importe: el tanto por ciento, redondeado hacia arriba (con un 5 %, 10 pagan 1). */
    public static long comision(long subtotal, int pct) {
        return pct <= 0 ? 0 : (subtotal * pct + 99) / 100;
    }

    /** Cómo se llama una pila para el registro: su nombre puesto a mano o el del objeto. */
    public static String nombre(ItemStack pila) {
        return pila.getHoverName().getString();
    }

    /**
     * Si esa pila se puede poner a la venta: no está vacía, no es un objeto de admin (bloques de comandos, barreras, huevos
     * de criaturas, generadores...) y sus datos son inocuos ({@link Creativo#datosInocuos}): nombre, descripción, daño,
     * encantamientos que existen y en su nivel, pociones normales (no las de admin)... y ningún contenedor con algo dentro.
     */
    public static boolean vendible(ItemStack pila) {
        if (pila == null || pila.isEmpty()) return false;
        Item o = pila.getItem();
        if (PROHIBIDOS.contains(o) || o instanceof GameMasterBlockItem || o instanceof SpawnEggItem) return false;
        return Creativo.datosInocuos(pila);
    }

    private static void apuntar(String que) {
        registro.accept("[Tienda] " + que);
    }

    // ------------------------------------------------------------------ comprar

    /**
     * Una compra, con todas sus reglas. Si el mismo pedido (distinto de 0) ya se atendió, no se hace nada y se devuelve
     * cómo acabó.
     *
     * @param precioVisto   el precio por unidad que vio el jugador: si ha cambiado, no se compra ({@link ResultadoCompra#CAMBIADO})
     * @param comisionVista la comisión que vio el jugador, igual
     * @param pedido        un número que pone el móvil a cada compra que confirma
     */
    public static ResultadoCompra comprar(ServerPlayer j, long id, int unidades, long precioVisto, int comisionVista, long pedido) {
        LinkedHashMap<Long, ResultadoCompra> suyos = PEDIDOS.computeIfAbsent(j.getUUID(), u -> new LinkedHashMap<>());
        if (pedido != 0 && suyos.containsKey(pedido)) {
            apuntar(j.getGameProfile().getName() + " repite el pedido " + pedido + ": no se cobra otra vez");
            return suyos.get(pedido);
        }
        ResultadoCompra r = hacerCompra(j, id, unidades, precioVisto, comisionVista, pedido);
        if (pedido != 0 && r != ResultadoCompra.DEPRISA) {
            suyos.put(pedido, r);
            while (suyos.size() > PEDIDOS_RECORDADOS) suyos.remove(suyos.keySet().iterator().next());
        }
        return r;
    }

    private static ResultadoCompra hacerCompra(ServerPlayer j, long id, int unidades, long precioVisto, int comisionVista, long pedido) {
        MinecraftServer s = j.server;
        if (!abierta(s)) return ResultadoCompra.CERRADA;
        if (j.hasDisconnected() || !Movil.tieneMovil(j) || MovilRed.retenido.test(j)) return ResultadoCompra.SIN_MOVIL;
        if (!dentroDelTope(j)) return ResultadoCompra.DEPRISA;
        DatosTienda d = DatosTienda.de(s);
        Producto p = d.producto(id);
        if (p == null || !p.visible) return ResultadoCompra.NO_HAY;
        if (p.precio != precioVisto || d.comision() != comisionVista) return ResultadoCompra.CAMBIADO;
        if (unidades <= 0 || unidades > maxPorCompra() || unidades % p.lote != 0) return ResultadoCompra.CANTIDAD;
        if (!p.sinLimite() && unidades > p.stock) return ResultadoCompra.SIN_STOCK;
        long dia = hoy.getAsLong();
        if (p.topeDia > 0 && (long) d.compradoHoy(j.getUUID(), id, dia) + unidades > p.topeDia) return ResultadoCompra.TOPE_DIA;
        long subtotal = p.precio * unidades, comision = comision(subtotal, d.comision()), total = subtotal + comision;
        if (total > Banco.saldo(s, j.getUUID())) return ResultadoCompra.SIN_SALDO;
        List<ItemStack> pilas = pilas(p.objeto, unidades);
        // lo que no quepa irá a pendientes: con demasiados ya, primero que recoja (se mira antes de cobrar nada)
        if (d.cuantosPendientes(j.getUUID()) + pilas.size() > MAX_PENDIENTES) return ResultadoCompra.LLENO;

        // se cobra; si el banco dice que no, no se ha tocado nada
        if (!Banco.mover(s, j.getUUID(), -total, "Tienda: " + unidades + " " + p.nombre(), AUTOR)) return ResultadoCompra.SIN_SALDO;
        // a partir de aquí nada puede fallar: el stock, el tope, lo recaudado, la entrega y el historial, todo junto
        if (!p.sinLimite()) p.stock -= unidades;
        d.sumarHoy(j.getUUID(), id, dia, unidades);
        d.recaudar(comision);
        int aPendientes = 0;
        for (ItemStack pila : pilas) {
            meter(j.getInventory(), pila);
            if (!pila.isEmpty()) {
                d.pendientes(j.getUUID()).add(pila.copy());
                aPendientes += pila.getCount();
            }
        }
        d.anotar(ahora.getAsLong(), j.getUUID(), j.getGameProfile().getName(), p, unidades, total, comision, pedido, Config.SERVIDOR.entero(HISTORIAL));
        d.cambiado();
        guardarYa(j);
        apuntar(j.getGameProfile().getName() + " compra " + unidades + " de #" + p.id + " " + p.nombre() + " por " + total
                + (comision > 0 ? " (" + comision + " de comisión)" : "") + (p.sinLimite() ? "" : ", quedan " + p.stock)
                + (aPendientes > 0 ? "; " + aPendientes + " a pendientes" : ""));
        return aPendientes > 0 ? ResultadoCompra.PENDIENTES : ResultadoCompra.HECHO;
    }

    /**
     * Al disco ahora mismo: el banco y luego la tienda; el jugador, al acabar el tic. Así, si el servidor se cae entre
     * medias, puede perderse lo recién entregado, pero nunca queda entregado sin cobrar ni recogido dos veces.
     */
    private static void guardarYa(ServerPlayer j) {
        DatosBanco.volcar(j.server);
        DatosTienda.volcarYa(j.server);
        Cajero.guardarAlAcabarElTic(j);
    }

    /** Copias del producto que suman esas unidades, en pilas que no pasan de su tamaño máximo. */
    static List<ItemStack> pilas(ItemStack producto, int unidades) {
        List<ItemStack> l = new ArrayList<>();
        int max = Math.max(1, producto.getMaxStackSize());
        for (int quedan = unidades; quedan > 0; quedan -= max) l.add(producto.copyWithCount(Math.min(max, quedan)));
        return l;
    }

    private static boolean dentroDelTope(ServerPlayer j) {
        long segundo = j.server.getTickCount() / 20;
        long[] suyo = COMPRAS.computeIfAbsent(j.getUUID(), u -> new long[2]);
        if (suyo[0] != segundo) {
            suyo[0] = segundo;
            suyo[1] = 0;
        }
        return ++suyo[1] <= COMPRAS_POR_SEGUNDO;
    }

    /** Pone a cero el tope de compras por segundo y olvida los pedidos (para las pruebas). */
    public static void reiniciarTopes() {
        COMPRAS.clear();
        PEDIDOS.clear();
    }

    /**
     * Mete esa pila en el inventario principal (las 36 casillas): primero junto a las que sean iguales, luego en huecos.
     * Lo que no cabe se queda en la pila. A propósito no usa {@code Inventory.add}, que en creativo hace desaparecer lo
     * que no cabe.
     */
    static void meter(Inventory inv, ItemStack pila) {
        int max = Math.min(pila.getMaxStackSize(), inv.getMaxStackSize());
        for (int i = 0; i < inv.items.size() && !pila.isEmpty(); i++) {
            ItemStack hay = inv.items.get(i);
            if (hay.isEmpty() || !ItemStack.isSameItemSameTags(hay, pila) || hay.getCount() >= max) continue;
            int pasa = Math.min(pila.getCount(), max - hay.getCount());
            hay.grow(pasa);
            pila.shrink(pasa);
        }
        for (int i = 0; i < inv.items.size() && !pila.isEmpty(); i++) {
            if (!inv.items.get(i).isEmpty()) continue;
            int pasa = Math.min(pila.getCount(), max);
            inv.items.set(i, pila.copyWithCount(pasa));
            pila.shrink(pasa);
        }
        inv.setChanged();
    }

    /**
     * Mete en el inventario lo que tenga pendiente ese jugador, lo que quepa. Lo que no cabe sigue pendiente.
     *
     * @return cuántas unidades se han movido
     */
    public static int recoger(ServerPlayer j) {
        MinecraftServer s = j.server;
        if (!abierta(s) || j.hasDisconnected() || !Movil.tieneMovil(j) || MovilRed.retenido.test(j)) return 0;
        DatosTienda d = DatosTienda.de(s);
        if (d.cuantosPendientes(j.getUUID()) == 0) return 0;
        List<ItemStack> l = d.pendientes(j.getUUID());
        int movidas = 0;
        for (ItemStack pila : l) {
            int antes = pila.getCount();
            meter(j.getInventory(), pila);
            movidas += antes - pila.getCount();
        }
        l.removeIf(ItemStack::isEmpty);
        if (movidas == 0) return 0;
        d.cambiado();
        // primero la tienda sin esos pendientes, luego el jugador: nunca los dos a la vez con lo mismo
        DatosTienda.volcarYa(s);
        Cajero.guardarAlAcabarElTic(j);
        apuntar(j.getGameProfile().getName() + " recoge " + movidas + " unidades de pendientes (le quedan " + l.size() + " pilas)");
        return movidas;
    }

    // ------------------------------------------------------------------ lo que se manda al móvil

    /** Su saldo, la comisión, cuántas pilas tiene pendientes y el máximo por compra. */
    public static void enviarEstado(ServerPlayer j) {
        DatosTienda d = DatosTienda.de(j.server);
        long saldo = Banco.saldo(j.server, j.getUUID());
        int pendientes = d.cuantosPendientes(j.getUUID());
        boolean abierta = abierta(j.server);
        MovilRed.enviar(j, APP.id(), "estado", b -> {
            b.writeBoolean(abierta);
            b.writeVarLong(saldo);
            b.writeVarInt(d.comision());
            b.writeVarInt(pendientes);
            b.writeVarInt(maxPorCompra());
        });
    }

    private static void escribirLinea(FriendlyByteBuf b, Producto p, UUID quien, DatosTienda d) {
        p.escribir(b);
        b.writeVarInt(p.topeDia <= 0 ? -1 : Math.max(0, p.topeDia - d.compradoHoy(quien, p.id, hoy.getAsLong())));
    }

    /** Una página de lo que está a la venta, de esa categoría ({@code ""}: todas), con número mayor que {@code desde}. */
    public static void enviarCatalogo(ServerPlayer j, String categoria, long desde) {
        DatosTienda d = DatosTienda.de(j.server);
        TreeSet<String> categorias = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Producto p : d.productos())
            if (p.visible && !p.categoria.isEmpty() && categorias.size() < MAX_CATEGORIAS) categorias.add(p.categoria);
        java.util.function.Predicate<Producto> cuales = p -> p.visible && (categoria.isEmpty() || p.categoria.equalsIgnoreCase(categoria));
        List<Producto> pagina = abierta(j.server) ? d.pagina(cuales, desde, POR_PAGINA) : List.of();
        boolean hayMas = !pagina.isEmpty() && d.hayDespues(cuales, pagina.get(pagina.size() - 1).id);
        MovilRed.enviar(j, APP.id(), "catalogo", b -> {
            b.writeCollection(new ArrayList<>(categorias), FriendlyByteBuf::writeUtf);
            b.writeUtf(categoria);
            b.writeBoolean(desde <= 0);
            b.writeBoolean(hayMas);
            b.writeCollection(pagina, (x, p) -> escribirLinea(x, p, j.getUUID(), d));
        });
    }

    private static void responderCompra(ServerPlayer j, long pedido, ResultadoCompra r, long id) {
        DatosTienda d = DatosTienda.de(j.server);
        List<Venta> mias = r.bien() ? d.ventas(v -> v.comprador().equals(j.getUUID()), Long.MAX_VALUE, 1) : List.of();
        Venta ultima = mias.isEmpty() ? null : mias.get(0);
        MovilRed.enviar(j, APP.id(), "resultado", b -> {
            b.writeLong(pedido);
            b.writeVarInt(r.ordinal());
            b.writeVarInt(ultima == null ? 0 : ultima.unidades());
            b.writeVarLong(ultima == null ? 0 : ultima.total());
        });
        // la línea del producto al día (stock, tope, precio), o que ya no está
        Producto p = d.producto(id);
        MovilRed.enviar(j, APP.id(), "producto", b -> {
            b.writeVarLong(id);
            b.writeBoolean(p != null && p.visible);
            if (p != null && p.visible) escribirLinea(b, p, j.getUUID(), d);
        });
        enviarEstado(j);
    }

    public static void enviarPendientes(ServerPlayer j) {
        DatosTienda d = DatosTienda.de(j.server);
        List<ItemStack> todos = d.cuantosPendientes(j.getUUID()) == 0 ? List.of() : d.pendientes(j.getUUID());
        List<ItemStack> vista = todos.subList(0, Math.min(todos.size(), PENDIENTES_A_LA_VISTA));
        MovilRed.enviar(j, APP.id(), "pendientes", b -> {
            b.writeVarInt(todos.size());
            b.writeCollection(vista, FriendlyByteBuf::writeItem);
        });
    }

    /** Una página de mis compras: las anteriores al número {@code antesDe}. */
    public static void enviarCompras(ServerPlayer j, long antesDe) {
        DatosTienda d = DatosTienda.de(j.server);
        java.util.function.Predicate<Venta> mias = v -> v.comprador().equals(j.getUUID());
        List<Venta> l = d.ventas(mias, antesDe, VENTAS_POR_PAGINA);
        boolean hayMas = !l.isEmpty() && d.hayAntes(mias, l.get(l.size() - 1).n());
        MovilRed.enviar(j, APP.id(), "compras", b -> {
            b.writeBoolean(antesDe == Long.MAX_VALUE);
            b.writeBoolean(hayMas);
            b.writeCollection(l, (x, v) -> v.escribir(x, false));
        });
    }

    // ------------------------------------------------------------------ el panel

    /** Si ese jugador puede tocar la tienda ahora mismo: tiene la sección (op, o su rango la da) y está abierta. */
    private static boolean puede(ServerPlayer j) {
        return Panel.puede(j, SECCION.id()) && abierta(j.server);
    }

    /** El motivo por el que no valen esos datos (una clave de idioma), o null si valen. */
    private static String malos(long precio, int lote, int stock, int tope, String categoria) {
        if (precio < 1 || precio > Config.SERVIDOR.entero(PRECIO_MAX)) return "precio";
        if (lote < 1 || lote > maxPorCompra()) return "lote";
        if (stock < Producto.SIN_LIMITE || stock > MAX_STOCK) return "stock";
        if (tope < 0 || tope > MAX_TOPE_DIA || (tope > 0 && tope < lote)) return "tope";
        if (Rangos.limpiar(categoria, MAX_CATEGORIA, true) == null) return "categoria";
        return null;
    }

    private static String describir(Producto p) {
        return "#" + p.id + " " + p.nombre() + ": " + p.precio + " c/u, lote " + p.lote + ", stock " + (p.sinLimite() ? "sin límite" : p.stock)
                + ", tope " + (p.topeDia > 0 ? p.topeDia + "/día" : "no") + (p.categoria.isEmpty() ? "" : ", «" + p.categoria + "»")
                + (p.visible ? "" : ", oculto");
    }

    /** Lo deja en el registro de moderación, con su autor (y en el del servidor). */
    private static void moderacion(ServerPlayer j, String tipo, String detalle) {
        Moderacion.apuntar(j.server, j, tipo, null, detalle.length() > 200 ? detalle.substring(0, 200) : detalle);
    }

    /**
     * Pone a la venta lo que ese admin lleva en la mano principal (una copia, con sus datos).
     *
     * @return null si se ha hecho, o el motivo (el final de la clave {@code panel.nova3.tienda.error.<motivo>})
     */
    public static String anadir(ServerPlayer j, long precio, int lote, int stock, int tope, String categoria, boolean visible) {
        if (!puede(j)) return "permiso";
        String mal = malos(precio, lote, stock, tope, categoria);
        if (mal != null) return mal;
        ItemStack mano = j.getMainHandItem();
        if (mano.isEmpty()) return "mano";
        if (!vendible(mano)) return "objeto";
        DatosTienda d = DatosTienda.de(j.server);
        if (d.cuantosProductos() >= Config.SERVIDOR.entero(MAX_PRODUCTOS)) return "lleno";
        Producto p = d.nuevo(mano, precio, lote, stock, tope, Rangos.limpiar(categoria, MAX_CATEGORIA, true), visible, ahora.getAsLong(),
                j.getGameProfile().getName());
        moderacion(j, "tienda_anadir", describir(p));
        return null;
    }

    /** Cambia todo lo de un producto menos el objeto. @return null si se ha hecho, o el motivo */
    public static String editar(ServerPlayer j, long id, long precio, int lote, int stock, int tope, String categoria, boolean visible) {
        if (!puede(j)) return "permiso";
        String mal = malos(precio, lote, stock, tope, categoria);
        if (mal != null) return mal;
        DatosTienda d = DatosTienda.de(j.server);
        Producto p = d.producto(id);
        if (p == null) return "no_hay";
        String antes = describir(p);
        p.precio = precio;
        p.lote = lote;
        p.stock = stock;
        p.topeDia = tope;
        p.categoria = Rangos.limpiar(categoria, MAX_CATEGORIA, true);
        p.visible = visible;
        d.cambiado();
        moderacion(j, "tienda_editar", antes + " → " + describir(p).substring(describir(p).indexOf(':') + 2));
        return null;
    }

    /** Suma unidades al stock de un producto con límite. @return null si se ha hecho, o el motivo */
    public static String reponer(ServerPlayer j, long id, int cuantas) {
        if (!puede(j)) return "permiso";
        DatosTienda d = DatosTienda.de(j.server);
        Producto p = d.producto(id);
        if (p == null) return "no_hay";
        if (p.sinLimite()) return "sin_limite";
        if (cuantas < 1 || cuantas > MAX_STOCK - p.stock) return "stock";
        p.stock += cuantas;
        d.cambiado();
        moderacion(j, "tienda_reponer", "#" + p.id + " " + p.nombre() + ": +" + cuantas + " (quedan " + p.stock + ")");
        return null;
    }

    /** Quita un producto de la venta. Lo que ya está en pendientes de alguien sigue ahí. @return null si se ha hecho, o el motivo */
    public static String quitar(ServerPlayer j, long id) {
        if (!puede(j)) return "permiso";
        DatosTienda d = DatosTienda.de(j.server);
        Producto p = d.producto(id);
        if (p == null || !d.quitar(id)) return "no_hay";
        moderacion(j, "tienda_quitar", describir(p));
        return null;
    }

    /** Pone la comisión global. @return null si se ha hecho, o el motivo */
    public static String ponerComision(ServerPlayer j, int pct) {
        if (!puede(j)) return "permiso";
        if (pct < 0 || pct > COMISION_MAX) return "comision";
        DatosTienda d = DatosTienda.de(j.server);
        int antes = d.comision();
        if (antes == pct) return null;
        d.comision(pct);
        moderacion(j, "tienda_comision", antes + " % → " + pct + " %");
        return null;
    }

    private static void contestar(ServerPlayer j, String motivo) {
        PanelRed.enviar(j, SECCION.id(), "aviso", b -> b.writeUtf(motivo == null ? "" : motivo));
        enviarLista(j, 0);
    }

    /** Una página de productos (todos, también los ocultos) con número mayor que {@code desde}, y el resumen. */
    public static void enviarLista(ServerPlayer j, long desde) {
        DatosTienda d = DatosTienda.de(j.server);
        List<Producto> pagina = d.pagina(p -> true, desde, POR_PAGINA_PANEL);
        boolean hayMas = !pagina.isEmpty() && d.hayDespues(p -> true, pagina.get(pagina.size() - 1).id);
        boolean abierta = abierta(j.server);
        PanelRed.enviar(j, SECCION.id(), "lista", b -> {
            b.writeBoolean(abierta);
            b.writeVarInt(d.comision());
            b.writeVarLong(d.recaudado());
            b.writeVarInt(d.cuantosProductos());
            b.writeVarInt(Config.SERVIDOR.entero(MAX_PRODUCTOS));
            b.writeVarInt(maxPorCompra());
            b.writeVarInt(Config.SERVIDOR.entero(PRECIO_MAX));
            b.writeBoolean(desde <= 0);
            b.writeBoolean(hayMas);
            b.writeCollection(pagina, (x, p) -> p.escribirPanel(x));
        });
    }

    /** Una página de ventas (las anteriores al número {@code antesDe}) y el resumen del día. */
    public static void enviarVentas(ServerPlayer j, long antesDe) {
        DatosTienda d = DatosTienda.de(j.server);
        List<Venta> l = d.ventas(v -> true, antesDe, VENTAS_POR_PAGINA);
        boolean hayMas = !l.isEmpty() && d.hayAntes(v -> true, l.get(l.size() - 1).n());
        long[] dia = resumenDelDia(d);
        PanelRed.enviar(j, SECCION.id(), "ventas", b -> {
            b.writeVarInt(d.comision());
            b.writeVarLong(d.recaudado());
            b.writeVarLong(dia[0]);
            b.writeVarLong(dia[1]);
            b.writeVarLong(dia[2]);
            b.writeBoolean(antesDe == Long.MAX_VALUE);
            b.writeBoolean(hayMas);
            b.writeCollection(l, (x, v) -> v.escribir(x, true));
        });
    }

    /** Las ventas de hoy (hora del servidor): cuántas, cuánto se ha cobrado y cuánto de eso es comisión. */
    public static long[] resumenDelDia(DatosTienda d) {
        long dia = hoy.getAsLong(), n = 0, total = 0, comision = 0;
        for (Venta v : d.ventas())
            if (Instant.ofEpochMilli(v.cuando()).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() == dia) {
                n++;
                total += v.total();
                comision += v.comision();
            }
        return new long[]{n, total, comision};
    }
}
