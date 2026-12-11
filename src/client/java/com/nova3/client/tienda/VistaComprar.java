package com.nova3.client.tienda;

import com.nova3.client.banco.BancoUi;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.tienda.ResultadoCompra;
import com.nova3.tienda.Tienda;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Comprar un producto: cuántas (de lote en lote), el desglose (subtotal, comisión y total) y el saldo. Hay que tocar dos
 * veces («Comprar» y «Confirmar»); lo que pasa lo dice el servidor. Si el precio o la comisión cambian mientras tanto,
 * el servidor no cobra y aquí se ve lo nuevo.
 */
public class VistaComprar extends Vista {

    private enum Paso { ELIGIENDO, CONFIRMANDO, ENVIANDO, HECHO }

    private static final int ICONO_Y = ARRIBA + 4, NOMBRE_Y = ARRIBA + 40, PRECIO_Y = ARRIBA + 52, STOCK_Y = ARRIBA + 61,
            CANTIDAD_Y = ARRIBA + 74, CANTIDAD_H = 18, DESGLOSE_Y = ARRIBA + 100, PISTA_Y = ARRIBA + 138, BOTON_Y = ARRIBA + 166, BOTON_H = 18;

    private final long id;
    private TiendaCliente.Linea ultima;
    private int unidades;
    private Paso paso = Paso.ELIGIENDO;
    private long pedido;
    /** El pedido que se mandó y no se contestó, con lo que llevaba: un reintento igual lo repite en vez de cobrar otra vez. */
    private long sinContestar, sinContestarPrecio;
    private int sinContestarUnidades, sinContestarComision;
    private int espera;
    private ResultadoCompra error, hecho;
    private int hechasUnidades;
    private long hechoTotal;

    public VistaComprar(TiendaCliente.Linea l) {
        this.id = l.id();
        this.ultima = l;
        this.unidades = Math.max(l.lote(), Math.min(l.maximo(), l.lote()));
    }

    /** El producto como está ahora (el servidor lo manda al día tras cada intento). */
    private TiendaCliente.Linea linea() {
        TiendaCliente.Linea l = TiendaCliente.linea(id);
        if (l != null) ultima = l;
        return ultima;
    }

    @Override
    public Component titulo() {
        return Component.translatable("tienda.nova3.comprar");
    }

    @Override
    public void tic() {
        if (paso != Paso.ENVIANDO) return;
        if (TiendaCliente.ultimoPedido == pedido && TiendaCliente.ultimoResultado != null) {
            sinContestar = 0;
            ResultadoCompra r = TiendaCliente.ultimoResultado;
            if (r.bien()) {
                paso = Paso.HECHO;
                hecho = r;
                hechasUnidades = TiendaCliente.ultimasUnidades;
                hechoTotal = TiendaCliente.ultimoTotal;
            } else {
                paso = Paso.ELIGIENDO;
                error = r;
            }
        } else if (--espera <= 0) {
            // el servidor no contesta (no debería pasar): se puede volver a intentar
            paso = Paso.ELIGIENDO;
        }
    }

    private long subtotal() {
        return linea().precio() * unidades;
    }

    private long comision() {
        return Tienda.comision(subtotal(), TiendaCliente.comision);
    }

    private long total() {
        return subtotal() + comision();
    }

    /** Por qué no se puede comprar ahora lo elegido, o null si se puede (lo de verdad lo decide el servidor). */
    private ResultadoCompra pega() {
        TiendaCliente.Linea l = linea();
        if (!TiendaCliente.abierta) return ResultadoCompra.CERRADA;
        if (l.quedaHoy() >= 0 && unidades > l.quedaHoy()) return ResultadoCompra.TOPE_DIA;
        if (!l.sinLimite() && unidades > l.stock()) return ResultadoCompra.SIN_STOCK;
        if (unidades <= 0 || unidades > l.maximo()) return ResultadoCompra.CANTIDAD;
        if (total() > TiendaCliente.saldo) return ResultadoCompra.SIN_SALDO;
        return null;
    }

    static String texto(ResultadoCompra r) {
        return I18n.get("tienda.nova3.resultado." + r.name().toLowerCase(Locale.ROOT));
    }

