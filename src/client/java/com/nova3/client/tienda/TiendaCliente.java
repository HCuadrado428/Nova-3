package com.nova3.client.tienda;

import com.nova3.client.admin.PanelCliente;
import com.nova3.client.admin.SeccionCliente;
import com.nova3.client.admin.SeccionesCliente;
import com.nova3.client.movil.AppCliente;
import com.nova3.client.movil.AppsCliente;
import com.nova3.client.movil.MovilCliente;
import com.nova3.tienda.ResultadoCompra;
import com.nova3.tienda.Tienda;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.Util;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * La tienda en el cliente: lo que el servidor le cuenta a la app Tienda del móvil (estado, catálogo por páginas,
 * pendientes, mis compras y el resultado de cada compra) y a la sección Tienda del panel (productos y ventas). Aquí no se
 * decide nada: el servidor lo vuelve a mirar todo al comprar.
 */
public final class TiendaCliente {

    private TiendaCliente() {}

    /** Su icono en la hoja del móvil (el siguiente al de Ayuda). */
    public static final int ICONO = 13;

    /** Un producto, como lo ve el móvil. {@code quedaHoy}: lo que le queda del tope del día, o -1 si no tiene tope. */
    public record Linea(long id, ItemStack objeto, long precio, int lote, int stock, int tope, String categoria, int quedaHoy) {
        public boolean sinLimite() {
            return stock < 0;
        }

        /** Lo más que se puede comprar ahora de una vez (múltiplo del lote), o 0 si nada. */
        public int maximo() {
            int max = maxPorCompra;
            if (!sinLimite()) max = Math.min(max, stock);
            if (quedaHoy >= 0) max = Math.min(max, quedaHoy);
            return Math.max(0, max - max % Math.max(1, lote));
        }
    }

    /** Un producto, como lo ve el panel. */
    public record LineaPanel(long id, ItemStack objeto, long precio, int lote, int stock, int tope, String categoria, boolean visible, String autor) {}

    /** Una venta (en el móvil, de las mías: sin comprador). */
    public record Compra(long n, long cuando, String comprador, ItemStack objeto, int unidades, long total, long comision) {}

    // ---- el móvil
    public static int version;
    public static boolean abierta = true;
    public static long saldo;
    public static int comision, pendientes, maxPorCompra = 64;
    public static final List<String> CATEGORIAS = new ArrayList<>();
    /** La categoría de lo que hay en {@link #CATALOGO} («»: todas). */
    public static String categoria = "";
    public static final List<Linea> CATALOGO = new ArrayList<>();
    public static boolean hayMas, catalogoLlegado;
    public static final List<ItemStack> PENDIENTES = new ArrayList<>();
    public static int pendientesTotal;
    public static final List<Compra> COMPRAS = new ArrayList<>();
    public static boolean comprasHayMas, comprasLlegadas;
    /** La última compra contestada: su pedido, cómo acabó, unidades y total. */
    public static long ultimoPedido;
    public static ResultadoCompra ultimoResultado;
    public static int ultimasUnidades;
    public static long ultimoTotal;
    /** Lo que pasó al recoger por última vez: unidades movidas y pilas que quedan (-1: nada todavía). */
    public static int recogidas = -1, quedan;
    public static long recogidoCuando;

    // ---- el panel
    public static int versionPanel;
    public static boolean panelAbierta = true;
    public static int panelComision, panelTotal, panelMax, panelMaxPorCompra = 64, panelPrecioMax = 1_000_000;
    public static long recaudado;
    public static final List<LineaPanel> PRODUCTOS = new ArrayList<>();
    public static boolean productosHayMas, productosLlegados;
    public static final List<Compra> VENTAS = new ArrayList<>();
    public static boolean ventasHayMas, ventasLlegadas;
    public static long hoyVentas, hoyTotal, hoyComision;
    /** El último aviso del panel: «» si salió bien, o el motivo; y cuándo llegó (0: ninguno). */
    public static String aviso = "";
    public static long avisoCuando;

    public static void registrar() {
        AppsCliente.registrar(new AppCliente(Tienda.APP, ICONO, VistaTienda::new, () -> pendientes));
        SeccionesCliente.registrar(new SeccionCliente(Tienda.SECCION, VistaTiendaPanel::new));
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(TiendaCliente::olvidar));

