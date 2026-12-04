package com.nova3.client.admin;

import com.nova3.admin.Panel;
import com.nova3.admin.Rango;
import com.nova3.admin.Rangos;
import com.nova3.admin.Seccion;
import com.nova3.admin.Secciones;
import com.nova3.client.movil.ui.CampoTexto;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * La sección Rangos: la lista de rangos a la izquierda y, a la derecha, el rango elegido para cambiarle el nombre, la
 * etiqueta, el color y las secciones del panel que da. Los cambios se quedan aquí hasta pulsar «Guardar».
 */
public class VistaRangos extends VistaPanel {

    private static final int FILA = 18, IZQ = 108, HUECO = 10, CAMPO = 16, MUESTRA = 12, BOTON = 16;

    private final PanelUi.Filas lista = new PanelUi.Filas();
    private final CampoTexto nombre = new CampoTexto(Rangos.MAX_NOMBRE, ""), etiqueta = new CampoTexto(Rangos.MAX_ETIQUETA, "");
    private String elegido;
    private int color;
    private final Set<String> secciones = new LinkedHashSet<>();
    /** La versión de los datos del servidor con la que se rellenó el borrador, y si se acaba de pedir un rango nuevo. */
    private int version = -1;
    private boolean esperandoNuevo, seguro;
    /** El rango tal como estaba en el servidor cuando se cargó en el borrador. */
    private Rango cargado;
    private int rangosAntes;

    /** Las secciones que un rango puede dar: las que no son solo de op. */
    private static List<Seccion> repartibles() {
        List<Seccion> l = new ArrayList<>();
        for (Seccion s : Secciones.todas())
            if (!s.soloOp() && I18n.exists("panel.nova3.seccion." + s.id())) l.add(s);
        return l;
    }

    /** Elige ese rango (como si se hiciera clic en su fila) y carga sus datos en el borrador. */
    public void elegir(String id) {
        elegido = id;
        seguro = false;
        cargar();
    }

    private void cargar() {
        version = PanelCliente.version;
        Rango r = PanelCliente.rango(elegido);
        cargado = r;
        if (r == null) {
            elegido = null;
            return;
        }
        nombre.poner(r.nombre());
        etiqueta.poner(r.etiqueta());
        color = r.color();
        secciones.clear();
        secciones.addAll(r.secciones());
    }

    /** Si el borrador es distinto de lo que tiene el servidor. */
    private boolean cambiado() {
        Rango r = PanelCliente.rango(elegido);
        return r != null && !(r.nombre().equals(nombre.texto().strip()) && r.etiqueta().equals(etiqueta.texto().strip())
                && r.color() == color && r.secciones().equals(secciones));
    }

    private boolean vale() {
        return !nombre.texto().isBlank();
    }

    private void guardar() {
        if (elegido == null || !cambiado() || !vale()) return;
        String id = elegido, n = nombre.texto().strip(), e = etiqueta.texto().strip();
        int c = color;
        List<String> s = new ArrayList<>(secciones);
        PanelCliente.accion(Panel.RANGOS, "editar", b -> {
            b.writeUtf(id);
            b.writeUtf(n);
            b.writeUtf(e);
            b.writeVarInt(c);
            b.writeCollection(s, (bb, seccion) -> bb.writeUtf(seccion));
        });
    }

    @Override
    public void tic() {
        nombre.tic();
        etiqueta.tic();
        if (version == PanelCliente.version) return;
        // han llegado datos del servidor: si se acaba de crear un rango, se elige; si no, se refresca el borrador
        if (esperandoNuevo && PanelCliente.RANGOS.size() > rangosAntes) {
            esperandoNuevo = false;
            elegir(PanelCliente.RANGOS.get(PanelCliente.RANGOS.size() - 1).id());
            nombre.foco = true;
            etiqueta.foco = false;
            return;
        }
        version = PanelCliente.version;
        Rango r = PanelCliente.rango(elegido);
        if (r == null) {
            // no hay ninguno elegido, o el elegido ya no existe: el primero
            elegido = null;
            nombre.foco = etiqueta.foco = false;
            if (!PanelCliente.RANGOS.isEmpty()) elegir(PanelCliente.RANGOS.get(0).id());
        } else if (!r.equals(cargado)) cargar();
        // si el rango elegido no ha cambiado en el servidor, lo que se esté escribiendo se queda como está
    }

    // ---- dónde está cada cosa (a la derecha de la lista)

    private int dx() {
        return x + IZQ + HUECO;
    }

    private int dw() {
        return w - IZQ - HUECO;
    }

    private int anchoNombre() {
        return (dw() - 6) * 3 / 5;
    }

    private int yColores() {
        return y + 11 + CAMPO + 8 + 11;
    }

    private int xColor(int i) {
        return dx() + (i % 8) * (MUESTRA + 3);
    }

    private int yColor(int i) {
        return yColores() + (i / 8) * (MUESTRA + 3);
    }

