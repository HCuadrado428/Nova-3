package com.nova3.client.prueba;

import com.nova3.banco.Banco;
import com.nova3.client.admin.PanelCliente;
import com.nova3.client.admin.PanelScreen;
import com.nova3.client.movil.AppCliente;
import com.nova3.client.movil.AppsCliente;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.MovilScreen;
import com.nova3.client.tienda.TiendaCliente;
import com.nova3.client.tienda.VistaComprar;
import com.nova3.client.tienda.VistaTienda;
import com.nova3.client.tienda.VistaTiendaPanel;
import com.nova3.movil.Movil;
import com.nova3.movil.MovilItem;
import com.nova3.tienda.DatosTienda;
import com.nova3.tienda.Producto;
import com.nova3.tienda.ResultadoCompra;
import com.nova3.tienda.Tienda;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

import java.util.ArrayList;
import java.util.List;

import static com.nova3.client.prueba.PruebaCI.enServidor;
import static com.nova3.client.prueba.PruebaCI.paso;
import static com.nova3.client.prueba.PruebaCI.sin;

/**
 * Los pasos de la tienda del servidor, capturas 500 a 529. Se llaman desde {@link Pasos#definir()}. El jugador de la
 * prueba (op) pone unas cuantas cosas a la venta desde el servidor, compra desde el móvil (con comisión), compra con el
 * inventario lleno (va a «Recoger») y lo recoge; luego mira la sección Tienda del panel: la lista, un producto para
 * editarlo, las ventas y poner a la venta lo que lleva en la mano.
 */
final class PasosTienda {

    private PasosTienda() {}

    /** Los productos que pone la prueba (para quitarlos al acabar) y la comisión que había. */
    private static final List<Long> PUESTOS = new ArrayList<>();
    private static volatile int comisionAntes;
    private static volatile long saldoAntes = -1;

    private static MovilScreen movil() {
        if (!(Minecraft.getInstance().screen instanceof MovilScreen m)) throw new IllegalStateException("el móvil no está abierto");
        return m;
    }

    private static VistaTiendaPanel panel() {
        if (!(Minecraft.getInstance().screen instanceof PanelScreen p) || !(p.vista() instanceof VistaTiendaPanel v))
            throw new IllegalStateException("no está abierta la sección Tienda");
        return v;
    }

    private static void abrirTienda(VistaTienda v) {
        MovilCliente.abrir(MovilItem.COLOR_BASE);
        AppCliente app = AppsCliente.activas().stream().filter(a -> a.app().id().equals(Tienda.APP.id())).findFirst()
                .orElseThrow(() -> new IllegalStateException("la app Tienda no está entre las activas"));
        PruebaCI.comprobar("la app no tiene su icono", app.icono() == TiendaCliente.ICONO);
        movil().abrir(v);
    }

    private static TiendaCliente.Linea linea(Item que) {
        for (TiendaCliente.Linea l : TiendaCliente.CATALOGO)
            if (l.objeto().is(que)) return l;
        throw new IllegalStateException("no está a la venta " + que);
    }

    private static void poner(ServerPlayer sp, ItemStack pila, long precio, int lote, int stock, int tope, String categoria) {
        sp.setItemInHand(InteractionHand.MAIN_HAND, pila);
        String mal = Tienda.anadir(sp, precio, lote, stock, tope, categoria, true);
        PruebaCI.comprobar("no se pone a la venta " + pila + ": " + mal, mal == null);
        Producto ultimo = null;
        for (Producto p : DatosTienda.de(sp.server).productos()) ultimo = p;
        PUESTOS.add(ultimo.id);
    }

    /** Llena el inventario de tierra menos la casilla 0 (lo de la mano) y la 8 (el móvil). */
    private static void llenar(ServerPlayer sp, boolean lleno) {
        for (int i = 1; i < 36; i++)
            if (i != 8) sp.getInventory().setItem(i, lleno ? new ItemStack(Items.DIRT, 64) : ItemStack.EMPTY);
    }

