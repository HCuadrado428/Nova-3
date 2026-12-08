package com.nova3.client.tienda;

import com.nova3.client.banco.BancoUi;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * La app Tienda: tres pestañas arriba. «Tienda» es la lista de lo que está a la venta, por categorías (con el saldo al
 * lado); al tocar un producto se abre {@link VistaComprar}. «Recoger» es lo que no cupo en el inventario al comprar, con
 * un botón para meterlo todo lo que quepa. «Compras» es mi historial.
 */
public class VistaTienda extends Vista {

    public static final int TIENDA = 0, RECOGER = 1, COMPRAS = 2;
    private static final String[] PESTANAS = {"tienda.nova3.pestana.tienda", "tienda.nova3.pestana.recoger", "tienda.nova3.pestana.compras"};
    private static final int PESTANA_Y = ARRIBA + 3, PESTANA_H = 12, BARRA_Y = ARRIBA + 19, LISTA_Y = ARRIBA + 34, FILA = 28, CELDA = 24,
            BOTON_H = 18;

    private int pestana;
    private final Lista lista = new Lista();

    public VistaTienda() {
        this(TIENDA);
    }

    public VistaTienda(int pestana) {
        this.pestana = pestana;
    }

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.app.tienda");
    }

    @Override
    public void alAbrir() {
        TiendaCliente.pedirEstado();
        pedir();
    }

    /** Cambia de pestaña (también para las pruebas). */
    public void pestana(int p) {
        pestana = p;
        lista.irAlPrincipio();
        pedir();
    }

    private void pedir() {
        switch (pestana) {
            case TIENDA -> TiendaCliente.pedirCatalogo(TiendaCliente.categoria, 0);
            case RECOGER -> TiendaCliente.pedirPendientes();
            default -> TiendaCliente.pedirCompras(Long.MAX_VALUE);
        }
    }

    /** Pasa a la categoría siguiente (o anterior): «todas» y luego cada una. */
    public void categoria(int paso) {
        List<String> cats = TiendaCliente.CATEGORIAS;
        int i = cats.indexOf(TiendaCliente.categoria) + 1, n = cats.size() + 1;
        i = Math.floorMod(i + paso, n);
        String nueva = i == 0 ? "" : cats.get(i - 1);
        TiendaCliente.categoria = nueva;
        TiendaCliente.CATALOGO.clear();
        lista.irAlPrincipio();
        TiendaCliente.pedirCatalogo(nueva, 0);
    }

    private static int pestanaX(int i) {
        return 4 + i * 42;
    }

    // ------------------------------------------------------------------ dibujar

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        for (int i = 0; i < PESTANAS.length; i++) {
            int x = pestanaX(i);
            boolean esta = i == pestana, encima = Ui.dentro(mx, my, x, PESTANA_Y, 40, PESTANA_H);
            Ui.redondo(g, x, PESTANA_Y, 40, PESTANA_H, 4, esta ? Ui.ACENTO : encima ? BancoUi.TECLA_ENCIMA : Ui.TARJETA);
            Ui.miniCentrado(g, Ui.cortarMini(I18n.get(PESTANAS[i]), 38), x + 20, PESTANA_Y + 4, esta ? BancoUi.OSCURO : Ui.TEXTO2);
            if (i == RECOGER && TiendaCliente.pendientes > 0) Ui.insignia(g, TiendaCliente.pendientes, x + 38, PESTANA_Y);
        }
        if (!TiendaCliente.abierta) {
            Ui.centrado(g, Ui.cortar(I18n.get("tienda.nova3.cerrada"), W - 8), W / 2, LISTA_Y + 30, Ui.ROJO);
            return;
        }
        switch (pestana) {
            case TIENDA -> dibujarTienda(g, mx, my);
            case RECOGER -> dibujarRecoger(g, mx, my);
            default -> dibujarCompras(g, mx, my);
        }
    }

    private void dibujarTienda(GuiGraphics g, int mx, int my) {
        // la categoría, con sus flechas, y el saldo a la derecha
        boolean hayCats = !TiendaCliente.CATEGORIAS.isEmpty();
        Ui.redondo(g, 4, BARRA_Y, 74, 12, 4, Ui.TARJETA);
        String cat = TiendaCliente.categoria.isEmpty() ? I18n.get("tienda.nova3.todas") : TiendaCliente.categoria;
        Ui.miniCentrado(g, Ui.cortarMini(cat, 50), 41, BARRA_Y + 4, Ui.TEXTO);
        if (hayCats) {
            flecha(g, 8, BARRA_Y + 3, true, Ui.dentro(mx, my, 4, BARRA_Y, 14, 12) ? Ui.ACENTO : Ui.TEXTO2);
            flecha(g, 70, BARRA_Y + 3, false, Ui.dentro(mx, my, 64, BARRA_Y, 14, 12) ? Ui.ACENTO : Ui.TEXTO2);
        }
        BancoUi.importeADerecha(g, BancoUi.importe(TiendaCliente.saldo), W - 5, BARRA_Y + 2, 1, Ui.TEXTO);

        List<TiendaCliente.Linea> l = TiendaCliente.CATALOGO;
        if (l.isEmpty()) {
            if (TiendaCliente.catalogoLlegado) Ui.centrado(g, Ui.cortar(I18n.get("tienda.nova3.vacia"), W - 8), W / 2, LISTA_Y + 30, Ui.TEXTO2);
            return;
        }
        int alto = l.size() * FILA + (TiendaCliente.hayMas ? 16 : 0);
        lista.colocar(0, LISTA_Y, W, H - ABAJO - LISTA_Y, alto);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            for (TiendaCliente.Linea p : l) {
                fila(g, p, y, mx, my);
                y += FILA;
            }
            if (TiendaCliente.hayMas) Ui.miniCentrado(g, I18n.get("tienda.nova3.mas"), W / 2, y + 5, Ui.AZUL);
        });
    }

    /** Una flechita de 4×7 píxeles, hacia la izquierda o la derecha (las dos iguales, a diferencia de los glifos). */
    private static void flecha(GuiGraphics g, int x, int y, boolean izquierda, int color) {
        for (int i = 0; i < 4; i++) {
            int fx = izquierda ? x + 3 - i : x + i;
            Ui.rect(g, fx, y + i, 1, 1, color);
            Ui.rect(g, fx, y + 6 - i, 1, 1, color);
        }
    }

    private void fila(GuiGraphics g, TiendaCliente.Linea p, int y, int mx, int my) {
        boolean agotado = !p.sinLimite() && p.stock() < p.lote() || p.maximo() == 0;
        if (lista.dentro(mx, my) && Ui.dentro(mx, my, 0, y, W, FILA - 1)) Ui.rect(g, 0, y, W, FILA - 1, Ui.TARJETA);
        g.renderItem(p.objeto(), 6, y + 5);
        String precio = BancoUi.importe(p.precio());
        int anchoPrecio = BancoUi.anchoImporte(precio, 1);
        Ui.texto(g, Ui.cortar(p.objeto().getHoverName().getString(), W - 30 - anchoPrecio - 6), 26, y + 4, agotado ? Ui.TEXTO2 : Ui.TEXTO);
        BancoUi.importeADerecha(g, precio, W - 5, y + 4, 1, agotado ? BancoUi.APAGADO : Ui.AMARILLO);
        String abajo;
        int color = Ui.TEXTO2;
        if (!p.sinLimite() && p.stock() < p.lote()) {
            abajo = I18n.get("tienda.nova3.agotado");
            color = Ui.ROJO;
        } else {
            abajo = p.sinLimite() ? I18n.get("tienda.nova3.sin_limite") : I18n.get("tienda.nova3.quedan", p.stock());
            if (p.lote() > 1) abajo = I18n.get("tienda.nova3.lote", p.lote()) + " · " + abajo;
            if (p.tope() > 0) abajo += " · " + I18n.get("tienda.nova3.tope", p.tope());
            if (p.quedaHoy() == 0) {
                abajo = I18n.get("tienda.nova3.tope_hoy");
                color = Ui.AMARILLO;
            }
        }
        Ui.mini(g, Ui.cortarMini(abajo, W - 30), 26, y + 17, color);
        Ui.rect(g, 26, y + FILA - 1, W - 26, 1, Ui.LINEA);
    }

    private void dibujarRecoger(GuiGraphics g, int mx, int my) {
        List<ItemStack> l = TiendaCliente.PENDIENTES;
        String arriba = l.isEmpty() ? I18n.get("tienda.nova3.nada_pendiente") : I18n.get("tienda.nova3.pendientes", TiendaCliente.pendientesTotal);
        Ui.miniCentrado(g, Ui.cortarMini(arriba, W - 8), W / 2, BARRA_Y + 4, l.isEmpty() ? Ui.TEXTO2 : Ui.TEXTO);
        // «no te cabe» solo si quedaba algo por recoger
        boolean aviso = TiendaCliente.recogidas >= 0 && (TiendaCliente.recogidas > 0 || TiendaCliente.quedan > 0)
                && Util.getMillis() - TiendaCliente.recogidoCuando < 4000L;
        int botonY = H - ABAJO - BOTON_H - 4;
        if (aviso) {
            String t = TiendaCliente.recogidas > 0 ? I18n.get("tienda.nova3.recogidas", TiendaCliente.recogidas) : I18n.get("tienda.nova3.sin_sitio");
            Ui.centrado(g, Ui.cortar(t, W - 8), W / 2, botonY - 12, TiendaCliente.recogidas > 0 ? Ui.ACENTO : Ui.AMARILLO);
        }
        if (l.isEmpty()) return;
        int columnas = 5, x0 = (W - columnas * CELDA) / 2, filas = (l.size() + columnas - 1) / columnas;
        lista.colocar(0, LISTA_Y, W, botonY - 16 - LISTA_Y, filas * CELDA);
        lista.dibujar(g, movil, () -> {
            for (int i = 0; i < l.size(); i++) {
                int x = x0 + (i % columnas) * CELDA, y = lista.origenY() + (i / columnas) * CELDA;
                Ui.redondo(g, x + 1, y + 1, CELDA - 2, CELDA - 2, 3, Ui.TARJETA);
                g.renderItem(l.get(i), x + 4, y + 4);
                g.renderItemDecorations(Ui.fuente(), l.get(i), x + 4, y + 4);
            }
        });
        boolean encima = Ui.dentro(mx, my, 6, botonY, W - 12, BOTON_H);
        BancoUi.boton(g, 6, botonY, W - 12, BOTON_H, I18n.get("tienda.nova3.recoger_todo"), encima ? BancoUi.aclarar(Ui.ACENTO) : Ui.ACENTO, BancoUi.OSCURO);
    }

    private void dibujarCompras(GuiGraphics g, int mx, int my) {
        List<TiendaCliente.Compra> l = TiendaCliente.COMPRAS;
        if (l.isEmpty()) {
            if (TiendaCliente.comprasLlegadas) Ui.centrado(g, Ui.cortar(I18n.get("tienda.nova3.sin_compras"), W - 8), W / 2, LISTA_Y + 30, Ui.TEXTO2);
            return;
        }
        int alto = l.size() * FILA + (TiendaCliente.comprasHayMas ? 16 : 0);
        lista.colocar(0, BARRA_Y, W, H - ABAJO - BARRA_Y, alto);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            for (TiendaCliente.Compra c : l) {
                g.renderItem(c.objeto(), 6, y + 5);
                String total = BancoUi.importe(c.total());
                int anchoTotal = BancoUi.anchoImporte(total, 1);
                Ui.texto(g, Ui.cortar(c.unidades() + "× " + c.objeto().getHoverName().getString(), W - 30 - anchoTotal - 6), 26, y + 4, Ui.TEXTO);
                BancoUi.importeADerecha(g, total, W - 5, y + 4, 1, Ui.TEXTO);
                String abajo = BancoUi.cuando(c.cuando());
                if (c.comision() > 0) abajo += " · " + I18n.get("tienda.nova3.con_comision", BancoUi.importe(c.comision()));
                Ui.mini(g, Ui.cortarMini(abajo, W - 30), 26, y + 17, Ui.TEXTO2);
                Ui.rect(g, 26, y + FILA - 1, W - 26, 1, Ui.LINEA);
                y += FILA;
            }
            if (TiendaCliente.comprasHayMas) Ui.miniCentrado(g, I18n.get("tienda.nova3.mas"), W / 2, y + 5, Ui.AZUL);
        });
    }

    // ------------------------------------------------------------------ tocar

    @Override
    public boolean clic(double mx, double my, int boton) {
        for (int i = 0; i < PESTANAS.length; i++)
            if (Ui.dentro(mx, my, pestanaX(i), PESTANA_Y, 40, PESTANA_H)) {
                Ui.clic();
                pestana(i);
                return true;
            }
        if (!TiendaCliente.abierta) return false;
        if (pestana == TIENDA) {
            if (!TiendaCliente.CATEGORIAS.isEmpty() && Ui.dentro(mx, my, 4, BARRA_Y, 14, 12)) {
                Ui.clic();
                categoria(-1);
                return true;
            }
            if (!TiendaCliente.CATEGORIAS.isEmpty() && Ui.dentro(mx, my, 64, BARRA_Y, 14, 12)) {
                Ui.clic();
                categoria(1);
                return true;
            }
            List<TiendaCliente.Linea> l = TiendaCliente.CATALOGO;
            if (!lista.dentro(mx, my) || l.isEmpty()) return false;
            int i = (int) Math.floor((my - lista.origenY()) / FILA);
            if (i >= 0 && i < l.size()) {
                Ui.clic();
                movil.abrir(new VistaComprar(l.get(i)));
                return true;
            }
            if (i == l.size() && TiendaCliente.hayMas) {
                Ui.clic();
                TiendaCliente.pedirCatalogo(TiendaCliente.categoria, l.get(l.size() - 1).id());
                return true;
            }
        } else if (pestana == RECOGER) {
            if (!TiendaCliente.PENDIENTES.isEmpty() && Ui.dentro(mx, my, 6, H - ABAJO - BOTON_H - 4, W - 12, BOTON_H)) {
                Ui.clic();
                TiendaCliente.recoger();
                return true;
            }
        } else {
            List<TiendaCliente.Compra> l = TiendaCliente.COMPRAS;
            if (lista.dentro(mx, my) && TiendaCliente.comprasHayMas && !l.isEmpty()
                    && (int) Math.floor((my - lista.origenY()) / FILA) == l.size()) {
                Ui.clic();
                TiendaCliente.pedirCompras(l.get(l.size() - 1).n());
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        return lista.rueda(mx, my, cuanto);
    }

    @Override
    public boolean arrastre(double mx, double my, int boton, double dx, double dy) {
        return lista.arrastre(mx, my, dy);
    }
}