    private int ySecciones() {
        return yColores() + 2 * (MUESTRA + 3) + 6 + 11;
    }

    private int anchoSeccion() {
        return (dw() - 6) / 2;
    }

    private int xSeccion(int i) {
        return dx() + (i % 2) * (anchoSeccion() + 6);
    }

    private int ySeccion(int i) {
        return ySecciones() + (i / 2) * 18;
    }

    private int yMuestra() {
        return yBotones() - 8 - 18;
    }

    private int yBotones() {
        return y + h - BOTON;
    }

    private int yNuevo() {
        return y + h - BOTON;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        if (version == -1) tic();
        List<Rango> rs = PanelCliente.RANGOS;
        PanelUi.rotulo(g, I18n.get("panel.nova3.rangos.cuantos", rs.size(), Rangos.MAX_RANGOS), x, y);
        lista.colocar(x, y + 13, IZQ, h - 13 - BOTON - 6, FILA, rs.size());
        int encima = lista.filaEn(mx, my);
        lista.dibujar(g, () -> {
            for (int i = 0; i < rs.size(); i++) {
                Rango r = rs.get(i);
                int fy = lista.yDe(i);
                boolean actual = r.id().equals(elegido);
                if (actual || i == encima) Ui.redondo(g, x, fy, IZQ - 4, FILA - 2, 3, actual ? PanelUi.ELEGIDO : PanelUi.ENCIMA);
                Ui.redondo(g, x + 6, fy + 4, 8, 8, 2, PanelUi.color(r.color()));
                Ui.texto(g, Ui.cortar(r.nombre(), IZQ - 28), x + 19, fy + 4, Ui.TEXTO);
            }
        });
        boolean lleno = rs.size() >= Rangos.MAX_RANGOS;
        PanelUi.boton(g, x, yNuevo(), IZQ - 4, BOTON, I18n.get(lleno ? "panel.nova3.rangos.lleno" : "panel.nova3.rangos.nuevo"),
                Ui.TARJETA, lleno ? PanelUi.APAGADO : Ui.ACENTO, !lleno && Ui.dentro(mx, my, x, yNuevo(), IZQ - 4, BOTON));

        int dx = dx(), dw = dw();
        Ui.rect(g, x + IZQ + HUECO / 2 - 1, y, 1, h, Ui.LINEA);
        if (PanelCliente.rango(elegido) == null) {
            Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.rangos.elige"), dw), dx, y + 13 + 4, Ui.TEXTO2);
            return;
        }

        // nombre y etiqueta
        int an = anchoNombre();
        PanelUi.rotulo(g, I18n.get("panel.nova3.rangos.nombre"), dx, y);
        PanelUi.rotulo(g, I18n.get("panel.nova3.rangos.etiqueta"), dx + an + 6, y);
        nombre.dibujar(g, dx, y + 11, an, CAMPO);
        etiqueta.dibujar(g, dx + an + 6, y + 11, dw - an - 6, CAMPO);

        // color
        PanelUi.rotulo(g, I18n.get("panel.nova3.rangos.color"), dx, yColores() - 11);
        for (int i = 0; i < Rangos.COLORES; i++) {
            int cx = xColor(i), cy = yColor(i);
            boolean encimaC = Ui.dentro(mx, my, cx, cy, MUESTRA, MUESTRA);
            if (i == color) Ui.redondo(g, cx - 2, cy - 2, MUESTRA + 4, MUESTRA + 4, 3, Ui.TEXTO);
            else Ui.redondo(g, cx - 1, cy - 1, MUESTRA + 2, MUESTRA + 2, 3, encimaC ? Ui.TEXTO2 : 0xFF3A444F);
            Ui.redondo(g, cx, cy, MUESTRA, MUESTRA, 2, PanelUi.color(i));
        }

        // secciones que da
        PanelUi.rotulo(g, Ui.cortar(I18n.get("panel.nova3.rangos.puede"), dw), dx, ySecciones() - 11);
        List<Seccion> rep = repartibles();
        for (int i = 0; i < rep.size(); i++) {
            String id = rep.get(i).id();
            int sx = xSeccion(i), sy = ySeccion(i), sw = anchoSeccion();
            Ui.redondo(g, sx, sy, sw, 16, 3, Ui.dentro(mx, my, sx, sy, sw, 16) ? PanelUi.ENCIMA : Ui.TARJETA);
            Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.seccion." + id), sw - 34), sx + 6, sy + 4, Ui.TEXTO);
            Ui.interruptor(g, sx + sw - 25, sy + 2, secciones.contains(id));
        }

        // cómo queda: la etiqueta delante del nombre de quien mira
        String rotulo = I18n.get("panel.nova3.rangos.asi"), e = etiqueta.texto().strip(), yo = Minecraft.getInstance().getUser().getName();
        Ui.redondo(g, dx, yMuestra(), dw, 18, 3, Ui.TARJETA);
        Ui.texto(g, rotulo, dx + 7, yMuestra() + 5, Ui.TEXTO2);
        int tx = dx + 7 + Ui.ancho(rotulo) + 10, queda = dx + dw - 7 - tx;
        if (!e.isEmpty()) {
            String corta = Ui.cortar(e, queda);
            Ui.texto(g, corta, tx, yMuestra() + 5, PanelUi.color(color));
            tx += Ui.ancho(corta) + 4;
            queda = dx + dw - 7 - tx;
        }
        if (queda > 12) Ui.texto(g, Ui.cortar(yo, queda), tx, yMuestra() + 5, Ui.TEXTO);

        // guardar y borrar
        boolean cambiado = cambiado(), puede = cambiado && vale();
        int bw = 64;
        PanelUi.boton(g, dx + dw - bw, yBotones(), bw, BOTON, I18n.get(cambiado ? "panel.nova3.rangos.guardar" : "panel.nova3.rangos.guardado"),
                puede ? Ui.ACENTO : Ui.TARJETA, puede ? 0xFF0F1419 : PanelUi.APAGADO, puede && Ui.dentro(mx, my, dx + dw - bw, yBotones(), bw, BOTON));
        PanelUi.boton(g, dx, yBotones(), bw, BOTON, I18n.get(seguro ? "panel.nova3.rangos.seguro" : "panel.nova3.rangos.borrar"),
                seguro ? Ui.ROJO : Ui.TARJETA, seguro ? Ui.BLANCO : Ui.ROJO, Ui.dentro(mx, my, dx, yBotones(), bw, BOTON));
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        boolean eraSeguro = seguro;
        seguro = false;
        int i = lista.filaEn(mx, my);
        if (i >= 0 && i < PanelCliente.RANGOS.size()) {
            Ui.clic();
            nombre.foco = etiqueta.foco = false;
            elegir(PanelCliente.RANGOS.get(i).id());
            return true;
        }
        if (Ui.dentro(mx, my, x, yNuevo(), IZQ - 4, BOTON)) {
            if (PanelCliente.RANGOS.size() >= Rangos.MAX_RANGOS) return true;
            Ui.clic();
            esperandoNuevo = true;
            rangosAntes = PanelCliente.RANGOS.size();
            String porDefecto = I18n.get("panel.nova3.rangos.nuevo");
            PanelCliente.accion(Panel.RANGOS, "crear", b -> b.writeUtf(porDefecto));
            return true;
        }
        if (PanelCliente.rango(elegido) == null) return false;

        int dx = dx(), dw = dw(), an = anchoNombre();
        nombre.foco = Ui.dentro(mx, my, dx, y + 11, an, CAMPO);
        etiqueta.foco = Ui.dentro(mx, my, dx + an + 6, y + 11, dw - an - 6, CAMPO);
        if (nombre.foco || etiqueta.foco) return true;
        for (int k = 0; k < Rangos.COLORES; k++)
            if (Ui.dentro(mx, my, xColor(k) - 1, yColor(k) - 1, MUESTRA + 3, MUESTRA + 3)) {
                Ui.clic();
                color = k;
                return true;
            }
        List<Seccion> rep = repartibles();
        for (int k = 0; k < rep.size(); k++)
            if (Ui.dentro(mx, my, xSeccion(k), ySeccion(k), anchoSeccion(), 16)) {
                Ui.clic();
                String id = rep.get(k).id();
                if (!secciones.remove(id)) secciones.add(id);
                return true;
            }
        int bw = 64;
        if (Ui.dentro(mx, my, dx + dw - bw, yBotones(), bw, BOTON)) {
            if (cambiado() && vale()) {
                Ui.clic();
                guardar();
            }
            return true;
        }
        if (Ui.dentro(mx, my, dx, yBotones(), bw, BOTON)) {
            Ui.clic();
            // borrar pide un segundo clic
            if (eraSeguro) {
                String id = elegido;
                PanelCliente.accion(Panel.RANGOS, "borrar", b -> b.writeUtf(id));
            } else seguro = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        return lista.rueda(mx, my, cuanto);
    }

    @Override
    public boolean tecla(int codigo) {
        if (!escribiendo()) return false;
        if (codigo == GLFW.GLFW_KEY_ENTER || codigo == GLFW.GLFW_KEY_KP_ENTER) {
            guardar();
            return true;
        }
        if (codigo == GLFW.GLFW_KEY_TAB) {
            boolean enNombre = nombre.foco;
            nombre.foco = !enNombre;
            etiqueta.foco = enNombre;
            return true;
        }
        if (codigo == GLFW.GLFW_KEY_ESCAPE) {
            nombre.foco = etiqueta.foco = false;
            return true;
        }
        return nombre.tecla(codigo) || etiqueta.tecla(codigo);
    }

    @Override
    public boolean letra(char letra) {
        return nombre.letra(letra) || etiqueta.letra(letra);
    }

    @Override
    public boolean escribiendo() {
        return nombre.foco || etiqueta.foco;
    }
}
