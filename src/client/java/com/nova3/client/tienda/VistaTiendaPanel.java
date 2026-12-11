package com.nova3.client.tienda;

import com.nova3.client.admin.PanelUi;
import com.nova3.client.admin.VistaPanel;
import com.nova3.client.banco.BancoUi;
import com.nova3.tienda.Tienda;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * La sección Tienda del panel, con dos modos. «Productos»: a la izquierda la lista (y arriba del todo, poner a la venta
 * lo que se lleva en la mano); a la derecha, el producto elegido para editarlo (precio, lote, stock, tope por día,
 * categoría y si se ve), reponerlo o quitarlo. «Ventas»: el resumen del día, la comisión y quién compró qué.
 */
public class VistaTiendaPanel extends VistaPanel {

    private static final int FILA = 24, CABEZA = 24, ENTRE = 6;
    /** Nadie confirmando quitar. */
    private static final long NADIE = Long.MIN_VALUE;
    /** La fila de «poner a la venta lo de la mano» y la de «cargar más». */
    private static final long NUEVO = -1L, MAS = -2L;

    private boolean ventas;
    private long elegido = NUEVO;
    private String precio = "", lote = "1", stock = "", tope = "", categoria = "", reponer = "";
    private boolean visible = true;
    private String comision = "";
    /** El producto que hay que quitar si se pulsa otra vez «Quitar». */
    private long confirmarQuitar = NADIE;
    /** Un error de aquí (un número mal escrito), antes de mandarlo: una clave de idioma. */
    private String errorLocal = "";
    private PanelUi.Lista lista;
    private int version = -1;

    public VistaTiendaPanel() {
        TiendaCliente.pedirLista(0);
    }

    // ------------------------------------------------------------------ desde fuera (también las pruebas)

    /** Cambia a «Ventas» (o a «Productos»). */
    public void ventas(boolean si) {
        ventas = si;
        confirmarQuitar = NADIE;
        if (si) TiendaCliente.pedirVentas(Long.MAX_VALUE);
        else TiendaCliente.pedirLista(0);
        rehacer();
    }

    /** Elige un producto (o {@link #NUEVO}) y rellena el formulario con lo suyo. */
    public void elegir(long id) {
        elegido = id;
        confirmarQuitar = NADIE;
        errorLocal = "";
        TiendaCliente.LineaPanel p = producto();
        if (p == null) {
            elegido = NUEVO;
            precio = "";
            lote = "1";
            stock = "";
            tope = "";
            categoria = "";
            visible = true;
        } else {
            precio = String.valueOf(p.precio());
            lote = String.valueOf(p.lote());
            stock = p.stock() < 0 ? "" : String.valueOf(p.stock());
            tope = p.tope() > 0 ? String.valueOf(p.tope()) : "";
            categoria = p.categoria();
            visible = p.visible();
        }
        reponer = "";
        rehacer();
    }

    /** Rellena el formulario (para las pruebas). */
    public void rellenar(String precio, String lote, String stock, String tope, String categoria) {
        this.precio = precio;
        this.lote = lote;
        this.stock = stock;
        this.tope = tope;
        this.categoria = categoria;
        rehacer();
    }

    private TiendaCliente.LineaPanel producto() {
        for (TiendaCliente.LineaPanel p : TiendaCliente.PRODUCTOS)
            if (p.id() == elegido) return p;
        return null;
    }

    // ------------------------------------------------------------------ medidas

    private int izq() {
        return Math.max(140, Math.min(230, w * 2 / 5));
    }

    private int dx() {
        return x + izq() + ENTRE;
    }

    private int dw() {
        return w - izq() - ENTRE;
    }

    /** El formulario va en dos columnas: cada una, su rótulo y su caja. */
    private int columna() {
        return (dw() - ENTRE) / 2;
    }

    private int rotulo() {
        return Math.min(84, columna() * 9 / 20);
    }

    private int colX(int c) {
        return dx() + c * (columna() + ENTRE);
    }

    /** Dónde empieza la caja de la columna {@code c}, y lo que mide. */
    private int cajaX(int c) {
        return colX(c) + rotulo();
    }

    private int cajaW() {
        return columna() - rotulo();
    }

    // ------------------------------------------------------------------ widgets

    @Override
    public boolean usaPie() {
        return true;
    }