    static void definir() {
        Minecraft mc = Minecraft.getInstance();
        sin("tienda_preparar", 20, () -> {
            mc.setScreen(null);
            enServidor(sp -> {
                sp.getInventory().clearContent();
                sp.getInventory().setItem(8, new ItemStack(Movil.MOVIL));
                sp.getInventory().selected = 0;
                comisionAntes = DatosTienda.de(sp.server).comision();
                long saldo = Banco.saldo(sp.server, sp.getUUID());
                if (saldo != 2500) PruebaCI.comprobar("no se prepara el saldo", Banco.mover(sp.server, sp.getUUID(), 2500 - saldo, "prueba"));
                saldoAntes = 2500;
                ItemStack tizona = new ItemStack(Items.DIAMOND_SWORD);
                tizona.enchant(Enchantments.SHARPNESS, 5);
                tizona.setHoverName(Component.literal("Tizona"));
                poner(sp, new ItemStack(Items.DIAMOND), 120, 1, 12, 3, "Minerales");
                poner(sp, new ItemStack(Items.BREAD), 5, 4, Producto.SIN_LIMITE, 0, "Comida");
                poner(sp, new ItemStack(Items.ENDER_PEARL), 25, 4, 32, 0, "Viaje");
                poner(sp, tizona, 900, 1, 1, 0, "Armas");
                poner(sp, new ItemStack(Items.FIREWORK_ROCKET), 3, 16, Producto.SIN_LIMITE, 0, "Viaje");
                poner(sp, new ItemStack(Items.GOLDEN_APPLE), 60, 1, 0, 0, "Comida");
                poner(sp, new ItemStack(Items.EMERALD_BLOCK), 95, 1, 40, 0, "Minerales");
                PruebaCI.comprobar("no se pone la comisión", Tienda.ponerComision(sp, 5) == null);
                sp.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.OAK_LOG, 16));
            });
        });

        // la app: la lista con todo, una categoría, comprar con el desglose y confirmar
        paso("500_tienda_lista", 25, () -> {
            PruebaCI.comprobar("el servidor no ha mandado la app Tienda", MovilCliente.APPS_ACTIVAS.contains(Tienda.APP.id()));
            abrirTienda(new VistaTienda());
        });
        paso("501_tienda_categoria", 20, () -> {
            PruebaCI.comprobar("no han llegado las categorías: " + TiendaCliente.CATEGORIAS, TiendaCliente.CATEGORIAS.size() == 4);
            PruebaCI.comprobar("no ha llegado el catálogo", TiendaCliente.CATALOGO.size() >= 7);
            ((VistaTienda) movil().vista()).categoria(3);
        });
        paso("502_tienda_comprar", 20, () -> {
            PruebaCI.comprobar("la categoría no filtra", !TiendaCliente.CATALOGO.isEmpty()
                    && TiendaCliente.CATALOGO.stream().allMatch(l -> l.categoria().equals("Minerales")));
            VistaComprar v = new VistaComprar(linea(Items.DIAMOND));
            movil().abrir(v);
            v.cambiar(1);
        });
        paso("503_tienda_confirmar", 10, () -> ((VistaComprar) movil().vista()).pulsar());
        paso("504_tienda_comprado", 30, () -> ((VistaComprar) movil().vista()).pulsar());
        sin("tienda_comprado", 2, () -> {
            PruebaCI.comprobar("la compra no ha salido: " + TiendaCliente.ultimoResultado, TiendaCliente.ultimoResultado == ResultadoCompra.HECHO);
            // 2 × 120 + 5 % (12)
            PruebaCI.comprobar("no se ha cobrado 252: saldo " + TiendaCliente.saldo, TiendaCliente.saldo == saldoAntes - 252);
            enServidor(sp -> {
                PruebaCI.comprobar("no han llegado los diamantes", sp.getInventory().countItem(Items.DIAMOND) == 2);
                llenar(sp, true);
            });
        });

        // con el inventario lleno: a «Recoger», y recogerlo
        paso("505_tienda_a_pendientes", 30, () -> {
            mc.setScreen(null);
            // otra vez todas las categorías (la app recuerda la última)
            TiendaCliente.categoria = "";
            abrirTienda(new VistaTienda());
        });
        sin("tienda_perlas", 20, () -> {
            VistaComprar v = new VistaComprar(linea(Items.ENDER_PEARL));
            movil().abrir(v);
            v.cambiar(1);
            v.pulsar();
            v.pulsar();
        });
        paso("506_tienda_pendientes_compra", 5, () ->
                PruebaCI.comprobar("con el inventario lleno no dice que va a pendientes: " + TiendaCliente.ultimoResultado,
                        TiendaCliente.ultimoResultado == ResultadoCompra.PENDIENTES));
        paso("507_tienda_recoger", 25, () -> {
            mc.setScreen(null);
            abrirTienda(new VistaTienda(VistaTienda.RECOGER));
        });
        sin("tienda_hacer_sitio", 10, () -> {
            PruebaCI.comprobar("no están las perlas en Recoger", TiendaCliente.pendientesTotal == 1 && !TiendaCliente.PENDIENTES.isEmpty());
            enServidor(sp -> llenar(sp, false));
        });
        paso("508_tienda_recogido", 25, TiendaCliente::recoger);
        paso("509_tienda_compras", 25, () -> {
            PruebaCI.comprobar("no se ha recogido: " + TiendaCliente.recogidas, TiendaCliente.recogidas == 8 && TiendaCliente.pendientes == 0);
            ((VistaTienda) movil().vista()).pestana(VistaTienda.COMPRAS);
        });
        sin("tienda_cerrar_movil", 5, () -> {
            PruebaCI.comprobar("no salen mis compras", TiendaCliente.COMPRAS.size() >= 2);
            mc.setScreen(null);
            enServidor(sp -> PruebaCI.comprobar("no han llegado las perlas", sp.getInventory().countItem(Items.ENDER_PEARL) == 8));
        });

        // el panel: la lista con lo de la mano, un producto, las ventas y poner a la venta lo de la mano
        paso("510_panel_tienda_lista", 30, () -> PruebaCI.comprobar("no se abre la sección Tienda", PanelCliente.abrir(Tienda.SECCION.id())));
        paso("511_panel_tienda_editar", 20, () -> {
            PruebaCI.comprobar("no ha llegado la lista del panel", TiendaCliente.PRODUCTOS.size() >= 7);
            long diamante = TiendaCliente.PRODUCTOS.stream().filter(p -> p.objeto().is(Items.DIAMOND)).findFirst().orElseThrow().id();
            panel().elegir(diamante);
        });
        paso("512_panel_tienda_ventas", 30, () -> panel().ventas(true));
        paso("513_panel_tienda_anadido", 30, () -> {
            PruebaCI.comprobar("no han llegado las ventas", TiendaCliente.VENTAS.size() >= 2 && TiendaCliente.hoyVentas >= 2);
            VistaTiendaPanel v = panel();
            v.ventas(false);
            v.elegir(-1L);
            v.rellenar("4", "16", "", "", "Bloques");
            v.guardar();
        });
        sin("tienda_limpiar", 5, () -> {
            // lo primero, cerrar: la prueba no acaba con una pantalla abierta
            mc.setScreen(null);
            limpiar();
            PruebaCI.comprobar("no se ha puesto a la venta lo de la mano: «" + TiendaCliente.aviso + "»",
                    TiendaCliente.aviso.isEmpty() && TiendaCliente.PRODUCTOS.stream().anyMatch(p -> p.objeto().is(Items.OAK_LOG)));
        });
    }

    /** Quita lo que ha puesto la prueba (y lo que puso desde el panel) y deja la comisión como estaba. */
    private static void limpiar() {
        enServidor(sp -> {
            for (Producto p : new ArrayList<>(DatosTienda.de(sp.server).productos()))
                if (PUESTOS.contains(p.id) || p.objeto.is(Items.OAK_LOG)) Tienda.quitar(sp, p.id);
            Tienda.ponerComision(sp, comisionAntes);
            sp.getInventory().clearContent();
        });
    }
}
