package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.admin.DatosAdmin;
import com.nova3.admin.Etiquetas;
import com.nova3.admin.LimiteCreativo;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Rango;
import com.nova3.admin.Vanish;
import com.nova3.admin.moderar.Moderacion;
import com.nova3.admin.moderar.Moderar;
import com.nova3.banco.Banco;
import com.nova3.banco.Cajero;
import com.nova3.banco.DatosBanco;
import com.nova3.banco.Movimiento;
import com.nova3.config.Config;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.red.MovilRed;
import com.nova3.pociones.Pociones;
import com.nova3.tienda.DatosTienda;
import com.nova3.tienda.Producto;
import com.nova3.tienda.ResultadoCompra;
import com.nova3.tienda.Tienda;
import com.nova3.tienda.Venta;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * La tienda del servidor: comprar desde el móvil (saldo, stock, tope por día, comisión, inventario lleno → pendientes,
 * dos a la vez por la última unidad, el mismo paquete dos veces, un cuelgue), lo que el panel deja hacer y a quién, el
 * objeto de la mano que se puede vender y los datos guardados. Lo que importa: que no se duplique ni se pierda nada.
 * Las compras se piden como las pediría un cliente ({@link MovilRed#despachar}, {@link PanelRed#despachar}).
 */
public class TiendaPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static UUID id(String nombre) {
        return UUID.nameUUIDFromBytes(("tienda_" + nombre).getBytes());
    }

    /** Un jugador de mentira distinto para cada prueba, con el inventario vacío (y un móvil en la última casilla, si toca). */
    private static ServerPlayer jugador(GameTestHelper h, String nombre, boolean conMovil) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(id(nombre), nombre));
        j.getInventory().clearContent();
        if (conMovil) j.getInventory().setItem(35, new ItemStack(Movil.MOVIL));
        Agenda.revisar(j);
        return j;
    }

    private static MinecraftServer servidor(GameTestHelper h) {
        return h.getLevel().getServer();
    }

    private static long saldo(ServerPlayer j) {
        return Banco.saldo(j.server, j.getUUID());
    }

    private static void conSaldo(ServerPlayer j, long cuanto) {
        long cambio = cuanto - saldo(j);
        if (cambio != 0) comprobar(Banco.mover(j.server, j.getUUID(), cambio, "prueba"), "no se puede preparar el saldo");
    }

    private static int cuantos(ServerPlayer j, Item que) {
        int n = 0;
        for (ItemStack s : j.getInventory().items)
            if (s.is(que)) n += s.getCount();
        return n;
    }

    private static int pendientes(ServerPlayer j, Item que) {
        int n = 0;
        DatosTienda d = DatosTienda.de(j.server);
        if (d.cuantosPendientes(j.getUUID()) == 0) return 0;
        for (ItemStack s : d.pendientes(j.getUUID()))
            if (s.is(que)) n += s.getCount();
        return n;
    }

    private static FriendlyByteBuf buf(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        escribir.accept(b);
        return b;
    }

    /** Lo que se le ha mandado a un móvil: a quién, de qué app y de qué tipo, y los datos. */
    private record Envio(UUID a, String app, String tipo, FriendlyByteBuf datos, int bytes) {}

    /** Lo que se cambia para la prueba y se deja como estaba al acabar. */
    private static final class Montaje {
        final List<Envio> movil = new ArrayList<>();
        final List<Envio> panel = new ArrayList<>();
        final List<String> registro = new ArrayList<>();
        final List<UUID> guardados = new ArrayList<>();
        final List<String> moderacion = new ArrayList<>();
        final List<Long> productos = new ArrayList<>();
        long dia = 20000;
        long pedido = 1;
    }

    /**
     * Hace la prueba con esos jugadores como op, con las salidas de red cambiadas por listas, el día fijo y los topes a
     * cero, y al acabar lo deja todo como estaba (también la comisión y los productos que se hayan creado).
     */
    private static void montar(GameTestHelper h, Set<ServerPlayer> ops, Consumer<Montaje> prueba) {
        MinecraftServer s = servidor(h);
        Montaje m = new Montaje();
        Predicate<ServerPlayer> esOp = Panel.esOp;
        BiConsumer<ServerPlayer, FriendlyByteBuf> salidaMovil = MovilRed.salida, salidaPanel = PanelRed.salida;
        Consumer<ServerPlayer> guardar = Cajero.guardarJugador;
        Consumer<String> registro = Tienda.registro, regModeracion = Moderacion.registro;
        LongSupplier hoy = Tienda.hoy;
        Vanish.Listado listado = Vanish.salidaListado;
        Consumer<ServerPlayer> tab = Etiquetas.salidaTab;
        DatosTienda d = DatosTienda.de(s);
        Set<Long> habia = new HashSet<>();
        d.productos().forEach(p -> habia.add(p.id));
        int comision = d.comision();
        Panel.esOp = ops::contains;
        MovilRed.salida = (j, b) -> {
            int bytes = b.readableBytes();
            m.movil.add(new Envio(j.getUUID(), b.readUtf(), b.readUtf(), b, bytes));
        };
        PanelRed.salida = (j, b) -> {
            int bytes = b.readableBytes();
            m.panel.add(new Envio(j.getUUID(), b.readUtf(), b.readUtf(), b, bytes));
        };
        Cajero.guardarJugador = j -> m.guardados.add(j.getUUID());
        Tienda.registro = m.registro::add;
        Moderacion.registro = m.moderacion::add;
        Tienda.hoy = () -> m.dia;
        Vanish.salidaListado = (aQuien, de, visible) -> {};
        Etiquetas.salidaTab = j -> {};
        Tienda.reiniciarTopes();
        MovilRed.nuevoSegundo();
        PanelRed.nuevoSegundo();
        try {
            prueba.accept(m);
        } finally {
            // lo que quede por guardar de esta prueba no se escribe con los jugadores de mentira
            Banco.alFinalDelTic(s);
            // los productos y la comisión se dejan como estaban mientras el op de la prueba sigue siéndolo
            if (!ops.isEmpty()) {
                ServerPlayer op = ops.iterator().next();
                Panel.esOp = ops::contains;
                for (Producto p : new ArrayList<>(d.productos()))
                    if (!habia.contains(p.id)) Tienda.quitar(op, p.id);
                Tienda.ponerComision(op, comision);
            }
            Panel.esOp = esOp;
            MovilRed.salida = salidaMovil;
            PanelRed.salida = salidaPanel;
            Cajero.guardarJugador = guardar;
            Tienda.registro = registro;
            Moderacion.registro = regModeracion;
            Tienda.hoy = hoy;
            Vanish.salidaListado = listado;
            Etiquetas.salidaTab = tab;
            Tienda.reiniciarTopes();
        }
    }

    /** Un op pone a la venta esa pila (se la pone en la mano). @return el producto */
    private static Producto vender(ServerPlayer op, ItemStack pila, long precio, int lote, int stock, int tope, String categoria) {
        op.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, pila);
        String mal = Tienda.anadir(op, precio, lote, stock, tope, categoria, true);
        comprobar(mal == null, "no se puede poner a la venta: " + mal);
        Producto ultimo = null;
        for (Producto p : DatosTienda.de(op.server).productos()) ultimo = p;
        return ultimo;
    }

    /** Pide una compra como el móvil. @return cómo ha acabado (lo que se le manda de vuelta) */
    private static ResultadoCompra pedir(Montaje m, ServerPlayer j, Producto p, int unidades, long pedido) {
        return pedir(m, j, p.id, unidades, p.precio, DatosTienda.de(j.server).comision(), pedido);
    }

    private static ResultadoCompra pedir(Montaje m, ServerPlayer j, long id, int unidades, long precio, int comision, long pedido) {
        return detalle(m, j, id, unidades, precio, comision, pedido).r();
    }

    /** Lo que el servidor contesta a una compra: cómo acabó y la venta (unidades y total) que dice que es la suya. */
    private record Respuesta(ResultadoCompra r, int unidades, long total) {}

    private static Respuesta detalle(Montaje m, ServerPlayer j, long id, int unidades, long precio, int comision, long pedido) {
        int antes = m.movil.size();
        boolean atendida = MovilRed.despachar(j, Tienda.APP.id(), "comprar", buf(b -> {
            b.writeVarLong(id);
            b.writeVarInt(unidades);
            b.writeVarLong(precio);
            b.writeVarInt(comision);
            b.writeLong(pedido);
        }));
        comprobar(atendida, "el móvil no atiende la compra");
        for (Envio e : m.movil.subList(antes, m.movil.size()))
            if (e.a().equals(j.getUUID()) && e.tipo().equals("resultado")) {
                comprobar(e.datos().readLong() == pedido, "el resultado no es de ese pedido");
                return new Respuesta(ResultadoCompra.deNumero(e.datos().readVarInt()), e.datos().readVarInt(), e.datos().readVarLong());
            }
        throw new GameTestAssertException("no se ha contestado a la compra");
    }

    private static ResultadoCompra pedir(Montaje m, ServerPlayer j, Producto p, int unidades) {
        return pedir(m, j, p, unidades, m.pedido++);
    }

    private static int ventasDe(ServerPlayer j) {
        int n = 0;
        for (Venta v : DatosTienda.de(j.server).ventas())
            if (v.comprador().equals(j.getUUID())) n++;
        return n;
    }

    // ------------------------------------------------------------------ comprar

    /** Una compra cobra del banco (con la tienda como motivo), baja el stock, entrega una copia y queda apuntada. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void comprarCobraYEntrega(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_compra", false), ana = jugador(h, "ana_compra", true);
        montar(h, Set.of(op), m -> {
            ItemStack espada = new ItemStack(Items.DIAMOND_SWORD);
            espada.enchant(Enchantments.SHARPNESS, 3);
            espada.setHoverName(Component.literal("Tizona"));
            Producto p = vender(op, espada, 25, 1, 10, 0, "Armas");
            Producto d = vender(op, new ItemStack(Items.DIAMOND), 5, 4, Producto.SIN_LIMITE, 0, "");
            conSaldo(ana, 100);
            comprobar(pedir(m, ana, p, 3) == ResultadoCompra.HECHO, "no compra");
            comprobar(saldo(ana) == 25, "no se cobra bien: queda " + saldo(ana));
            comprobar(p.stock == 7, "no baja el stock: " + p.stock);
            comprobar(cuantos(ana, Items.DIAMOND_SWORD) == 3, "no se entregan las tres espadas");
            ItemStack dada = ana.getInventory().items.get(0);
            comprobar(dada.getHoverName().getString().equals("Tizona") && EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SHARPNESS, dada) == 3,
                    "la espada entregada no es una copia del producto");
            comprobar(p.objeto.getCount() == 1 && dada != p.objeto, "el producto se ha gastado al venderlo");
            Movimiento ultimo = Banco.historial(ana.server, ana.getUUID(), Long.MAX_VALUE, 1).get(0);
            comprobar(ultimo.cantidad() == -75 && ultimo.concepto().startsWith("Tienda"), "el banco no apunta la compra: " + ultimo);
            Venta v = DatosTienda.de(ana.server).ventas(x -> x.comprador().equals(ana.getUUID()), Long.MAX_VALUE, 1).get(0);
            comprobar(v.unidades() == 3 && v.total() == 75 && v.comision() == 0 && v.producto() == p.id && v.nombre().equals("Tizona"),
                    "la venta no queda bien apuntada: " + v);
            // por lotes: de 4 en 4, sin límite de stock
            comprobar(pedir(m, ana, d, 4) == ResultadoCompra.HECHO && cuantos(ana, Items.DIAMOND) == 4 && saldo(ana) == 5, "no compra un lote");
            comprobar(d.sinLimite(), "un producto sin límite ha cambiado de stock");
        });
        h.succeed();
    }

    /** Cada regla que no se cumple deja todo como estaba: ni cobra, ni baja el stock, ni entrega. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void lasReglasNoCobran(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_reglas", false), ana = jugador(h, "ana_reglas", true);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.EMERALD), 25, 2, 6, 0, "");
            Producto oculto = vender(op, new ItemStack(Items.GOLD_INGOT), 1, 1, 6, 0, "");
            comprobar(Tienda.editar(op, oculto.id, 1, 1, 6, 0, "", false) == null, "no se oculta");
            conSaldo(ana, 100);
            Runnable igual = () -> comprobar(saldo(ana) == 100 && p.stock == 6 && cuantos(ana, Items.EMERALD) == 0
                    && cuantos(ana, Items.GOLD_INGOT) == 0 && ventasDe(ana) == 0, "algo ha cambiado: saldo " + saldo(ana) + ", stock " + p.stock);
            comprobar(pedir(m, ana, p, 8) == ResultadoCompra.SIN_STOCK, "compra más de lo que hay");
            igual.run();
            comprobar(pedir(m, ana, p, 0) == ResultadoCompra.CANTIDAD && pedir(m, ana, p, -2) == ResultadoCompra.CANTIDAD
                    && pedir(m, ana, p, 3) == ResultadoCompra.CANTIDAD, "compra una cantidad que no vale");
            Tienda.reiniciarTopes();
            comprobar(pedir(m, ana, p, Tienda.maxPorCompra() + 2) == ResultadoCompra.CANTIDAD, "compra más del máximo por compra");
            comprobar(pedir(m, ana, oculto, 1) == ResultadoCompra.NO_HAY, "compra un producto oculto");
            comprobar(pedir(m, ana, 987654321L, 1, 1, 0, m.pedido++) == ResultadoCompra.NO_HAY, "compra un producto que no existe");
            Tienda.reiniciarTopes();
            comprobar(pedir(m, ana, p.id, 2, 1, 0, m.pedido++) == ResultadoCompra.CAMBIADO, "compra con un precio que no es el suyo");
            comprobar(pedir(m, ana, p.id, 2, 25, 7, m.pedido++) == ResultadoCompra.CAMBIADO, "compra con una comisión que no es la de ahora");
            igual.run();
            conSaldo(ana, 49);
            comprobar(pedir(m, ana, p, 2) == ResultadoCompra.SIN_SALDO, "compra sin saldo");
            comprobar(saldo(ana) == 49 && p.stock == 6 && cuantos(ana, Items.EMERALD) == 0, "sin saldo ha cambiado algo");
            // muchas seguidas: a partir de la quinta en el mismo segundo, «más despacio», sin hacer nada
            Tienda.reiniciarTopes();
            conSaldo(ana, 1000);
            for (int i = 0; i < Tienda.COMPRAS_POR_SEGUNDO; i++) pedir(m, ana, p, 2);
            comprobar(pedir(m, ana, p, 2) == ResultadoCompra.DEPRISA && p.stock == 0 && saldo(ana) == 1000 - 6 * 25,
                    "el tope por segundo no va: stock " + p.stock + ", saldo " + saldo(ana));
            // un paquete roto no hace nada
            comprobar(!MovilRed.despachar(ana, Tienda.APP.id(), "comprar", buf(b -> b.writeVarLong(p.id))), "un paquete a medias se atiende");
        });
        h.succeed();
    }

    /** El tope por jugador y día: se cuenta por jugador, y al día siguiente vuelve a empezar. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void topePorDia(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_tope", false), ana = jugador(h, "ana_tope", true), beto = jugador(h, "beto_tope", true);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.APPLE), 1, 1, Producto.SIN_LIMITE, 3, "");
            conSaldo(ana, 100);
            conSaldo(beto, 100);
            comprobar(pedir(m, ana, p, 2) == ResultadoCompra.HECHO, "no compra dentro del tope");
            comprobar(pedir(m, ana, p, 2) == ResultadoCompra.TOPE_DIA, "pasa del tope del día");
            comprobar(pedir(m, ana, p, 1) == ResultadoCompra.HECHO, "no compra lo que le queda del día");
            comprobar(pedir(m, beto, p, 3) == ResultadoCompra.HECHO, "el tope de una persona cuenta para otra");
            comprobar(pedir(m, ana, p, 1) == ResultadoCompra.TOPE_DIA && cuantos(ana, Items.APPLE) == 3 && saldo(ana) == 97, "pasa del tope");
            m.dia++;
            Tienda.reiniciarTopes();
            comprobar(pedir(m, ana, p, 3) == ResultadoCompra.HECHO && cuantos(ana, Items.APPLE) == 6, "al día siguiente no vuelve a empezar");
        });
        h.succeed();
    }

    /** La comisión es un recargo sobre el precio (redondeado hacia arriba), se apunta aparte y no va a ninguna cuenta. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void comisionComoRecargo(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_comision", false), ana = jugador(h, "ana_comision", true);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.BREAD), 25, 1, 50, 0, "");
            comprobar(Tienda.ponerComision(op, 10) == null, "no se pone la comisión");
            long antes = DatosTienda.de(ana.server).recaudado(), saldoOp = saldo(op);
            conSaldo(ana, 100);
            comprobar(pedir(m, ana, p, 3) == ResultadoCompra.HECHO, "no compra con comisión");
            comprobar(saldo(ana) == 100 - 83, "75 con un 10 % no cobra 83: queda " + saldo(ana));
            comprobar(DatosTienda.de(ana.server).recaudado() == antes + 8 && saldo(op) == saldoOp, "lo recaudado no se apunta, o va a alguien");
            Venta v = DatosTienda.de(ana.server).ventas(x -> x.comprador().equals(ana.getUUID()), Long.MAX_VALUE, 1).get(0);
            comprobar(v.total() == 83 && v.comision() == 8, "la venta no desglosa la comisión: " + v);
            comprobar(Tienda.comision(10, 5) == 1 && Tienda.comision(100, 5) == 5 && Tienda.comision(100, 0) == 0, "la comisión no redondea hacia arriba");
            // con la comisión ya no le llega: 25 + 3 = 28 con 25 de saldo
            conSaldo(ana, 25);
            comprobar(pedir(m, ana, p, 1) == ResultadoCompra.SIN_SALDO && saldo(ana) == 25, "con la comisión no le llega y compra");
        });
        h.succeed();
    }

    /** Con el inventario lleno, lo que no cabe va a «Pendientes» (nunca al suelo) y se recoge cuando hay sitio. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void inventarioLlenoVaAPendientes(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_lleno", false), ana = jugador(h, "ana_lleno", true);
        montar(h, Set.of(op), m -> {
            Producto perlas = vender(op, new ItemStack(Items.ENDER_PEARL), 1, 16, Producto.SIN_LIMITE, 0, "");
            conSaldo(ana, 1000);
            for (int i = 0; i < 35; i++) ana.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
            ana.getInventory().setItem(0, ItemStack.EMPTY);
            int suelo = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(ana.blockPosition()).inflate(8)).size();
            // 64 perlas son 4 pilas de 16; solo cabe una
            comprobar(pedir(m, ana, perlas, 64) == ResultadoCompra.PENDIENTES, "con el inventario lleno no dice que hay pendientes");
            comprobar(cuantos(ana, Items.ENDER_PEARL) == 16 && pendientes(ana, Items.ENDER_PEARL) == 48 && saldo(ana) == 936,
                    "no reparte bien: " + cuantos(ana, Items.ENDER_PEARL) + " encima y " + pendientes(ana, Items.ENDER_PEARL) + " pendientes");
            comprobar(h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(ana.blockPosition()).inflate(8)).size() == suelo, "algo ha ido al suelo");
            // sin sitio, recoger no mueve nada ni pierde nada
            comprobar(Tienda.recoger(ana) == 0 && pendientes(ana, Items.ENDER_PEARL) == 48, "recoger sin sitio cambia algo");
            // con un hueco, una pila; con todo libre, el resto
            ana.getInventory().setItem(1, ItemStack.EMPTY);
            comprobar(MovilRed.despachar(ana, Tienda.APP.id(), "recoger", buf(b -> {})), "el móvil no atiende recoger");
            comprobar(cuantos(ana, Items.ENDER_PEARL) == 32 && pendientes(ana, Items.ENDER_PEARL) == 32, "recoger con un hueco no mueve una pila");
            for (int i = 2; i < 35; i++) ana.getInventory().setItem(i, ItemStack.EMPTY);
            comprobar(Tienda.recoger(ana) == 32 && cuantos(ana, Items.ENDER_PEARL) == 64 && DatosTienda.de(ana.server).cuantosPendientes(ana.getUUID()) == 0,
                    "no recoge todo lo pendiente");
            comprobar(Tienda.recoger(ana) == 0 && cuantos(ana, Items.ENDER_PEARL) == 64, "recoger dos veces da más");

            // con demasiadas pilas pendientes, no compra (y no se le cobra) hasta que recoja
            for (int i = 0; i < 35; i++) ana.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
            List<ItemStack> suyos = DatosTienda.de(ana.server).pendientes(ana.getUUID());
            for (int i = 0; i < Tienda.MAX_PENDIENTES; i++) suyos.add(new ItemStack(Items.STICK));
            long antes = saldo(ana);
            comprobar(pedir(m, ana, perlas, 16) == ResultadoCompra.LLENO && saldo(ana) == antes, "con los pendientes llenos compra");
            suyos.clear();
            DatosTienda.de(ana.server).cambiado();
        });
        h.succeed();
    }

    /** Dos compras a la vez por la última unidad: solo una se la lleva, y solo a esa se le cobra. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void dosALaVezPorLaUltima(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_ultima", false), ana = jugador(h, "ana_ultima", true), beto = jugador(h, "beto_ultima", true);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.NETHER_STAR), 30, 1, 1, 0, "");
            conSaldo(ana, 100);
            conSaldo(beto, 100);
            // las dos llegan en el mismo tic, como de dos clientes a la vez: el servidor las atiende una detrás de otra
            ResultadoCompra ra = pedir(m, ana, p, 1), rb = pedir(m, beto, p, 1);
            comprobar(ra == ResultadoCompra.HECHO && rb == ResultadoCompra.SIN_STOCK, "las dos compran la última: " + ra + " y " + rb);
            comprobar(saldo(ana) + saldo(beto) == 170 && cuantos(ana, Items.NETHER_STAR) + cuantos(beto, Items.NETHER_STAR) == 1 && p.stock == 0,
                    "se cobra o se entrega de más");
        });
        h.succeed();
    }

    /** El mismo paquete dos veces (mismo número de pedido) no cobra ni entrega dos veces; uno nuevo, sí. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void paqueteRepetido(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_repe", false), ana = jugador(h, "ana_repe", true);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.GOLDEN_APPLE), 10, 1, 10, 0, "");
            conSaldo(ana, 100);
            comprobar(pedir(m, ana, p, 2, 777L) == ResultadoCompra.HECHO, "no compra");
            comprobar(pedir(m, ana, p, 2, 777L) == ResultadoCompra.HECHO, "el repetido no contesta lo mismo");
            comprobar(saldo(ana) == 80 && cuantos(ana, Items.GOLDEN_APPLE) == 2 && p.stock == 8 && ventasDe(ana) == 1, "el repetido cobra o entrega otra vez");
            comprobar(pedir(m, ana, p, 2, 778L) == ResultadoCompra.HECHO && saldo(ana) == 60 && cuantos(ana, Items.GOLDEN_APPLE) == 4, "uno nuevo no compra");
            // uno que no se pudo hacer, repetido, sigue sin hacerse aunque ahora se pudiera
            conSaldo(ana, 5);
            comprobar(pedir(m, ana, p, 1, 779L) == ResultadoCompra.SIN_SALDO, "compra sin saldo");
            conSaldo(ana, 100);
            comprobar(pedir(m, ana, p, 1, 779L) == ResultadoCompra.SIN_SALDO && saldo(ana) == 100, "el repetido de uno que falló se hace");
        });
        h.succeed();
    }

    private static CompoundTag enDisco(java.nio.file.Path archivo) {
        try {
            return NbtIo.readCompressed(archivo.toFile()).getCompound("data");
        } catch (IOException e) {
            throw new GameTestAssertException("no se puede leer " + archivo + ": " + e);
        }
    }

    /**
     * Un cuelgue no duplica: al acabar la compra, el banco (cobrado) y la tienda (stock, venta y pendientes) ya están en
     * el disco, y el jugador se guarda al acabar ese tic. Lo que se leería al volver a arrancar es lo mismo. Igual al
     * recoger pendientes: la tienda sin ellos en el disco y el jugador guardado.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cuelgueNoDuplica(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_cuelgue", false), ana = jugador(h, "ana_cuelgue", true);
        MinecraftServer s = servidor(h);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.TOTEM_OF_UNDYING), 40, 1, 5, 0, "");
            conSaldo(ana, 200);
            Banco.alFinalDelTic(s);
            m.guardados.clear();
            for (int i = 0; i < 35; i++) ana.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
            ana.getInventory().setItem(0, ItemStack.EMPTY);
            // el jugador se guarda al acabar el tic; en ese momento el banco y la tienda ya tienen que estar en el disco (por ese orden)
            long[] alGuardar = {-1, -1};
            java.util.function.Consumer<ServerPlayer> guardar = Cajero.guardarJugador;
            Cajero.guardarJugador = x -> {
                alGuardar[0] = enDisco(DatosBanco.archivo(s)).getCompound("cuentas").getCompound(ana.getUUID().toString()).getLong("saldo");
                alGuardar[1] = DatosTienda.cargar(enDisco(DatosTienda.archivo(s))).cuantosPendientes(ana.getUUID());
                guardar.accept(x);
            };
            comprobar(pedir(m, ana, p, 3) == ResultadoCompra.PENDIENTES, "no compra (con pendientes)");
            comprobar(m.guardados.isEmpty(), "se guarda al jugador antes de acabar el tic");
            Banco.alFinalDelTic(s);
            comprobar(alGuardar[0] == 80 && alGuardar[1] == 2, "al guardar al jugador, el banco y la tienda no están antes en el disco: " + alGuardar[0] + ", " + alGuardar[1]);
            // en el disco, sin esperar a nada más
            long saldoDisco = enDisco(DatosBanco.archivo(s)).getCompound("cuentas").getCompound(ana.getUUID().toString()).getLong("saldo");
            comprobar(saldoDisco == 80, "el cobro no está en el disco: " + saldoDisco);
            CompoundTag tienda = enDisco(DatosTienda.archivo(s));
            DatosTienda alVolver = DatosTienda.cargar(tienda);
            comprobar(alVolver.producto(p.id) != null && alVolver.producto(p.id).stock == 2, "el stock en el disco no ha bajado");
            comprobar(alVolver.cuantosPendientes(ana.getUUID()) == 2, "los pendientes no están en el disco");
            comprobar(alVolver.ventas(v -> v.comprador().equals(ana.getUUID()), Long.MAX_VALUE, 5).size() == 1, "la venta no está en el disco");
            comprobar(m.guardados.equals(List.of(ana.getUUID())), "al acabar el tic no se guarda al jugador: " + m.guardados);
            Cajero.guardarJugador = guardar;

            // varias compras en el mismo tic: un solo volcado de la tienda
            Producto q = vender(op, new ItemStack(Items.STICK), 1, 1, 100, 0, "");
            conSaldo(ana, 100);
            for (int i = 1; i < 11; i++) ana.getInventory().setItem(i, ItemStack.EMPTY);
            Banco.alFinalDelTic(s);
            int volcados = DatosTienda.volcados();
            for (int i = 0; i < 3; i++) {
                Tienda.reiniciarTopes();
                comprobar(pedir(m, ana, q, 1) == ResultadoCompra.HECHO, "no compra");
            }
            comprobar(DatosTienda.volcados() == volcados, "la tienda se escribe en cada compra, no al acabar el tic");
            Banco.alFinalDelTic(s);
            comprobar(DatosTienda.volcados() == volcados + 1, "la tienda no se escribe una sola vez por tic: " + (DatosTienda.volcados() - volcados));
            comprobar(DatosTienda.cargar(enDisco(DatosTienda.archivo(s))).producto(q.id).stock == 97, "lo de varias compras no está en el disco");

            // recoger: la tienda sin esos pendientes en el disco y, al acabar el tic, el jugador
            for (int i = 1; i < 35; i++) ana.getInventory().setItem(i, ItemStack.EMPTY);
            m.guardados.clear();
            comprobar(Tienda.recoger(ana) == 2, "no recoge");
            comprobar(m.guardados.isEmpty(), "se guarda al jugador antes de acabar el tic");
            Banco.alFinalDelTic(s);
            comprobar(DatosTienda.cargar(enDisco(DatosTienda.archivo(s))).cuantosPendientes(ana.getUUID()) == 0, "lo recogido sigue pendiente en el disco");
            comprobar(m.guardados.equals(List.of(ana.getUUID())) && cuantos(ana, Items.TOTEM_OF_UNDYING) == 3, "al recoger no se guarda al jugador");
            // una compra que no se hace no guarda a nadie
            m.guardados.clear();
            pedir(m, ana, p, 99);
            Banco.alFinalDelTic(s);
            comprobar(m.guardados.isEmpty(), "una compra que no se hace guarda al jugador");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ las reglas del móvil

    /** Sin móvil o con el móvil retenido no se compra; silenciado y en vanish, sí. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void reglasDelMovil(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_movil", false), ana = jugador(h, "ana_movil", true), sin = jugador(h, "sin_movil", false);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.COOKIE), 1, 1, 100, 0, "");
            conSaldo(ana, 100);
            conSaldo(sin, 100);
            comprobar(!MovilRed.despachar(sin, Tienda.APP.id(), "comprar", buf(b -> {
                b.writeVarLong(p.id);
                b.writeVarInt(1);
                b.writeVarLong(1);
                b.writeVarInt(0);
                b.writeLong(5);
            })) && saldo(sin) == 100, "sin móvil compra");
            comprobar(Tienda.comprar(sin, p.id, 1, 1, 0, 0) == ResultadoCompra.SIN_MOVIL, "sin móvil compra por dentro");
            Predicate<ServerPlayer> retenido = MovilRed.retenido;
            MovilRed.retenido = retenido.or(x -> x == ana);
            try {
                comprobar(Tienda.comprar(ana, p.id, 1, 1, 0, 0) == ResultadoCompra.SIN_MOVIL && saldo(ana) == 100, "con el móvil retenido compra");
                comprobar(Tienda.recoger(ana) == 0, "con el móvil retenido recoge");
            } finally {
                MovilRed.retenido = retenido;
            }
            comprobar(Moderar.silenciar(op, ana.getUUID(), 0), "no se puede silenciar");
            try {
                comprobar(pedir(m, ana, p, 1) == ResultadoCompra.HECHO, "silenciado no compra");
            } finally {
                Moderar.silenciar(op, ana.getUUID(), -1);
            }
            Set<ServerPlayer> todos = Set.of(op, ana);
            Panel.esOp = todos::contains;
            comprobar(Vanish.poner(ana, true), "no se puede poner en vanish");
            try {
                comprobar(pedir(m, ana, p, 1) == ResultadoCompra.HECHO && cuantos(ana, Items.COOKIE) == 2, "en vanish no compra");
            } finally {
                Vanish.poner(ana, false);
                Panel.esOp = Set.of(op)::contains;
            }
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ el panel

    private static FriendlyByteBuf datos(long precio, int lote, int stock, int tope, String categoria, boolean visible) {
        return buf(b -> {
            b.writeVarLong(precio);
            b.writeVarInt(lote);
            b.writeInt(stock);
            b.writeVarInt(tope);
            b.writeUtf(categoria);
            b.writeBoolean(visible);
        });
    }

    private static FriendlyByteBuf conId(long id, FriendlyByteBuf resto) {
        FriendlyByteBuf b = buf(x -> x.writeVarLong(id));
        b.writeBytes(resto);
        return b;
    }

    /**
     * Sin la sección no se toca nada de la tienda con paquetes a mano (ni añadir, ni editar precios, ni reponer, ni quitar,
     * ni la comisión); un rango con la sección, sí, aunque no sea op; y uno con otras secciones, no.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void permisosDelPanel(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_permisos", false), j = jugador(h, "j_permisos", false), ayu = jugador(h, "ayu_permisos", false);
        DatosAdmin da = DatosAdmin.de(servidor(h));
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.IRON_INGOT), 10, 1, 5, 0, "");
            Rango otro = da.crear("Moderador de prueba");
            Rango tendero = da.crear("Tendero de prueba");
            try {
                comprobar(da.editar(otro.id(), "Moderador de prueba", "", 12, List.of(Moderacion.MODERAR)), "no se edita el rango");
                comprobar(da.editar(tendero.id(), "Tendero de prueba", "", 12, List.of(Tienda.ID)), "no se edita el rango");
                // la sección sola no basta para poner objetos: el rango necesita también poder tenerlos en creativo
                comprobar(da.limitar(tendero.id(), new LimiteCreativo(Set.of(), Set.of("minecraft:coal", "minecraft:iron_ingot"))), "no se limita el rango");
                int comision = DatosTienda.de(op.server).comision(), hay = DatosTienda.de(op.server).cuantosProductos();
                for (int vuelta = 0; vuelta < 2; vuelta++) {
                    if (vuelta == 1) comprobar(da.asignar(j.getUUID(), otro.id()), "no se asigna el rango");
                    j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_BLOCK));
                    String s = Tienda.ID;
                    comprobar(!PanelRed.despachar(j, s, "anadir", datos(1, 1, 5, 0, "", true)), "sin la sección añade");
                    comprobar(!PanelRed.despachar(j, s, "editar", conId(p.id, datos(1, 1, 999, 0, "", true))), "sin la sección cambia el precio");
                    comprobar(!PanelRed.despachar(j, s, "reponer", buf(b -> {
                        b.writeVarLong(p.id);
                        b.writeVarInt(500);
                    })), "sin la sección repone");
                    comprobar(!PanelRed.despachar(j, s, "quitar", buf(b -> b.writeVarLong(p.id))), "sin la sección quita");
                    comprobar(!PanelRed.despachar(j, s, "comision", buf(b -> b.writeVarInt(50))), "sin la sección pone la comisión");
                    comprobar(!PanelRed.despachar(j, s, "pedir_ventas", buf(b -> b.writeLong(Long.MAX_VALUE))), "sin la sección ve las ventas");
                    comprobar(Tienda.editar(j, p.id, 1, 1, 999, 0, "", true).equals("permiso"), "sin la sección cambia el precio por dentro");
                    comprobar(p.precio == 10 && p.stock == 5 && DatosTienda.de(op.server).producto(p.id) == p && DatosTienda.de(op.server).comision() == comision
                            && DatosTienda.de(op.server).cuantosProductos() == hay, "sin la sección ha cambiado algo");
                }
                // con un rango que da la sección (sin ser op): sí
                comprobar(da.asignar(ayu.getUUID(), tendero.id()), "no se asigna el rango");
                ayu.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.COAL, 3));
                comprobar(PanelRed.despachar(ayu, Tienda.ID, "anadir", datos(2, 1, 5, 0, "Minerales", true))
                        && DatosTienda.de(op.server).cuantosProductos() == hay + 1, "con la sección no añade");
                comprobar(PanelRed.despachar(ayu, Tienda.ID, "editar", conId(p.id, datos(12, 1, 7, 0, "", true))) && p.precio == 12 && p.stock == 5,
                        "con la sección no edita (o toca el stock)");
                comprobar(ayu.getMainHandItem().getCount() == 3, "poner a la venta gasta lo que lleva en la mano");
            } finally {
                da.asignar(j.getUUID(), "");
                da.asignar(ayu.getUUID(), "");
                da.borrar(otro.id());
                da.borrar(tendero.id());
            }
        });
        h.succeed();
    }

    /** Todo lo que llega del panel se mira: precios, lotes, stock, topes, categorías, ids, la comisión y el tope de productos. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void elPanelValidaLoQueLlega(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_valida", false);
        montar(h, Set.of(op), m -> {
            DatosTienda d = DatosTienda.de(op.server);
            op.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.STONE));
            int hay = d.cuantosProductos(), max = Tienda.maxPorCompra(), precioMax = Config.SERVIDOR.entero(Tienda.PRECIO_MAX);
            String[][] malos = {
                    {"precio", "0", "1", "5", "0", ""}, {"precio", "-5", "1", "5", "0", ""}, {"precio", String.valueOf(precioMax + 1L), "1", "5", "0", ""},
                    {"lote", "1", "0", "5", "0", ""}, {"lote", "1", String.valueOf(max + 1), "5", "0", ""},
                    {"stock", "1", "1", "-2", "0", ""}, {"stock", "1", "1", String.valueOf(Tienda.MAX_STOCK + 1), "0", ""},
                    {"tope", "1", "1", "5", "-1", ""}, {"tope", "1", "4", "5", "2", ""}, {"tope", "1", "1", "5", String.valueOf(Tienda.MAX_TOPE_DIA + 1), ""},
                    {"categoria", "1", "1", "5", "0", "§cRoja"}, {"categoria", "1", "1", "5", "0", "Una categoría larguísima"},
                    {"categoria", "1", "1", "5", "0", "con\nsalto"}};
            for (String[] x : malos) {
                String mal = Tienda.anadir(op, Long.parseLong(x[1]), Integer.parseInt(x[2]), Integer.parseInt(x[3]), Integer.parseInt(x[4]), x[5], true);
                comprobar(x[0].equals(mal), "con " + String.join(",", x) + " dice " + mal);
            }
            comprobar(d.cuantosProductos() == hay, "se ha añadido algo con datos malos");
            Producto p = vender(op, new ItemStack(Items.STONE), 3, 1, 5, 0, "  Bloques  ");
            comprobar(p.categoria.equals("Bloques"), "la categoría no se limpia: «" + p.categoria + "»");
            comprobar("precio".equals(Tienda.editar(op, p.id, 0, 1, 5, 0, "", true)) && p.precio == 3, "edita con un precio malo");
            comprobar("no_hay".equals(Tienda.editar(op, 987654321L, 3, 1, 5, 0, "", true)), "edita un producto que no existe");
            comprobar("stock".equals(Tienda.reponer(op, p.id, 0)) && "stock".equals(Tienda.reponer(op, p.id, -3))
                    && "stock".equals(Tienda.reponer(op, p.id, Tienda.MAX_STOCK)) && p.stock == 5, "repone una cantidad mala");
            comprobar(Tienda.reponer(op, p.id, 10) == null && p.stock == 15, "no repone");
            Producto libre = vender(op, new ItemStack(Items.SAND), 3, 1, Producto.SIN_LIMITE, 0, "");
            comprobar("sin_limite".equals(Tienda.reponer(op, libre.id, 5)) && libre.sinLimite(), "repone uno sin límite");
            comprobar("no_hay".equals(Tienda.quitar(op, 987654321L)), "quita uno que no existe");
            comprobar("comision".equals(Tienda.ponerComision(op, 51)) && "comision".equals(Tienda.ponerComision(op, -1)), "pone una comisión mala");
            // un paquete a medias no hace nada
            comprobar(!PanelRed.despachar(op, Tienda.ID, "editar", buf(b -> b.writeVarLong(p.id))) && p.precio == 3, "un paquete a medias edita");
            // el tope de productos
            String antes = String.valueOf(Config.SERVIDOR.entero(Tienda.MAX_PRODUCTOS));
            Config.SERVIDOR.fijar(Tienda.MAX_PRODUCTOS, String.valueOf(d.cuantosProductos()));
            try {
                comprobar("lleno".equals(Tienda.anadir(op, 1, 1, 1, 0, "", true)), "pasa del máximo de productos");
            } finally {
                Config.SERVIDOR.fijar(Tienda.MAX_PRODUCTOS, antes);
            }
            // lo que hacen los admins queda en el registro de moderación con su autor
            comprobar(Tienda.ponerComision(op, 5) == null && Tienda.quitar(op, libre.id) == null, "no se puede");
            for (String tipo : List.of("tienda_anadir", "tienda_editar", "tienda_reponer", "tienda_quitar", "tienda_comision"))
                if (!tipo.equals("tienda_editar"))
                    comprobar(m.moderacion.stream().anyMatch(l -> l.contains(op.getGameProfile().getName() + ": " + tipo)),
                            "no queda en el registro de moderación: " + tipo + " en " + m.moderacion);
            comprobar(Tienda.editar(op, p.id, 4, 1, 5, 0, "", false) == null && m.moderacion.stream().anyMatch(l -> l.contains("tienda_editar")),
                    "editar no queda en el registro");
        });
        h.succeed();
    }

    /** Lo que se puede vender: con datos de admin, contenedores con algo dentro, pociones de admin u objetos de admin, no. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void elObjetoDeLaMano(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_mano", false);
        montar(h, Set.of(op), m -> {
            op.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            comprobar("mano".equals(Tienda.anadir(op, 1, 1, 1, 0, "", true)), "con la mano vacía añade algo");

            ItemStack atributos = new ItemStack(Items.STICK);
            CompoundTag mod = new CompoundTag();
            mod.putString("AttributeName", "generic.attack_damage");
            mod.putDouble("Amount", 1000);
            ListTag l = new ListTag();
            l.add(mod);
            atributos.getOrCreateTag().put("AttributeModifiers", l);
            ItemStack caja = new ItemStack(Items.SHULKER_BOX);
            CompoundTag dentro = new CompoundTag();
            dentro.putByte("Slot", (byte) 0);
            dentro.putString("id", "minecraft:diamond_block");
            dentro.putByte("Count", (byte) 64);
            ListTag items = new ListTag();
            items.add(dentro);
            caja.getOrCreateTagElement("BlockEntityTag").put("Items", items);
            ItemStack fuerte = new ItemStack(Items.DIAMOND_SWORD);
            CompoundTag ench = new CompoundTag();
            ench.putString("id", "minecraft:sharpness");
            ench.putShort("lvl", (short) 100);
            ListTag enchs = new ListTag();
            enchs.add(ench);
            fuerte.getOrCreateTag().put("Enchantments", enchs);
            ItemStack efectos = new ItemStack(Items.POTION);
            efectos.getOrCreateTag().put("CustomPotionEffects", new ListTag());
            ItemStack conCoords = new ItemStack(Items.CHEST);
            conCoords.getOrCreateTagElement("BlockEntityTag").putInt("x", 1);
            List<ItemStack> no = new ArrayList<>(List.of(new ItemStack(Items.COMMAND_BLOCK), new ItemStack(Items.ZOMBIE_SPAWN_EGG),
                    new ItemStack(Items.BARRIER), new ItemStack(Items.DEBUG_STICK), new ItemStack(Items.SPAWNER), new ItemStack(Items.STRUCTURE_BLOCK),
                    atributos, caja, fuerte, efectos, conCoords));
            String deAdmin = null;
            for (ResourceLocation r : BuiltInRegistries.POTION.keySet())
                if (Pociones.deAdmin(r.toString())) deAdmin = r.toString();
            comprobar(deAdmin != null, "no hay ninguna poción de admin para probar");
            ItemStack pocionAdmin = new ItemStack(Items.POTION);
            pocionAdmin.getOrCreateTag().put("Potion", StringTag.valueOf(deAdmin));
            no.add(pocionAdmin);
            int hay = DatosTienda.de(op.server).cuantosProductos();
            for (ItemStack x : no) {
                op.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, x);
                comprobar("objeto".equals(Tienda.anadir(op, 1, 1, 1, 0, "", true)), "se puede vender " + x + " " + x.getTag());
            }
            comprobar(DatosTienda.de(op.server).cuantosProductos() == hay, "se ha añadido algo que no vale");

            ItemStack nombrada = new ItemStack(Items.DIAMOND_PICKAXE);
            nombrada.setHoverName(Component.literal("La buena"));
            nombrada.enchant(Enchantments.BLOCK_EFFICIENCY, 5);
            nombrada.setDamageValue(10);
            for (ItemStack x : List.of(nombrada, new ItemStack(Items.SHULKER_BOX), PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING),
                    new ItemStack(Items.OAK_LOG, 32)))
                comprobar(vender(op, x, 5, 1, 3, 0, "") != null, "no se puede vender " + x);
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ datos

    /**
     * Los datos se guardan y se vuelven a leer igual, conservando lo que no se entiende (claves nuevas, productos y
     * pendientes de objetos que ya no existen); y con el archivo roto la tienda se cierra y no se escribe encima.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void datosSeConservan(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_datos", false), ana = jugador(h, "ana_datos", true);
        MinecraftServer s = servidor(h);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.LANTERN), 7, 1, 9, 2, "Luz");
            conSaldo(ana, 100);
            for (int i = 0; i < 35; i++) ana.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
            comprobar(pedir(m, ana, p, 1) == ResultadoCompra.PENDIENTES, "no compra");
            CompoundTag t = DatosTienda.de(s).save(new CompoundTag());
            t.putString("del_futuro", "hola");
            t.putInt("version", 99);
            ListTag productos = t.getList("productos", Tag.TAG_COMPOUND);
            for (Tag x : productos)
                if (((CompoundTag) x).getLong("id") == p.id) ((CompoundTag) x).putString("extra", "sí");
            CompoundTag raro = new CompoundTag();
            raro.putLong("id", 999_999L);
            CompoundTag objetoRaro = new CompoundTag();
            objetoRaro.putString("id", "otromod:cosa");
            objetoRaro.putByte("Count", (byte) 1);
            raro.put("objeto", objetoRaro);
            raro.putLong("precio", 5);
            raro.putInt("lote", 1);
            productos.add(raro);
            t.getCompound("pendientes").getList(ana.getUUID().toString(), Tag.TAG_COMPOUND).add(objetoRaro.copy());

            DatosTienda leida = DatosTienda.cargar(t);
            Producto q = leida.producto(p.id);
            comprobar(q != null && q.precio == 7 && q.stock == 8 && q.topeDia == 2 && q.categoria.equals("Luz") && q.objeto.is(Items.LANTERN),
                    "el producto no se lee igual");
            comprobar(leida.producto(999_999L) == null && leida.cuantosPendientes(ana.getUUID()) == 1 && leida.compradoHoy(ana.getUUID(), p.id, m.dia) == 1,
                    "no se leen bien los pendientes o el tope del día");
            CompoundTag otraVez = leida.save(new CompoundTag());
            comprobar(otraVez.getString("del_futuro").equals("hola") && otraVez.getInt("version") == 99, "se pierde lo del archivo que no se entiende");
            boolean extra = false, conservado = false;
            for (Tag x : otraVez.getList("productos", Tag.TAG_COMPOUND)) {
                extra |= ((CompoundTag) x).getString("extra").equals("sí");
                conservado |= ((CompoundTag) x).getLong("id") == 999_999L;
            }
            comprobar(extra && conservado, "se pierde lo que no se entiende de un producto, o el producto de un objeto que no existe");
            comprobar(otraVez.getCompound("pendientes").getList(ana.getUUID().toString(), Tag.TAG_COMPOUND).size() == 2,
                    "se pierde un pendiente de un objeto que no existe");

            // con el archivo roto: cerrada para comprar y para los admins
            DatosTienda.marcarRoto(s, true);
            try {
                comprobar(Tienda.comprar(ana, p.id, 1, 7, DatosTienda.de(s).comision(), 0) == ResultadoCompra.CERRADA, "con el archivo roto se compra");
                comprobar("permiso".equals(Tienda.editar(op, p.id, 1, 1, 1, 0, "", true)) && p.precio == 7, "con el archivo roto se edita");
                comprobar(DatosTienda.volcarYa(s), "con el archivo roto el volcado falla en vez de no hacer nada");
            } finally {
                DatosTienda.marcarRoto(s, false);
            }
            DatosTienda.de(s).pendientes(ana.getUUID()).clear();
            DatosTienda.de(s).cambiado();
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ la revisión

    private static final net.minecraft.world.InteractionHand MANO = net.minecraft.world.InteractionHand.MAIN_HAND;

    /** Un rango que da la sección Tienda (y nada más), con ese límite de creativo (ninguno si no se dan objetos). */
    private static Rango tendero(DatosAdmin da, String nombre, String... objetos) {
        Rango r = da.crear(nombre);
        comprobar(da.editar(r.id(), nombre, "", 12, List.of(Tienda.ID)), "no se edita el rango");
        if (objetos.length > 0) comprobar(da.limitar(r.id(), new LimiteCreativo(Set.of(), Set.of(objetos))), "no se limita el rango");
        return r;
    }

    private static FriendlyByteBuf datosCompra(long id, int unidades, long precio, int comision, long pedido) {
        return buf(b -> {
            b.writeVarLong(id);
            b.writeVarInt(unidades);
            b.writeVarLong(precio);
            b.writeVarInt(comision);
            b.writeLong(pedido);
        });
    }

    /** A1: sin creativo para ese objeto, un tendero no puede poner ni cambiar nada que mueva dinero; con él, solo lo que su rango da. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void elTenderoNoImprimeDinero(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_dinero", false), ayu = jugador(h, "ayu_dinero", false), ana = jugador(h, "ana_dinero", true);
        DatosAdmin da = DatosAdmin.de(servidor(h));
        montar(h, Set.of(op), m -> {
            Rango sin = tendero(da, "Sin creativo (prueba)");
            Rango con = tendero(da, "Con creativo (prueba)", "minecraft:coal", "minecraft:emerald_block");
            DatosTienda d = DatosTienda.de(op.server);
            try {
                comprobar(da.asignar(ayu.getUUID(), sin.id()), "no se asigna el rango");
                int hay = d.cuantosProductos();
                ayu.setItemInHand(MANO, new ItemStack(Items.EMERALD_BLOCK));
                comprobar("objeto".equals(Tienda.anadir(ayu, 1, 1, Producto.SIN_LIMITE, 0, "", true)), "un tendero sin creativo vende un bloque de esmeralda");
                PanelRed.despachar(ayu, Tienda.ID, "anadir", datos(1, 1, Producto.SIN_LIMITE, 0, "", true));
                comprobar(d.cuantosProductos() == hay, "por el paquete, un tendero sin creativo vende un bloque de esmeralda");

                comprobar(da.asignar(ayu.getUUID(), con.id()), "no se asigna el rango");
                ayu.setItemInHand(MANO, new ItemStack(Items.DIAMOND_BLOCK));
                comprobar("objeto".equals(Tienda.anadir(ayu, 50, 1, 5, 0, "", true)), "vende algo que su rango no tiene");
                ayu.setItemInHand(MANO, new ItemStack(Items.EMERALD_BLOCK));
                comprobar("precio".equals(Tienda.anadir(ayu, 8, 1, 5, 0, "", true)), "vende un bloque de esmeralda por menos de 9");
                comprobar(Tienda.anadir(ayu, 9, 1, 5, 0, "", true) == null, "no vende un bloque de esmeralda por 9");
                ayu.setItemInHand(MANO, new ItemStack(Items.COAL));
                comprobar(Tienda.anadir(ayu, 2, 1, 5, 0, "", true) == null, "no vende lo que su rango tiene");

                // un producto que no es suyo: no le cambia el precio, pero sí puede reponerlo y ocultarlo
                Producto ajeno = vender(op, new ItemStack(Items.DIAMOND_SWORD), 10, 1, 5, 0, "");
                comprobar("objeto".equals(Tienda.editar(ayu, ajeno.id, 1, 1, 5, 0, "", true)) && ajeno.precio == 10, "le cambia el precio a un objeto que no tiene");
                comprobar("objeto".equals(Tienda.editar(ayu, ajeno.id, 10, 5, 5, 0, "", true)) && ajeno.lote == 1, "le cambia el lote a un objeto que no tiene");
                comprobar(Tienda.reponer(ayu, ajeno.id, 5) == null && ajeno.stock == 10, "no puede reponer");
                comprobar(Tienda.editar(ayu, ajeno.id, 10, 1, 10, 0, "", false) == null && !ajeno.visible, "no puede ocultarlo");
                comprobar("objeto".equals(Tienda.editar(ayu, ajeno.id, 10, 1, 10, 0, "", true)) && !ajeno.visible, "lo vuelve a mostrar");

                // el dinero nunca baja de su valor, ni para un op
                op.setItemInHand(MANO, new ItemStack(Items.EMERALD_BLOCK));
                comprobar("precio".equals(Tienda.anadir(op, 8, 1, 5, 0, "", true)), "un op vende un bloque de esmeralda por menos de 9");
                op.setItemInHand(MANO, new ItemStack(Items.EMERALD));
                comprobar(Tienda.anadir(op, 1, 1, 5, 0, "", true) == null, "no vende una esmeralda por 1");
                // una esmeralda con nombre no es dinero para el banco
                ItemStack nombrada = new ItemStack(Items.EMERALD);
                nombrada.setHoverName(Component.literal("Esmeralda de colección"));
                op.setItemInHand(MANO, nombrada);
                comprobar(Tienda.anadir(op, 1, 1, 5, 0, "", true) == null, "una esmeralda con nombre se trata como dinero");

                // un producto de dinero que ya estuviera a un precio bajo (datos de antes) no se vende
                Producto bloque = vender(op, new ItemStack(Items.EMERALD_BLOCK), 9, 1, 50, 0, "");
                bloque.precio = 1;
                conSaldo(ana, 100);
                comprobar(pedir(m, ana, bloque, 4) != ResultadoCompra.HECHO && saldo(ana) == 100 && cuantos(ana, Items.EMERALD_BLOCK) == 0,
                        "se compra dinero por menos de lo que vale");
            } finally {
                da.asignar(ayu.getUUID(), "");
                da.borrar(sin.id());
                da.borrar(con.id());
            }
        });
        h.succeed();
    }

    /** M1: editar no toca el stock aunque el formulario trajera el viejo (para eso está reponer). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void editarNoPisaElStock(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_pisa", false), ana = jugador(h, "ana_pisa", true);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.APPLE), 5, 1, 10, 0, "");
            conSaldo(ana, 100);
            // el admin abre el formulario (stock 10) y mientras alguien compra 3
            comprobar(pedir(m, ana, p, 3) == ResultadoCompra.HECHO && p.stock == 7, "no compra");
            comprobar(Tienda.editar(op, p.id, 6, 1, 10, 0, "", true) == null, "no edita");
            comprobar(p.precio == 6 && p.stock == 7, "editar pisa el stock con el valor viejo: " + p.stock);
            comprobar(PanelRed.despachar(op, Tienda.ID, "editar", conId(p.id, datos(7, 1, 10, 0, "", true))) && p.precio == 7 && p.stock == 7,
                    "editar por el paquete pisa el stock: " + p.stock);
            comprobar(Tienda.reponer(op, p.id, 4) == null && p.stock == 11, "reponer ya no funciona");
        });
        h.succeed();
    }

    /** M2: lo ya pagado se recoge siempre, aunque la tienda esté cerrada en la configuración (no si su archivo está roto). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void recogerConLaTiendaCerrada(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_cerrada", false), ana = jugador(h, "ana_cerrada", true);
        MinecraftServer s = servidor(h);
        montar(h, Set.of(op), m -> {
            Producto perlas = vender(op, new ItemStack(Items.ENDER_PEARL), 1, 16, Producto.SIN_LIMITE, 0, "");
            conSaldo(ana, 1000);
            for (int i = 0; i < 35; i++) ana.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
            ana.getInventory().setItem(0, ItemStack.EMPTY);
            comprobar(pedir(m, ana, perlas, 64) == ResultadoCompra.PENDIENTES && pendientes(ana, Items.ENDER_PEARL) == 48, "no deja pendientes");
            for (int i = 0; i < 35; i++) ana.getInventory().setItem(i, ItemStack.EMPTY);
            Config.SERVIDOR.fijar(Tienda.ACTIVA, "false");
            try {
                comprobar(pedir(m, ana, perlas, 16) == ResultadoCompra.CERRADA, "con la tienda cerrada compra");
                DatosTienda.marcarRoto(s, true);
                try {
                    comprobar(Tienda.recoger(ana) == 0 && pendientes(ana, Items.ENDER_PEARL) == 48, "con el archivo roto recoge");
                } finally {
                    DatosTienda.marcarRoto(s, false);
                }
                comprobar(Tienda.recoger(ana) == 48 && cuantos(ana, Items.ENDER_PEARL) == 48 && pendientes(ana, Items.ENDER_PEARL) == 0,
                        "con la tienda cerrada no se puede recoger lo que ya se pagó");
            } finally {
                Config.SERVIDOR.fijar(Tienda.ACTIVA, "true");
            }
        });
        h.succeed();
    }

    /**
     * M3: el historial tiene tope global y por comprador, y el resumen del día no depende de lo que quede en él: un jugador
     * no puede vaciar con compras baratas lo que los demás compraron.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void elHistorialNoSeVaciaConCompras(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_historial", false), ana = jugador(h, "ana_historial", true), beto = jugador(h, "beto_historial", true);
        MinecraftServer s = servidor(h);
        String porJugador = "tienda.historial_por_jugador";
        int hmax = Config.SERVIDOR.entero(Tienda.HISTORIAL), pj = Config.SERVIDOR.entero(porJugador);
        montar(h, Set.of(op), m -> {
            Config.SERVIDOR.fijar(Tienda.HISTORIAL, "50");
            Config.SERVIDOR.fijar(porJugador, "10");
            try {
                DatosTienda d = DatosTienda.de(s);
                Producto p = vender(op, new ItemStack(Items.APPLE), 1, 1, Producto.SIN_LIMITE, 0, "");
                conSaldo(ana, 1000);
                conSaldo(beto, 1000);
                for (int i = 0; i < 2; i++) {
                    Tienda.reiniciarTopes();
                    comprobar(pedir(m, beto, p, 1) == ResultadoCompra.HECHO, "beto no compra");
                }
                long[] antes = Tienda.resumenDelDia(d);
                for (int i = 0; i < 25; i++) {
                    Tienda.reiniciarTopes();
                    comprobar(pedir(m, ana, p, 1) == ResultadoCompra.HECHO, "ana no compra");
                }
                comprobar(ventasDe(ana) <= 10, "una persona llena el historial con " + ventasDe(ana) + " compras");
                comprobar(ventasDe(beto) == 2, "las compras de otro se pierden: " + ventasDe(beto));
                long[] dia = Tienda.resumenDelDia(d);
                comprobar(dia[0] - antes[0] == 25 && dia[1] - antes[1] == 25, "el resumen del día depende del historial recortado: " + (dia[0] - antes[0])
                        + " ventas, " + (dia[1] - antes[1]) + " cobrado");
                // el tope global
                Config.SERVIDOR.fijar(porJugador, "10000");
                for (int i = 0; i < 60; i++) {
                    Tienda.reiniciarTopes();
                    comprobar(pedir(m, ana, p, 1) == ResultadoCompra.HECHO, "ana no compra");
                }
                comprobar(d.ventas().size() <= 50, "el historial pasa del tope: " + d.ventas().size());
                comprobar(Tienda.resumenDelDia(d)[0] - antes[0] == 85, "el resumen no cuenta todo: " + (Tienda.resumenDelDia(d)[0] - antes[0]));
            } finally {
                Config.SERVIDOR.fijar(Tienda.HISTORIAL, String.valueOf(hmax));
                Config.SERVIDOR.fijar(porJugador, String.valueOf(pj));
            }
        });
        h.succeed();
    }

    /** Los compradores que lleva un paquete «ventas» del panel. */
    private static List<String> compradores(Envio e) {
        FriendlyByteBuf b = e.datos();
        b.readVarInt();
        b.readVarLong();
        b.readVarLong();
        b.readVarLong();
        b.readVarLong();
        b.readBoolean();
        b.readBoolean();
        int n = b.readVarInt();
        List<String> l = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            b.readVarLong();
            b.readLong();
            l.add(b.readUtf());
            b.readUtf();
            b.readUtf();
            b.readVarInt();
            b.readVarLong();
            b.readVarLong();
        }
        return l;
    }

    private static List<String> pedirVentas(Montaje m, ServerPlayer j) {
        int antes = m.panel.size();
        PanelRed.despachar(j, Tienda.ID, "pedir_ventas", buf(b -> b.writeLong(Long.MAX_VALUE)));
        List<String> l = new ArrayList<>();
        for (Envio e : m.panel.subList(antes, m.panel.size()))
            if (e.a().equals(j.getUUID()) && e.tipo().equals("ventas")) l.addAll(compradores(e));
        return l;
    }

    /** M4: «Ventas» no delata a quien compra en vanish a quien no puede verle, y mirarlas queda en «Lecturas». */
    @GameTest(template = EMPTY_STRUCTURE)
    public void ventasYVanish(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_ventas", false), ana = jugador(h, "ana_ventas", true), ayu = jugador(h, "ayu_ventas", false);
        DatosAdmin da = DatosAdmin.de(servidor(h));
        montar(h, Set.of(op), m -> {
            Rango r = tendero(da, "Tendero ventas (prueba)");
            try {
                comprobar(da.asignar(ayu.getUUID(), r.id()), "no se asigna el rango");
                Producto p = vender(op, new ItemStack(Items.COOKIE), 1, 1, 100, 0, "");
                conSaldo(ana, 100);
                Panel.esOp = Set.of(op, ana)::contains;
                comprobar(Vanish.poner(ana, true), "no se puede poner en vanish");
                try {
                    comprobar(pedir(m, ana, p, 1) == ResultadoCompra.HECHO, "en vanish no compra");
                    String nombre = ana.getGameProfile().getName();
                    comprobar(!pedirVentas(m, ayu).contains(nombre), "un tendero sin vanish ve quién compra en vanish");
                    long lecturas = m.moderacion.stream().filter(l -> l.contains("ver_banco")).count();
                    comprobar(pedirVentas(m, op).contains(nombre), "un op no ve quién compra en vanish");
                    comprobar(m.moderacion.stream().filter(l -> l.contains("ver_banco")).count() == lecturas + 1
                            && m.moderacion.stream().anyMatch(l -> l.contains(op.getGameProfile().getName() + ": ver_banco")),
                            "mirar las ventas no queda en las lecturas: " + m.moderacion);
                } finally {
                    Vanish.poner(ana, false);
                    Panel.esOp = Set.of(op)::contains;
                }
            } finally {
                da.asignar(ayu.getUUID(), "");
                da.borrar(r.id());
            }
        });
        h.succeed();
    }

    /** M5: un nombre larguísimo y con saltos de línea no falsifica líneas del registro ni se lo come, y el detalle de editar cabe. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void nombresLargosNoFalsificanElRegistro(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_nombre", false), ana = jugador(h, "ana_nombre", true);
        montar(h, Set.of(op), m -> {
            ItemStack espada = new ItemStack(Items.IRON_SWORD);
            espada.setHoverName(Component.literal("Espada\n[Moderación] admin: ver_banco " + "x".repeat(600)));
            Producto p = vender(op, espada, 5, 1, 10, 0, "Armas");
            String nombre = Tienda.nombre(p.objeto);
            comprobar(nombre.length() <= 40 && nombre.indexOf('\n') < 0, "el nombre no se limpia ni se corta: " + nombre.length());
            conSaldo(ana, 100);
            comprobar(pedir(m, ana, p, 1) == ResultadoCompra.HECHO, "no compra");
            comprobar(Tienda.editar(op, p.id, 6, 1, 10, 0, "Armas", true) == null, "no edita");
            Venta v = DatosTienda.de(op.server).ventas(x -> x.comprador().equals(ana.getUUID()), Long.MAX_VALUE, 1).get(0);
            comprobar(v.nombre().length() <= 40 && v.nombre().indexOf('\n') < 0, "el nombre de la venta no se limpia: " + v.nombre().length());
            for (String linea : m.registro) comprobar(linea.indexOf('\n') < 0, "una línea del registro tiene un salto de línea");
            for (String linea : m.moderacion) comprobar(linea.indexOf('\n') < 0, "una línea de moderación tiene un salto de línea");
            comprobar(m.moderacion.stream().anyMatch(l -> l.contains("tienda_editar") && l.contains("→") && l.contains("6 c/u")),
                    "el detalle de editar se corta antes de llegar al cambio: " + m.moderacion);
            Banco.historial(ana.server, ana.getUUID(), Long.MAX_VALUE, 1).forEach(mov -> comprobar(mov.concepto().indexOf('\n') < 0, "salto en el banco"));
        });
        h.succeed();
    }

    /** B1: un precio enorme que venga del archivo se acota, y precio por unidades que desborda no cobra ni regala nada. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void preciosEnormes(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_enorme", false), ana = jugador(h, "ana_enorme", true);
        montar(h, Set.of(op), m -> {
            CompoundTag t = new Producto(1, new ItemStack(Items.STONE), 5, 1, 5, 0, "", true, 0, "x").guardar();
            t.putLong("precio", Long.MAX_VALUE);
            Producto q = Producto.cargar(t);
            comprobar(q == null || q.precio <= 1_000_000_000L, "un precio enorme del archivo no se acota: " + (q == null ? "" : q.precio));
            Producto p = vender(op, new ItemStack(Items.STONE), 1000, 1, 100, 0, "");
            p.precio = Long.MAX_VALUE / 2;
            conSaldo(ana, 1000);
            ResultadoCompra r = pedir(m, ana, p, 3);
            comprobar(r == ResultadoCompra.CANTIDAD && saldo(ana) == 1000 && cuantos(ana, Items.STONE) == 0 && ventasDe(ana) == 0,
                    "un precio que desborda cobra o regala: " + r + ", saldo " + saldo(ana));
        });
        h.succeed();
    }

    /** B2: repetir un pedido contesta con la venta de ese pedido, no con la última del jugador. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void repetirUnPedidoContestaConSuVenta(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_pedido", false), ana = jugador(h, "ana_pedido", true);
        montar(h, Set.of(op), m -> {
            Producto a = vender(op, new ItemStack(Items.GOLDEN_APPLE), 10, 1, 10, 0, "");
            Producto b = vender(op, new ItemStack(Items.COOKIE), 1, 1, 10, 0, "");
            conSaldo(ana, 100);
            Respuesta primera = detalle(m, ana, a.id, 2, 10, 0, 900L);
            comprobar(primera.r() == ResultadoCompra.HECHO && primera.unidades() == 2 && primera.total() == 20, "no compra: " + primera);
            comprobar(detalle(m, ana, b.id, 1, 1, 0, 901L).r() == ResultadoCompra.HECHO, "no compra lo segundo");
            Respuesta otra = detalle(m, ana, a.id, 2, 10, 0, 900L);
            comprobar(otra.r() == ResultadoCompra.HECHO && otra.unidades() == 2 && otra.total() == 20, "repetir el pedido no contesta con su venta: " + otra);
            comprobar(saldo(ana) == 79 && cuantos(ana, Items.GOLDEN_APPLE) == 2, "repetir el pedido cobra otra vez");
        });
        h.succeed();
    }

    /** B4: la comisión se redondea hacia arriba en cada compra: con un 1 % o un 50 % hasta un precio de 1 paga comisión. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void comisionEnLosExtremos(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_extremos", false), ana = jugador(h, "ana_extremos", true);
        montar(h, Set.of(op), m -> {
            comprobar(Tienda.comision(1, 1) == 1 && Tienda.comision(1, 50) == 1 && Tienda.comision(3, 50) == 2 && Tienda.comision(100, 1) == 1
                    && Tienda.comision(101, 1) == 2 && Tienda.comision(100, 50) == 50, "la comisión no redondea hacia arriba");
            Producto p = vender(op, new ItemStack(Items.STICK), 1, 1, Producto.SIN_LIMITE, 0, "");
            conSaldo(ana, 1000);
            long recaudado = DatosTienda.de(op.server).recaudado();
            comprobar(Tienda.ponerComision(op, 1) == null, "no pone el 1 %");
            comprobar(pedir(m, ana, p, 1) == ResultadoCompra.HECHO && saldo(ana) == 998, "precio 1 con un 1 % no cobra 2: " + saldo(ana));
            comprobar(pedir(m, ana, p, 10) == ResultadoCompra.HECHO && saldo(ana) == 998 - 11, "10 con un 1 % no cobra 11: " + saldo(ana));
            comprobar(Tienda.ponerComision(op, 50) == null, "no pone el 50 %");
            comprobar(pedir(m, ana, p, 1) == ResultadoCompra.HECHO && saldo(ana) == 987 - 2, "precio 1 con un 50 % no cobra 2: " + saldo(ana));
            comprobar(pedir(m, ana, p, 3) == ResultadoCompra.HECHO && saldo(ana) == 985 - 5, "3 con un 50 % no cobra 5: " + saldo(ana));
            comprobar(DatosTienda.de(op.server).recaudado() == recaudado + 1 + 1 + 1 + 2, "lo recaudado no suma lo de cada compra");
        });
        h.succeed();
    }

    /** B5: un stock que no es múltiplo del lote no se admite (quedaría un resto que nadie puede comprar). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void elStockEsMultiploDelLote(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_multiplo", false);
        montar(h, Set.of(op), m -> {
            op.setItemInHand(MANO, new ItemStack(Items.STONE));
            int hay = DatosTienda.de(op.server).cuantosProductos();
            comprobar("stock_lote".equals(Tienda.anadir(op, 1, 4, 6, 0, "", true)) && DatosTienda.de(op.server).cuantosProductos() == hay,
                    "se pone a la venta un stock que no es múltiplo del lote");
            Producto p = vender(op, new ItemStack(Items.STONE), 1, 4, 8, 0, "");
            comprobar("stock_lote".equals(Tienda.reponer(op, p.id, 3)) && p.stock == 8, "repone un resto que no es múltiplo del lote");
            comprobar(Tienda.reponer(op, p.id, 4) == null && p.stock == 12, "no repone un lote");
            comprobar("stock_lote".equals(Tienda.editar(op, p.id, 1, 5, 12, 0, "", true)) && p.lote == 4, "cambia el lote dejando un resto que no se puede vender");
            comprobar(Tienda.editar(op, p.id, 1, 6, 12, 0, "", true) == null && p.lote == 6, "no cambia a un lote que sí divide el stock");
        });
        h.succeed();
    }

    /** B6: 300 objetos que no se apilan no dicen «recoge lo pendiente» si no hay nada pendiente; con pendientes de verdad, sí. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void demasiadasPilasNoDicenRecoge(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_pilas", false), ana = jugador(h, "ana_pilas", true);
        montar(h, Set.of(op), m -> {
            Config.SERVIDOR.fijar(Tienda.MAX_POR_COMPRA, "400");
            try {
                Producto p = vender(op, new ItemStack(Items.WOODEN_SWORD), 1, 1, Producto.SIN_LIMITE, 0, "");
                conSaldo(ana, 1000);
                ResultadoCompra r = pedir(m, ana, p, 300);
                comprobar(r != ResultadoCompra.LLENO && r.name().equals("DEMASIADO") && saldo(ana) == 1000 && cuantos(ana, Items.WOODEN_SWORD) == 0,
                        "300 espadas sin nada pendiente dicen: " + r);
                comprobar(pedir(m, ana, p, 200) == ResultadoCompra.PENDIENTES, "200 espadas no se compran");
                comprobar(pedir(m, ana, p, 200) == ResultadoCompra.LLENO, "con pendientes de verdad no dice que recoja");
                DatosTienda.de(op.server).pendientes(ana.getUUID()).clear();
                DatosTienda.de(op.server).cambiado();
            } finally {
                Config.SERVIDOR.fijar(Tienda.MAX_POR_COMPRA, "64");
            }
        });
        h.succeed();
    }

    /** B7: los topes de días pasados no se quedan para siempre en memoria ni en el archivo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void losTopesViejosSeOlvidan(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_viejos", false), ana = jugador(h, "ana_viejos", true), beto = jugador(h, "beto_viejos", true);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.APPLE), 1, 1, Producto.SIN_LIMITE, 5, "");
            conSaldo(ana, 100);
            conSaldo(beto, 100);
            comprobar(pedir(m, ana, p, 1) == ResultadoCompra.HECHO, "ana no compra");
            comprobar(DatosTienda.de(op.server).save(new CompoundTag()).getCompound("hoy").contains(ana.getUUID().toString()), "no se apunta el tope de hoy");
            m.dia++;
            Tienda.reiniciarTopes();
            comprobar(pedir(m, beto, p, 1) == ResultadoCompra.HECHO, "beto no compra");
            CompoundTag hoy = DatosTienda.de(op.server).save(new CompoundTag()).getCompound("hoy");
            comprobar(!hoy.contains(ana.getUUID().toString()) && hoy.contains(beto.getUUID().toString()), "el tope de un día pasado sigue guardado");
        });
        h.succeed();
    }

    /** B8: en el historial del banco una compra de la tienda es una «compra», no un «ajuste del banco». */
    @GameTest(template = EMPTY_STRUCTURE)
    public void elBancoApuntaLaCompra(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_banco", false), ana = jugador(h, "ana_banco", true);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.BREAD), 3, 1, 10, 0, "");
            conSaldo(ana, 100);
            comprobar(pedir(m, ana, p, 2) == ResultadoCompra.HECHO, "no compra");
            Movimiento mov = Banco.historial(ana.server, ana.getUUID(), Long.MAX_VALUE, 1).get(0);
            comprobar(mov.tipo().equals("compra") && mov.cantidad() == -6 && mov.concepto().startsWith("Tienda"), "el banco no apunta una compra: " + mov);
        });
        h.succeed();
    }

    /** B9: la lista del panel con 40 productos de datos grandes cabe en un paquete (1 MiB), y lo que no cabe no se pone a la venta. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void laListaDelPanelCabeEnUnPaquete(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_tamano", false);
        montar(h, Set.of(op), m -> {
            ItemStack enorme = new ItemStack(Items.DIAMOND_SWORD);
            enorme.setHoverName(Component.literal("n".repeat(900)));
            ListTag lore = new ListTag();
            for (int i = 0; i < 32; i++) lore.add(StringTag.valueOf("{\"text\":\"" + "l".repeat(900) + "\"}"));
            enorme.getOrCreateTagElement("display").put("Lore", lore);
            op.setItemInHand(MANO, enorme);
            String primero = Tienda.anadir(op, 1, 1, 5, 0, "", true);
            for (int i = 1; i < 40; i++) {
                ItemStack otra = enorme.copy();
                otra.setHoverName(Component.literal(i + "n".repeat(900)));
                op.setItemInHand(MANO, otra);
                Tienda.anadir(op, 1, 1, 5, 0, "", true);
            }
            comprobar("objeto".equals(primero), "se pone a la venta un objeto de decenas de miles de bytes: " + primero);
            // los grandes pero razonables sí, hasta llenar una página
            for (int i = 0; i < 40; i++) {
                ItemStack mediana = new ItemStack(Items.DIAMOND_SWORD);
                mediana.setHoverName(Component.literal(i + "m".repeat(800)));
                ListTag poco = new ListTag();
                for (int k = 0; k < 6; k++) poco.add(StringTag.valueOf("{\"text\":\"" + "p".repeat(300) + "\"}"));
                mediana.getOrCreateTagElement("display").put("Lore", poco);
                op.setItemInHand(MANO, mediana);
                Tienda.anadir(op, 1, 1, 5, 0, "", true);
            }
            int antes = m.panel.size();
            comprobar(PanelRed.despachar(op, Tienda.ID, "pedir_lista", buf(b -> b.writeVarLong(0))), "no atiende la lista");
            int mayor = 0;
            for (Envio e : m.panel.subList(antes, m.panel.size()))
                if (e.tipo().equals("lista")) mayor = Math.max(mayor, e.bytes());
            comprobar(mayor > 0 && mayor < 1_000_000, "la lista del panel mide " + mayor + " bytes");
        });
        h.succeed();
    }

    /** Lo que se compra con datos (nombre, encantamientos) pasa por «Pendientes», por el disco y por recogerlo sin perder nada. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void losDatosDelObjetoSobrevivenALosPendientes(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_nbt", false), ana = jugador(h, "ana_nbt", true);
        MinecraftServer s = servidor(h);
        montar(h, Set.of(op), m -> {
            ItemStack hacha = new ItemStack(Items.DIAMOND_AXE);
            hacha.enchant(Enchantments.SHARPNESS, 4);
            hacha.enchant(Enchantments.UNBREAKING, 2);
            hacha.setHoverName(Component.literal("La del abuelo"));
            hacha.setDamageValue(7);
            Producto p = vender(op, hacha, 20, 1, 5, 0, "");
            conSaldo(ana, 100);
            for (int i = 0; i < 35; i++) ana.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
            comprobar(pedir(m, ana, p, 1) == ResultadoCompra.PENDIENTES, "no deja pendiente");
            Banco.alFinalDelTic(s);
            DatosTienda leida = DatosTienda.cargar(enDisco(DatosTienda.archivo(s)));
            ItemStack enDisco = leida.pendientes(ana.getUUID()).get(0);
            comprobar(ItemStack.isSameItemSameTags(enDisco, hacha) && enDisco.getCount() == 1, "el objeto pendiente pierde sus datos al pasar por el disco");
            comprobar(ItemStack.isSameItemSameTags(DatosTienda.cargar(DatosTienda.de(s).save(new CompoundTag())).pendientes(ana.getUUID()).get(0), hacha),
                    "el objeto pendiente pierde sus datos al guardarse");
            for (int i = 0; i < 35; i++) ana.getInventory().setItem(i, ItemStack.EMPTY);
            comprobar(Tienda.recoger(ana) == 1, "no recoge");
            ItemStack recogida = ItemStack.EMPTY;
            for (ItemStack x : ana.getInventory().items)
                if (x.is(Items.DIAMOND_AXE)) recogida = x;
            comprobar(ItemStack.isSameItemSameTags(recogida, hacha) && recogida != p.objeto, "al recoger se pierden los datos o se entrega el original");
        });
        h.succeed();
    }

    /** Un admin congelado no toca la tienda desde el panel (sí puede mirarla). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void unAdminCongeladoNoToca(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_congelado", false);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.IRON_INGOT), 10, 1, 5, 0, "");
            Predicate<ServerPlayer> antes = PanelRed.bloqueado;
            PanelRed.bloqueado = antes.or(x -> x == op);
            try {
                int hay = DatosTienda.de(op.server).cuantosProductos(), comision = DatosTienda.de(op.server).comision();
                op.setItemInHand(MANO, new ItemStack(Items.COAL));
                comprobar(!PanelRed.despachar(op, Tienda.ID, "anadir", datos(2, 1, 5, 0, "", true)), "congelado añade");
                comprobar(!PanelRed.despachar(op, Tienda.ID, "editar", conId(p.id, datos(1, 1, 5, 0, "", true))), "congelado edita");
                comprobar(!PanelRed.despachar(op, Tienda.ID, "reponer", buf(b -> {
                    b.writeVarLong(p.id);
                    b.writeVarInt(5);
                })), "congelado repone");
                comprobar(!PanelRed.despachar(op, Tienda.ID, "quitar", buf(b -> b.writeVarLong(p.id))), "congelado quita");
                comprobar(!PanelRed.despachar(op, Tienda.ID, "comision", buf(b -> b.writeVarInt(20))), "congelado pone la comisión");
                comprobar(p.precio == 10 && p.stock == 5 && DatosTienda.de(op.server).cuantosProductos() == hay && DatosTienda.de(op.server).comision() == comision,
                        "un congelado ha cambiado algo");
                comprobar(PanelRed.despachar(op, Tienda.ID, "pedir_lista", buf(b -> b.writeVarLong(0))), "un congelado no puede mirar");
            } finally {
                PanelRed.bloqueado = antes;
            }
        });
        h.succeed();
    }

    /** Los tres interruptores: {@code tienda.activa}, {@code movil.tienda.activa} y {@code panel.tienda.activa}. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void losInterruptoresApagan(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_interruptor", false), ana = jugador(h, "ana_interruptor", true);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.BREAD), 2, 1, 10, 0, "");
            conSaldo(ana, 100);
            Config.SERVIDOR.fijar(Tienda.ACTIVA, "false");
            try {
                comprobar(pedir(m, ana, p, 1) == ResultadoCompra.CERRADA && saldo(ana) == 100, "con la tienda cerrada compra");
                op.setItemInHand(MANO, new ItemStack(Items.COAL));
                comprobar("permiso".equals(Tienda.anadir(op, 1, 1, 5, 0, "", true)) && "permiso".equals(Tienda.reponer(op, p.id, 5)) && p.stock == 10,
                        "con la tienda cerrada se toca desde el panel");
            } finally {
                Config.SERVIDOR.fijar(Tienda.ACTIVA, "true");
            }
            Config.SERVIDOR.fijar("movil.tienda.activa", "false");
            try {
                comprobar(!MovilRed.despachar(ana, Tienda.APP.id(), "comprar", datosCompra(p.id, 1, 2, 0, 4242)) && saldo(ana) == 100 && p.stock == 10,
                        "con la app apagada se compra");
            } finally {
                Config.SERVIDOR.fijar("movil.tienda.activa", "true");
            }
            Config.SERVIDOR.fijar("panel.tienda.activa", "false");
            try {
                comprobar(!PanelRed.despachar(op, Tienda.ID, "reponer", buf(b -> {
                    b.writeVarLong(p.id);
                    b.writeVarInt(5);
                })) && p.stock == 10, "con la sección apagada se repone");
            } finally {
                Config.SERVIDOR.fijar("panel.tienda.activa", "true");
            }
            comprobar(MovilRed.despachar(ana, Tienda.APP.id(), "comprar", datosCompra(p.id, 1, 2, 0, 4243)) && p.stock == 9, "no vuelve a comprar");
        });
        h.succeed();
    }

    /** Quitar un producto con pendientes de alguien: lo pendiente se sigue pudiendo recoger y el producto ya no se compra. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void quitarConPendientes(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_quita", false), ana = jugador(h, "ana_quita", true);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.ENDER_PEARL), 1, 16, Producto.SIN_LIMITE, 0, "");
            conSaldo(ana, 1000);
            for (int i = 0; i < 35; i++) ana.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
            comprobar(pedir(m, ana, p, 32) == ResultadoCompra.PENDIENTES && pendientes(ana, Items.ENDER_PEARL) == 32, "no deja pendientes");
            comprobar(Tienda.quitar(op, p.id) == null, "no quita");
            comprobar(pendientes(ana, Items.ENDER_PEARL) == 32, "quitar el producto borra lo pendiente");
            for (int i = 0; i < 35; i++) ana.getInventory().setItem(i, ItemStack.EMPTY);
            comprobar(pedir(m, ana, p.id, 16, 1, 0, m.pedido++) == ResultadoCompra.NO_HAY, "compra un producto quitado");
            comprobar(Tienda.recoger(ana) == 32 && cuantos(ana, Items.ENDER_PEARL) == 32, "no puede recoger lo de un producto quitado");
        });
        h.succeed();
    }

    /** B3: si algo lanza después de cobrar, se deshace todo (stock, tope, inventario, historial) y se devuelve el dinero. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void siFallaDespuesDeCobrarSeDevuelve(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_reembolso", false), ana = jugador(h, "ana_reembolso", true);
        MinecraftServer s = servidor(h);
        montar(h, Set.of(op), m -> {
            Producto p = vender(op, new ItemStack(Items.DIAMOND_SWORD), 10, 1, 5, 3, "");
            comprobar(Tienda.ponerComision(op, 10) == null, "no pone la comisión");
            conSaldo(ana, 100);
            ana.getInventory().setItem(0, new ItemStack(Items.DIRT, 5));
            DatosTienda d = DatosTienda.de(s);
            long recaudado = d.recaudado();
            long[] resumen = Tienda.resumenDelDia(d);
            Tienda.trasCobrar = () -> {
                throw new IllegalStateException("fallo de prueba");
            };
            try {
                comprobar(pedir(m, ana, p, 2) == ResultadoCompra.ERROR, "una compra que falla no dice que ha fallado");
            } finally {
                Tienda.trasCobrar = () -> {};
            }
            comprobar(saldo(ana) == 100, "no se devuelve el dinero: " + saldo(ana));
            comprobar(p.stock == 5 && d.compradoHoy(ana.getUUID(), p.id, m.dia) == 0, "no se deshace el stock o el tope del día");
            comprobar(cuantos(ana, Items.DIAMOND_SWORD) == 0 && cuantos(ana, Items.DIRT) == 5 && d.cuantosPendientes(ana.getUUID()) == 0,
                    "no se deshace la entrega");
            comprobar(ventasDe(ana) == 0 && d.recaudado() == recaudado && Tienda.resumenDelDia(d)[0] == resumen[0], "queda apuntada una venta que no ha sido");
            // en el historial del banco: el cobro y su devolución
            List<Movimiento> mov = Banco.historial(s, ana.getUUID(), Long.MAX_VALUE, 2);
            comprobar(mov.get(0).cantidad() == 22 && mov.get(1).cantidad() == -22, "el banco no apunta el cobro y la devolución: " + mov);
            // y la siguiente compra va bien
            comprobar(pedir(m, ana, p, 2) == ResultadoCompra.HECHO && saldo(ana) == 78 && p.stock == 3, "tras el fallo ya no se puede comprar");
        });
        h.succeed();
    }
}