    @Override
    protected void iniciar() {
        version = TiendaCliente.versionPanel;
        int izq = izq();
        anadir(CycleButton.<Boolean>builder(v -> Component.translatable(v ? "panel.nova3.tienda.modo.ventas" : "panel.nova3.tienda.modo.productos"))
                .withValues(false, true).withInitialValue(ventas)
                .create(x, y, izq, BOTON, Component.translatable("panel.nova3.tienda.ver"), (b, v) -> ventas(v)));
        if (ventas) iniciarVentas(izq);
        else iniciarProductos(izq);
    }

    private EditBox caja(int cx, int cy, int ancho, String valor, int max, String pista, java.util.function.Consumer<String> alCambiar, boolean numeros) {
        EditBox c = anadir(new EditBox(PanelUi.letra(), cx + 1, cy + 1, ancho - 2, BOTON - 2, Component.literal(pista)));
        c.setMaxLength(max);
        if (numeros) c.setFilter(t -> t.chars().allMatch(Character::isDigit));
        c.setValue(valor);
        c.setResponder(t -> {
            alCambiar.accept(t);
            errorLocal = "";
        });
        if (!pista.isEmpty()) c.setHint(Component.translatable(pista));
        return c;
    }

    private void iniciarProductos(int izq) {
        PanelUi.Lista antes = lista;
        lista = anadir(new PanelUi.Lista(x, y + CABEZA, izq, h - CABEZA, FILA));
        List<PanelUi.Fila> filas = new ArrayList<>();
        filas.add(new PanelUi.Fila(NUEVO, Component.translatable("panel.nova3.tienda.nuevo"), (g, fx, fy, fw, fh, mx, my, encima) -> {
            ItemStack mano = mano();
            if (!mano.isEmpty()) g.renderItem(mano, fx + 2, fy + 3);
            PanelUi.texto(g, "+ " + I18n.get("panel.nova3.tienda.nuevo"), fx + 22, fy + 3, fw - 26, PanelUi.VERDE);
            PanelUi.texto(g, mano.isEmpty() ? I18n.get("panel.nova3.tienda.mano_vacia") : mano.getHoverName().getString(), fx + 22, fy + 13, fw - 26,
                    PanelUi.GRIS);
        }, (mx, my, fx, fy, fw) -> elegir(NUEVO)));
        for (TiendaCliente.LineaPanel p : TiendaCliente.PRODUCTOS)
            filas.add(new PanelUi.Fila(p.id(), p.objeto().getHoverName(), (g, fx, fy, fw, fh, mx, my, encima) -> {
                g.renderItem(p.objeto(), fx + 2, fy + 3);
                String precio = BancoUi.importe(p.precio());
                int ap = PanelUi.letra().width(precio) + 4;
                PanelUi.texto(g, p.objeto().getHoverName().getString(), fx + 22, fy + 3, fw - 26 - ap, p.visible() ? PanelUi.BLANCO : PanelUi.APAGADO);
                PanelUi.derecha(g, precio, fx + fw - 4, fy + 3, PanelUi.AMARILLO);
                String abajo = (p.stock() < 0 ? I18n.get("panel.nova3.tienda.sin_limite") : I18n.get("panel.nova3.tienda.quedan", p.stock()))
                        + (p.categoria().isEmpty() ? "" : " · " + p.categoria()) + (p.visible() ? "" : " · " + I18n.get("panel.nova3.tienda.oculto"));
                PanelUi.texto(g, abajo, fx + 22, fy + 13, fw - 26, p.stock() == 0 ? PanelUi.ROJO : PanelUi.GRIS);
            }, (mx, my, fx, fy, fw) -> elegir(p.id())));
        if (TiendaCliente.productosHayMas && !TiendaCliente.PRODUCTOS.isEmpty()) {
            long ultimo = TiendaCliente.PRODUCTOS.get(TiendaCliente.PRODUCTOS.size() - 1).id();
            filas.add(new PanelUi.Fila(MAS, Component.translatable("panel.nova3.tienda.mas"), (g, fx, fy, fw, fh, mx, my, encima) ->
                    PanelUi.centrado(g, I18n.get("panel.nova3.tienda.mas"), fx + fw / 2, fy + 8, fw - 6, PanelUi.GRIS),
                    (mx, my, fx, fy, fw) -> TiendaCliente.pedirLista(ultimo)));
        }
        lista.poner(filas, elegido);
        lista.seguir(antes);

        // el formulario
        TiendaCliente.LineaPanel p = producto();
        if (elegido != NUEVO && p == null) elegido = NUEVO;
        int cw = cajaW(), fy = y + CABEZA;
        caja(cajaX(0), fy, cw, precio, 10, "", t -> precio = t, true);
        caja(cajaX(1), fy, cw, lote, 5, "", t -> lote = t, true);
        // el stock solo se escribe al poner a la venta; después se cambia con «Reponer» (editar no lo toca: el de aquí podría ser viejo)
        if (p == null) caja(cajaX(0), fy + FILA, cw, stock, 7, "panel.nova3.tienda.pista.sin_limite", t -> stock = t, true);
        caja(cajaX(1), fy + FILA, cw, tope, 5, "panel.nova3.tienda.pista.sin_tope", t -> tope = t, true);
        caja(cajaX(0), fy + 2 * FILA, cw, categoria, Tienda.MAX_CATEGORIA, "panel.nova3.tienda.pista.sin_categoria", t -> categoria = t, false);
        anadir(CycleButton.onOffBuilder(visible).create(colX(1), fy + 2 * FILA, columna(), BOTON, Component.translatable("panel.nova3.tienda.visible"),
                (b, v) -> visible = v));
        if (p != null) {
            caja(cajaX(0), fy + 3 * FILA, cw, reponer, 7, "", t -> reponer = t, true);
            Button b = boton(colX(1), fy + 3 * FILA, columna(), Component.translatable("panel.nova3.tienda.reponer"), null, x -> reponer());
            b.active = p.stock() >= 0;
        }

        // los botones de abajo
        botonPie(0, 2, Component.translatable(p == null ? "panel.nova3.tienda.anadir" : "panel.nova3.tienda.guardar"), b -> guardar());
        Button quitar = botonPie(1, 2, Component.translatable(confirmarQuitar == elegido ? "panel.nova3.tienda.quitar_seguro" : "panel.nova3.tienda.quitar"),
                b -> quitar());
        quitar.active = p != null;
    }