    /** Cambia la cantidad en {@code lotes} lotes (para los botones y las pruebas). */
    public void cambiar(int lotes) {
        if (paso != Paso.ELIGIENDO && paso != Paso.CONFIRMANDO) return;
        TiendaCliente.Linea l = linea();
        int max = Math.max(l.lote(), l.maximo());
        unidades = Math.max(l.lote(), Math.min(max, unidades + lotes * l.lote()));
        paso = Paso.ELIGIENDO;
        error = null;
    }

    /** El botón de abajo: «Comprar», luego «Confirmar» (para las pruebas también). */
    public void pulsar() {
        if (paso == Paso.ELIGIENDO) {
            if (pega() != null) return;
            paso = Paso.CONFIRMANDO;
        } else if (paso == Paso.CONFIRMANDO) {
            if (pega() != null) {
                paso = Paso.ELIGIENDO;
                return;
            }
            paso = Paso.ENVIANDO;
            espera = 100;
            error = null;
            TiendaCliente.Linea l = linea();
            boolean repite = sinContestar != 0 && sinContestarUnidades == unidades && sinContestarPrecio == l.precio()
                    && sinContestarComision == TiendaCliente.comision;
            pedido = repite ? sinContestar : TiendaCliente.nuevoPedido();
            sinContestar = pedido;
            sinContestarUnidades = unidades;
            sinContestarPrecio = l.precio();
            sinContestarComision = TiendaCliente.comision;
            TiendaCliente.comprar(l, unidades, pedido);
        } else if (paso == Paso.HECHO) {
            movil.atras();
        }
    }

    // ------------------------------------------------------------------ dibujar

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        TiendaCliente.Linea l = linea();
        if (paso == Paso.HECHO) {
            dibujarHecho(g, mx, my, l);
            return;
        }
        g.pose().pushPose();
        g.pose().translate(W / 2F - 16, ICONO_Y, 0);
        g.pose().scale(2, 2, 1);
        g.renderItem(l.objeto(), 0, 0);
        g.pose().popPose();
        Ui.centrado(g, Ui.cortar(l.objeto().getHoverName().getString(), W - 8), W / 2, NOMBRE_Y, Ui.TEXTO);
        String precio = I18n.get("tienda.nova3.por_unidad", BancoUi.importe(l.precio()));
        if (l.lote() > 1) precio += " · " + I18n.get("tienda.nova3.lote", l.lote());
        Ui.miniCentrado(g, Ui.cortarMini(precio, W - 8), W / 2, PRECIO_Y, Ui.TEXTO2);
        String stock = l.sinLimite() ? I18n.get("tienda.nova3.sin_limite") : I18n.get("tienda.nova3.quedan", l.stock());
        if (l.quedaHoy() >= 0) stock += " · " + I18n.get("tienda.nova3.hoy_puedes", l.quedaHoy());
        Ui.miniCentrado(g, Ui.cortarMini(stock, W - 8), W / 2, STOCK_Y, Ui.TEXTO2);

        // la cantidad
        boolean menos = unidades > l.lote(), mas = unidades + l.lote() <= l.maximo();
        botonRedondo(g, 8, CANTIDAD_Y, Ui.G_MENOS, menos, Ui.dentro(mx, my, 8, CANTIDAD_Y, 24, CANTIDAD_H));
        botonRedondo(g, W - 32, CANTIDAD_Y, Ui.G_MAS, mas, Ui.dentro(mx, my, W - 32, CANTIDAD_Y, 24, CANTIDAD_H));
        Ui.grande(g, String.valueOf(unidades), W / 2, CANTIDAD_Y + 1, 2, Ui.TEXTO);

        // el desglose
        int y = DESGLOSE_Y;
        linea(g, I18n.get("tienda.nova3.subtotal"), subtotal(), y, Ui.TEXTO2, Ui.TEXTO);
        y += 11;
        if (TiendaCliente.comision > 0) {
            linea(g, I18n.get("tienda.nova3.comision", TiendaCliente.comision), comision(), y, Ui.TEXTO2, Ui.TEXTO);
            y += 11;
        }
        Ui.rect(g, 8, y, W - 16, 1, Ui.LINEA);
        linea(g, I18n.get("tienda.nova3.total"), total(), y + 3, Ui.TEXTO, Ui.ACENTO);