        String a = Tienda.APP.id();
        MovilCliente.alRecibir(a, "estado", b -> {
            abierta = b.readBoolean();
            saldo = b.readVarLong();
            comision = b.readVarInt();
            pendientes = b.readVarInt();
            maxPorCompra = b.readVarInt();
            version++;
        });
        MovilCliente.alRecibir(a, "catalogo", b -> {
            List<String> cats = b.readList(FriendlyByteBuf::readUtf);
            String cat = b.readUtf();
            boolean primera = b.readBoolean();
            hayMas = b.readBoolean();
            List<Linea> l = b.readList(TiendaCliente::leerLinea);
            CATEGORIAS.clear();
            CATEGORIAS.addAll(cats);
            if (primera || !cat.equals(categoria)) CATALOGO.clear();
            categoria = cat;
            CATALOGO.addAll(l);
            catalogoLlegado = true;
            version++;
        });
        MovilCliente.alRecibir(a, "producto", b -> {
            long id = b.readVarLong();
            Linea nueva = b.readBoolean() ? leerLinea(b) : null;
            for (int i = 0; i < CATALOGO.size(); i++)
                if (CATALOGO.get(i).id() == id) {
                    if (nueva == null) CATALOGO.remove(i);
                    else CATALOGO.set(i, nueva);
                    break;
                }
            version++;
        });
        MovilCliente.alRecibir(a, "resultado", b -> {
            ultimoPedido = b.readLong();
            ultimoResultado = ResultadoCompra.deNumero(b.readVarInt());
            ultimasUnidades = b.readVarInt();
            ultimoTotal = b.readVarLong();
            if (ultimoResultado.bien()) comprasLlegadas = false;
            version++;
        });
        MovilCliente.alRecibir(a, "pendientes", b -> {
            pendientesTotal = b.readVarInt();
            PENDIENTES.clear();
            PENDIENTES.addAll(b.readList(FriendlyByteBuf::readItem));
            version++;
        });
        MovilCliente.alRecibir(a, "recogido", b -> {
            recogidas = b.readVarInt();
            quedan = b.readVarInt();
            recogidoCuando = Util.getMillis();
            version++;
        });
        MovilCliente.alRecibir(a, "compras", b -> {
            boolean primera = b.readBoolean();
            comprasHayMas = b.readBoolean();
            List<Compra> l = b.readList(TiendaCliente::leerVenta);
            if (primera) COMPRAS.clear();
            COMPRAS.addAll(l);
            comprasLlegadas = true;
            version++;
        });