    private void iniciarVentas(int izq) {
        int fy = y + CABEZA + 5 * 12 + 18;
        caja(x, fy, 50, comision, 2, "", t -> comision = t, true);
        boton(x + 54, fy, izq - 54, Component.translatable("panel.nova3.tienda.guardar_comision"), "panel.nova3.tienda.comision_ayuda",
                b -> guardarComision());

        PanelUi.Lista antes = lista;
        lista = anadir(new PanelUi.Lista(dx(), y, dw(), h, FILA));
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (TiendaCliente.Compra v : TiendaCliente.VENTAS)
            filas.add(new PanelUi.Fila(v.n(), Component.literal(v.comprador()), (g, fx, fy2, fw, fh, mx, my, encima) -> {
                g.renderItem(v.objeto(), fx + 2, fy2 + 3);
                String total = BancoUi.importe(v.total());
                int at = PanelUi.letra().width(total) + 4;
                PanelUi.texto(g, v.comprador() + " · " + v.unidades() + "× " + v.objeto().getHoverName().getString(), fx + 22, fy2 + 3, fw - 26 - at,
                        PanelUi.BLANCO);
                PanelUi.derecha(g, total, fx + fw - 4, fy2 + 3, PanelUi.AMARILLO);
                String abajo = BancoUi.cuando(v.cuando()) + (v.comision() > 0 ? " · " + I18n.get("panel.nova3.tienda.de_comision", BancoUi.importe(v.comision())) : "");
                PanelUi.texto(g, abajo, fx + 22, fy2 + 13, fw - 26, PanelUi.GRIS);
            }, null));
        if (TiendaCliente.ventasHayMas && !TiendaCliente.VENTAS.isEmpty()) {
            long ultima = TiendaCliente.VENTAS.get(TiendaCliente.VENTAS.size() - 1).n();
            filas.add(new PanelUi.Fila(MAS, Component.translatable("panel.nova3.tienda.mas"), (g, fx, fy2, fw, fh, mx, my, encima) ->
                    PanelUi.centrado(g, I18n.get("panel.nova3.tienda.mas"), fx + fw / 2, fy2 + 8, fw - 6, PanelUi.GRIS),
                    (mx, my, fx, fy2, fw) -> TiendaCliente.pedirVentas(ultima)));
        }
        lista.poner(filas, null);
        lista.seguir(antes);
        botonPie(0, 1, Component.translatable("panel.nova3.tienda.actualizar"), b -> TiendaCliente.pedirVentas(Long.MAX_VALUE));
    }