        ResultadoCompra p = error != null ? error : pega();
        if (p != null) Ui.centrado(g, Ui.cortar(texto(p), W - 8), W / 2, PISTA_Y, Ui.ROJO);
        else Ui.miniCentrado(g, Ui.cortarMini(I18n.get("tienda.nova3.te_quedan", BancoUi.importe(TiendaCliente.saldo - total())), W - 8),
                W / 2, PISTA_Y + 2, Ui.TEXTO2);

        boolean sePuede = pega() == null && paso != Paso.ENVIANDO, encima = Ui.dentro(mx, my, 6, BOTON_Y, W - 12, BOTON_H);
        int fondo = !sePuede ? Ui.LINEA : paso == Paso.CONFIRMANDO ? Ui.AMARILLO : Ui.ACENTO;
        String rotulo = switch (paso) {
            case CONFIRMANDO -> I18n.get("tienda.nova3.confirmar", BancoUi.importe(total()));
            case ENVIANDO -> "...";
            default -> I18n.get("tienda.nova3.comprar");
        };
        BancoUi.boton(g, 6, BOTON_Y, W - 12, BOTON_H, rotulo, encima && sePuede ? BancoUi.aclarar(fondo) : fondo, sePuede ? BancoUi.OSCURO : BancoUi.APAGADO);
    }

    private static void botonRedondo(GuiGraphics g, int x, int y, int glifo, boolean activo, boolean encima) {
        Ui.redondo(g, x, y, 24, CANTIDAD_H, 5, activo && encima ? BancoUi.TECLA_ENCIMA : BancoUi.TECLA);
        Ui.glifo(g, glifo, x + 8, y + 5, activo ? Ui.TEXTO : BancoUi.APAGADO);
    }

    private static void linea(GuiGraphics g, String rotulo, long cuanto, int y, int colorRotulo, int colorCifra) {
        String cifra = BancoUi.importe(cuanto);
        Ui.texto(g, Ui.cortar(rotulo, W - 24 - BancoUi.anchoImporte(cifra, 1)), 10, y, colorRotulo);
        BancoUi.importeADerecha(g, cifra, W - 10, y, 1, colorCifra);
    }

    private void dibujarHecho(GuiGraphics g, int mx, int my, TiendaCliente.Linea l) {
        Ui.circulo(g, W / 2, ARRIBA + 26, 16, Ui.ACENTO);
        Ui.glifo(g, Ui.G_OK, W / 2 - 4, ARRIBA + 22, BancoUi.OSCURO);
        Ui.centrado(g, I18n.get("tienda.nova3.comprado"), W / 2, ARRIBA + 50, Ui.TEXTO);
        Ui.centrado(g, Ui.cortar(hechasUnidades + "× " + l.objeto().getHoverName().getString(), W - 8), W / 2, ARRIBA + 64, Ui.TEXTO2);
        String cifras = BancoUi.importe(hechoTotal);
        BancoUi.importeCentrado(g, cifras, W / 2, ARRIBA + 80, BancoUi.escalaQueCabe(cifras, W - 16, 2), Ui.TEXTO);
        if (hecho == ResultadoCompra.PENDIENTES) {
            Ui.centrado(g, Ui.cortar(I18n.get("tienda.nova3.a_pendientes"), W - 8), W / 2, ARRIBA + 106, Ui.AMARILLO);
            Ui.miniCentrado(g, Ui.cortarMini(I18n.get("tienda.nova3.a_pendientes_ayuda"), W - 8), W / 2, ARRIBA + 120, Ui.TEXTO2);
        }
        boolean encima = Ui.dentro(mx, my, 6, BOTON_Y, W - 12, BOTON_H);
        BancoUi.boton(g, 6, BOTON_Y, W - 12, BOTON_H, I18n.get("tienda.nova3.volver"), encima ? BancoUi.aclarar(Ui.LINEA) : Ui.LINEA, Ui.TEXTO);
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (paso != Paso.HECHO) {
            if (Ui.dentro(mx, my, 8, CANTIDAD_Y, 24, CANTIDAD_H)) {
                Ui.clic();
                cambiar(-1);
                return true;
            }
            if (Ui.dentro(mx, my, W - 32, CANTIDAD_Y, 24, CANTIDAD_H)) {
                Ui.clic();
                cambiar(1);
                return true;
            }
        }
        if (Ui.dentro(mx, my, 6, BOTON_Y, W - 12, BOTON_H)) {
            Ui.clic();
            pulsar();
            return true;
        }
        return false;
    }
}