        String s = Tienda.SECCION.id();
        PanelCliente.alRecibir(s, "lista", b -> {
            panelAbierta = b.readBoolean();
            panelComision = b.readVarInt();
            recaudado = b.readVarLong();
            panelTotal = b.readVarInt();
            panelMax = b.readVarInt();
            panelMaxPorCompra = b.readVarInt();
            panelPrecioMax = b.readVarInt();
            boolean primera = b.readBoolean();
            productosHayMas = b.readBoolean();
            List<LineaPanel> l = b.readList(x -> {
                Linea d = leerSinTope(x);
                return new LineaPanel(d.id(), d.objeto(), d.precio(), d.lote(), d.stock(), d.tope(), d.categoria(), x.readBoolean(), x.readUtf());
            });
            if (primera) PRODUCTOS.clear();
            PRODUCTOS.addAll(l);
            productosLlegados = true;
            versionPanel++;
        });
        PanelCliente.alRecibir(s, "ventas", b -> {
            panelComision = b.readVarInt();
            recaudado = b.readVarLong();
            hoyVentas = b.readVarLong();
            hoyTotal = b.readVarLong();
            hoyComision = b.readVarLong();
            boolean primera = b.readBoolean();
            ventasHayMas = b.readBoolean();
            List<Compra> l = b.readList(TiendaCliente::leerVenta);
            if (primera) VENTAS.clear();
            VENTAS.addAll(l);
            ventasLlegadas = true;
            versionPanel++;
        });
        PanelCliente.alRecibir(s, "aviso", b -> {
            aviso = b.readUtf();
            avisoCuando = Util.getMillis();
            versionPanel++;
        });
    }

    private static Linea leerSinTope(FriendlyByteBuf b) {
        return new Linea(b.readVarLong(), b.readItem(), b.readVarLong(), b.readVarInt(), b.readInt(), b.readVarInt(), b.readUtf(), -1);
    }

    private static Linea leerLinea(FriendlyByteBuf b) {
        Linea d = leerSinTope(b);
        return new Linea(d.id(), d.objeto(), d.precio(), d.lote(), d.stock(), d.tope(), d.categoria(), b.readVarInt());
    }

    private static Compra leerVenta(FriendlyByteBuf b) {
        long n = b.readVarLong(), cuando = b.readLong();
        String comprador = b.readUtf(), id = b.readUtf(), nombre = b.readUtf();
        return new Compra(n, cuando, comprador, objeto(id, nombre), b.readVarInt(), b.readVarLong(), b.readVarLong());
    }

    /** Una pila para dibujar una venta: el objeto de ese id (o una barrera si no existe aquí) con su nombre puesto a mano. */
    private static ItemStack objeto(String id, String nombre) {
        ResourceLocation r = ResourceLocation.tryParse(id);
        Item o = r == null ? Items.BARRIER : BuiltInRegistries.ITEM.getOptional(r).orElse(Items.BARRIER);
        ItemStack s = new ItemStack(o);
        if (!nombre.isEmpty()) s.setHoverName(Component.literal(nombre));
        return s;
    }

    /** El producto del catálogo con ese número, si sigue ahí. */
    public static Linea linea(long id) {
        for (Linea l : CATALOGO)
            if (l.id() == id) return l;
        return null;
    }

    // ------------------------------------------------------------------ lo que se pide

    public static void accion(String accion, Consumer<FriendlyByteBuf> escribir) {
        MovilCliente.accion(Tienda.APP.id(), accion, escribir);
    }

    public static void pedirEstado() {
        accion("estado", b -> {});
    }

    public static void pedirCatalogo(String cat, long desde) {
        accion("pedir", b -> {
            b.writeUtf(cat, Tienda.MAX_CATEGORIA * 4);
            b.writeVarLong(desde);
        });
    }

    public static void pedirPendientes() {
        accion("pedir_pendientes", b -> {});
    }

    public static void recoger() {
        accion("recoger", b -> {});
    }

    public static void pedirCompras(long antesDe) {
        accion("pedir_compras", b -> b.writeLong(antesDe));
    }

    /** Un número de pedido nuevo (el servidor lo usa para no cobrar dos veces el mismo paquete). */
    public static long nuevoPedido() {
        return ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
    }

    /**
     * Pide una compra con ese número de pedido. Un reintento de lo que no se contestó usa el mismo número: así, si el
     * primero sí llegó, el servidor no cobra otra vez y contesta lo mismo.
     */
    public static void comprar(Linea l, int unidades, long pedido) {
        int c = comision;
        accion("comprar", b -> {
            b.writeVarLong(l.id());
            b.writeVarInt(unidades);
            b.writeVarLong(l.precio());
            b.writeVarInt(c);
            b.writeLong(pedido);
        });
    }

    public static void panel(String accion, Consumer<FriendlyByteBuf> escribir) {
        PanelCliente.accion(Tienda.SECCION.id(), accion, escribir);
    }

    public static void pedirLista(long desde) {
        panel("pedir_lista", b -> b.writeVarLong(desde));
    }

    public static void pedirVentas(long antesDe) {
        panel("pedir_ventas", b -> b.writeLong(antesDe));
    }

    /** Si el aviso del panel es reciente (se enseña unos segundos). */
    public static boolean hayAviso() {
        return avisoCuando != 0 && Util.getMillis() - avisoCuando < 4000L;
    }

    private static void olvidar() {
        CATALOGO.clear();
        CATEGORIAS.clear();
        PENDIENTES.clear();
        COMPRAS.clear();
        PRODUCTOS.clear();
        VENTAS.clear();
        categoria = "";
        catalogoLlegado = comprasLlegadas = productosLlegados = ventasLlegadas = false;
        saldo = 0;
        comision = pendientes = pendientesTotal = 0;
        ultimoResultado = null;
        ultimoPedido = 0;
        recogidas = -1;
        aviso = "";
        avisoCuando = 0;
        version++;
        versionPanel++;
    }
}