    private static ItemStack mano() {
        return Minecraft.getInstance().player == null ? ItemStack.EMPTY : Minecraft.getInstance().player.getMainHandItem();
    }

    // ------------------------------------------------------------------ acciones

    private static long numero(String t, long siVacio) {
        if (t.isBlank()) return siVacio;
        try {
            return Long.parseLong(t.trim());
        } catch (NumberFormatException e) {
            return Long.MIN_VALUE;
        }
    }

    /** Pone a la venta lo de la mano, o guarda los cambios del elegido. */
    public void guardar() {
        TiendaCliente.LineaPanel p = producto();
        long pr = numero(precio, Long.MIN_VALUE), lo = numero(lote, 1), st = p != null ? p.stock() : numero(stock, -1), to = numero(tope, 0);
        if (pr == Long.MIN_VALUE || lo == Long.MIN_VALUE || st == Long.MIN_VALUE || to == Long.MIN_VALUE || lo > Integer.MAX_VALUE
                || st > Integer.MAX_VALUE || to > Integer.MAX_VALUE) {
            errorLocal = "panel.nova3.tienda.error.numero";
            return;
        }
        String cat = categoria.strip();
        TiendaCliente.panel(p == null ? "anadir" : "editar", b -> {
            if (p != null) b.writeVarLong(p.id());
            b.writeVarLong(pr);
            b.writeVarInt((int) lo);
            b.writeInt((int) st);
            b.writeVarInt((int) to);
            b.writeUtf(cat, Tienda.MAX_CATEGORIA * 4);
            b.writeBoolean(visible);
        });
    }

    private void reponer() {
        TiendaCliente.LineaPanel p = producto();
        long n = numero(reponer, Long.MIN_VALUE);
        if (p == null) return;
        if (n == Long.MIN_VALUE || n > Integer.MAX_VALUE) {
            errorLocal = "panel.nova3.tienda.error.numero";
            return;
        }
        TiendaCliente.panel("reponer", b -> {
            b.writeVarLong(p.id());
            b.writeVarInt((int) n);
        });
        reponer = "";
    }

    /** «Quitar» pide confirmación: la segunda vez lo quita. */
    public void quitar() {
        TiendaCliente.LineaPanel p = producto();
        if (p == null) return;
        if (confirmarQuitar != p.id()) {
            confirmarQuitar = p.id();
            rehacer();
            return;
        }
        TiendaCliente.panel("quitar", b -> b.writeVarLong(p.id()));
        confirmarQuitar = NADIE;
        elegido = NUEVO;
        elegir(NUEVO);
    }

    private void guardarComision() {
        long n = numero(comision, Long.MIN_VALUE);
        if (n == Long.MIN_VALUE || n > Tienda.COMISION_MAX) {
            errorLocal = "panel.nova3.tienda.error.comision";
            return;
        }
        TiendaCliente.panel("comision", b -> b.writeVarInt((int) n));
        TiendaCliente.pedirVentas(Long.MAX_VALUE);
    }

    // ------------------------------------------------------------------ dibujar

    @Override
    public void tic() {
        if (version != TiendaCliente.versionPanel) {
            version = TiendaCliente.versionPanel;
            if (ventas && comision.isEmpty() && TiendaCliente.ventasLlegadas) comision = String.valueOf(TiendaCliente.panelComision);
            // al guardar, lo que venga del servidor manda: el formulario se rellena otra vez con lo guardado
            if (!ventas && elegido != NUEVO && TiendaCliente.hayAviso() && TiendaCliente.aviso.isEmpty()) {
                long e = elegido;
                elegir(e);
            }
            rehacer();
        }
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        if (!TiendaCliente.panelAbierta) {
            PanelUi.texto(g, I18n.get("panel.nova3.tienda.cerrada"), dx(), y + 6, dw(), PanelUi.ROJO);
            return;
        }
        if (ventas) dibujarVentas(g);
        else dibujarProductos(g);
    }

    private void dibujarProductos(GuiGraphics g) {
        int dx = dx(), dw = dw();
        TiendaCliente.LineaPanel p = producto();
        ItemStack icono = p != null ? p.objeto() : mano();
        String nombre = p != null ? p.objeto().getHoverName().getString()
                : icono.isEmpty() ? I18n.get("panel.nova3.tienda.mano_vacia") : I18n.get("panel.nova3.tienda.vender", icono.getHoverName().getString());
        if (!icono.isEmpty()) g.renderItem(icono, dx, y + 2);
        PanelUi.texto(g, nombre, dx + 20, y + 2, dw - 20, p == null ? PanelUi.VERDE : PanelUi.BLANCO);
        String sub = p != null ? "#" + p.id() + " · " + I18n.get("panel.nova3.tienda.puesto_por", p.autor())
                : I18n.get("panel.nova3.tienda.resumen", TiendaCliente.panelTotal, TiendaCliente.panelMax, TiendaCliente.panelComision);
        PanelUi.texto(g, sub, dx + 20, y + 12, dw - 20, PanelUi.GRIS);
        String[] rotulos = {"precio", "lote", "stock", "tope", "categoria"};
        for (int i = 0; i < rotulos.length; i++)
            PanelUi.texto(g, I18n.get("panel.nova3.tienda.campo." + rotulos[i]), colX(i % 2), y + CABEZA + (i / 2) * FILA + 6, rotulo() - 4, PanelUi.GRIS);
        if (p != null)
            PanelUi.texto(g, p.stock() < 0 ? I18n.get("panel.nova3.tienda.sin_limite") : String.valueOf(p.stock()), cajaX(0) + 4, y + CABEZA + FILA + 6,
                    cajaW() - 4, PanelUi.BLANCO);
        int ay = y + CABEZA + 3 * FILA + 2;
        if (p != null) {
            PanelUi.texto(g, I18n.get("panel.nova3.tienda.campo.reponer"), dx, ay + 4, rotulo() - 4, PanelUi.GRIS);
            ay += FILA;
        }
        // el máximo de cada cosa, para que no haya que adivinarlo
        PanelUi.texto(g, I18n.get("panel.nova3.tienda.limites", BancoUi.importe(TiendaCliente.panelPrecioMax), TiendaCliente.panelMaxPorCompra), dx, ay, dw,
                PanelUi.APAGADO);
        aviso(g, dx, ay + 12, dw);
    }

    private void dibujarVentas(GuiGraphics g) {
        int ty = y + CABEZA, izq = izq();
        PanelUi.rotulo(g, new ItemStack(Items.EMERALD), I18n.get("panel.nova3.tienda.hoy"), x, ty + 4, izq);
        ty += 18;
        PanelUi.texto(g, I18n.get("panel.nova3.tienda.hoy_ventas", TiendaCliente.hoyVentas), x, ty, izq, PanelUi.BLANCO);
        PanelUi.texto(g, I18n.get("panel.nova3.tienda.hoy_total", BancoUi.importe(TiendaCliente.hoyTotal)), x, ty + 12, izq, PanelUi.BLANCO);
        PanelUi.texto(g, I18n.get("panel.nova3.tienda.hoy_comision", BancoUi.importe(TiendaCliente.hoyComision)), x, ty + 24, izq, PanelUi.BLANCO);
        PanelUi.texto(g, I18n.get("panel.nova3.tienda.recaudado", BancoUi.importe(TiendaCliente.recaudado)), x, ty + 36, izq, PanelUi.GRIS);
        PanelUi.texto(g, I18n.get("panel.nova3.tienda.comision_actual", TiendaCliente.panelComision), x, ty + 50, izq, PanelUi.AMARILLO);
        aviso(g, x, y + CABEZA + 5 * 12 + 18 + BOTON + 6, izq);
        if (TiendaCliente.VENTAS.isEmpty() && TiendaCliente.ventasLlegadas)
            PanelUi.texto(g, I18n.get("panel.nova3.tienda.sin_ventas"), dx() + 4, y + 6, dw() - 8, PanelUi.GRIS);
    }

    private void aviso(GuiGraphics g, int ax, int ay, int ancho) {
        if (!errorLocal.isEmpty()) {
            PanelUi.texto(g, I18n.get(errorLocal), ax, ay, ancho, PanelUi.ROJO);
            return;
        }
        if (!TiendaCliente.hayAviso()) return;
        String a = TiendaCliente.aviso;
        PanelUi.texto(g, a.isEmpty() ? I18n.get("panel.nova3.tienda.hecho") : I18n.get("panel.nova3.tienda.error." + a), ax, ay, ancho,
                a.isEmpty() ? PanelUi.VERDE : PanelUi.ROJO);
    }
}
