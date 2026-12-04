package com.nova3.client.admin;

import com.nova3.admin.Creativo;
import com.nova3.admin.Panel;
import com.nova3.admin.Rango;
import com.nova3.admin.Rangos;
import com.nova3.admin.Seccion;
import com.nova3.admin.Secciones;
import com.nova3.client.movil.ui.CampoTexto;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * La sección Rangos: la lista de rangos a la izquierda y, a la derecha, el rango elegido en tres pestañas:
 * <ul>
 *   <li><b>Rango</b>: nombre, etiqueta y color;</li>
 *   <li><b>Permisos</b>: las secciones del panel que da y lo que deja coger en creativo (con su selector de pestañas
 *       del creativo y objetos sueltos);</li>
 *   <li><b>Miembros</b>: quién lo tiene, esté conectado o no, y quitárselo.</li>
 * </ul>
 * Los cambios de las dos primeras se quedan aquí hasta pulsar «Guardar».
 */
public class VistaRangos extends VistaPanel {

    private static final int FILA = 18, IZQ = 108, HUECO = 10, CAMPO = 16, MUESTRA = 12, BOTON = 16, TIRA = 14, ARRIBA = 21;
    /** El selector del creativo: alto de la fila de una pestaña, lado de la casilla de un objeto. */
    private static final int FILA_PESTANA = 20, CELDA = 18;
    /** Las pestañas del rango elegido. */
    public static final int RANGO = 0, PERMISOS = 1, MIEMBROS = 2;
    private static final String[] NOMBRES = {"rango", "permisos", "miembros"};
    /** El fondo de la casilla de un objeto permitido. */
    private static final int PERMITIDO = 0xFF1D3A2B;

    private final PanelUi.Filas lista = new PanelUi.Filas(), filasMiembros = new PanelUi.Filas(), filasPestanas = new PanelUi.Filas(),
            filasObjetos = new PanelUi.Filas();
    private final CampoTexto nombre = new CampoTexto(Rangos.MAX_NOMBRE, ""), etiqueta = new CampoTexto(Rangos.MAX_ETIQUETA, "");
    private String elegido;
    private int pestana = RANGO;
    private int color;
    private final Set<String> secciones = new LinkedHashSet<>();
    /** La versión de los datos del servidor con la que se rellenó el borrador, y si se acaba de pedir un rango nuevo. */
    private int version = -1;
    private boolean esperandoNuevo, seguro;
    /** El rango tal como estaba en el servidor cuando se cargó en el borrador. */
    private Rango cargado;
    private int rangosAntes;

    // ---- el creativo del rango elegido
    /** Lo que llegó del servidor y está cargado en el borrador, o null mientras no llega. */
    private PanelCliente.CreativoDeRango creativoCargado;
    /** La última petición hecha: para no repetirla mientras no cambie nada. */
    private String creativoPedido = "";
    private boolean limitado, nuevosEnPestanas;
    /** Todos los objetos permitidos en el borrador (los de las pestañas enteras incluidos). */
    private final Set<Item> objetos = new HashSet<>();
    /** El selector: si está abierto y, dentro, la pestaña del creativo en la que se ha entrado (null: la lista de pestañas). */
    private boolean eligiendo;
    private CreativeModeTab dentro;
    /** Las pestañas del creativo y sus objetos (se calculan al abrir el selector) y cuáles están enteras en el borrador. */
    private List<CreativeModeTab> pestanasCreativo;
    private final Map<CreativeModeTab, List<Item>> objetosDe = new HashMap<>();
    private Set<String> enteras;

    // ---- quién tiene el rango elegido
    private String miembrosPedidos = "";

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
        eligiendo = false;
        dentro = null;
        creativoCargado = null;
        creativoPedido = "";
        // lo que el servidor contestó al guardar otro rango (o este, otra vez) ya no viene a cuento
        PanelCliente.creativoGuardado = null;
        miembrosPedidos = "";
        cargar();
    }

    /** Cambia a esa pestaña del rango elegido ({@link #RANGO}, {@link #PERMISOS} o {@link #MIEMBROS}). */
    public void pestana(int cual) {
        pestana = cual;
        eligiendo = false;
        dentro = null;
        seguro = false;
        nombre.foco = etiqueta.foco = false;
        miembrosPedidos = "";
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

    // ------------------------------------------------------------------ el creativo del borrador

    private List<CreativeModeTab> pestanasCreativo() {
        if (pestanasCreativo == null) {
            pestanasCreativo = CreativoCliente.pestanas();
            objetosDe.clear();
            for (CreativeModeTab t : pestanasCreativo) objetosDe.put(t, CreativoCliente.objetos(t));
            enteras = null;
        }
        return pestanasCreativo;
    }

    private List<Item> objetosDe(CreativeModeTab t) {
        pestanasCreativo();
        return objetosDe.getOrDefault(t, List.of());
    }

    /** Las pestañas del creativo que el borrador permite enteras. */
    private Set<String> enteras() {
        if (enteras == null) {
            enteras = new LinkedHashSet<>();
            for (CreativeModeTab t : pestanasCreativo())
                if (objetos.containsAll(objetosDe(t))) enteras.add(CreativoCliente.id(t));
        }
        return enteras;
    }

    private int permitidosDe(CreativeModeTab t) {
        int n = 0;
        for (Item i : objetosDe(t))
            if (objetos.contains(i)) n++;
        return n;
    }

    /** Si el servidor ya ha mandado el creativo de este rango y está en el borrador. */
    public boolean creativoListo() {
        return creativoCargado != null;
    }

    /** Pone o quita el límite del creativo en el borrador. */
    public void limitar(boolean si) {
        if (!creativoListo()) return;
        limitado = si;
    }

    /** Marca o desmarca en el borrador una pestaña entera del creativo. */
    public void marcarPestana(CreativeModeTab t, boolean si) {
        if (!creativoListo()) return;
        if (si) objetos.addAll(objetosDe(t));
        else {
            // se quitan sus objetos, menos los que también están en otra pestaña que sigue entera
            Set<Item> seQuedan = new HashSet<>();
            for (CreativeModeTab otra : pestanasCreativo())
                if (otra != t && enteras().contains(CreativoCliente.id(otra))) seQuedan.addAll(objetosDe(otra));
            for (Item i : objetosDe(t))
                if (!seQuedan.contains(i)) objetos.remove(i);
        }
        enteras = null;
    }

    /** Marca o desmarca en el borrador un objeto suelto. */
    public void marcar(Item objeto, boolean si) {
        if (!creativoListo()) return;
        if (si) objetos.add(objeto);
        else objetos.remove(objeto);
        enteras = null;
    }

    /** La pestaña del creativo con ese id ({@code minecraft:building_blocks}), o null. */
    public CreativeModeTab pestanaCreativo(String id) {
        for (CreativeModeTab t : pestanasCreativo())
            if (CreativoCliente.id(t).equals(id)) return t;
        return null;
    }

    /** Abre el selector del creativo (la lista de pestañas) o, con una pestaña, entra en ella. */
    public void abrirSelector(CreativeModeTab enCual) {
        if (!creativoListo()) return;
        pestana = PERMISOS;
        limitado = true;
        eligiendo = true;
        dentro = enCual;
        nombre.foco = etiqueta.foco = false;
    }

    /** Mira si ha llegado el creativo del rango elegido (o si hay que pedirlo) y lo carga en el borrador. */
    private void ponerAlDiaElCreativo() {
        if (elegido == null) return;
        PanelCliente.Resumen res = PanelCliente.resumen(elegido);
        PanelCliente.CreativoDeRango c = PanelCliente.creativo;
        boolean alDia = c != null && c.rango().equals(elegido) && c.limitado() == res.limitado() && (!c.limitado() || c.firma() == res.firma());
        if (!alDia) {
            String peticion = elegido + "/" + res.limitado() + "/" + res.firma();
            if (!peticion.equals(creativoPedido)) {
                creativoPedido = peticion;
                PanelCliente.pedirCreativo(elegido);
            }
            return;
        }
        if (c == creativoCargado) return;
        creativoCargado = c;
        limitado = c.limitado();
        objetos.clear();
        objetos.addAll(c.objetos());
        // una pestaña que se guardó entera y ahora tiene objetos nuevos (otro mod, otra versión): entran en el borrador,
        // y como ya no es igual que lo guardado, «Guardar» se enciende
        nuevosEnPestanas = false;
        if (limitado)
            for (String id : c.pestanas()) {
                CreativeModeTab t = pestanaCreativo(id);
                if (t != null) nuevosEnPestanas |= objetos.addAll(objetosDe(t));
            }
        enteras = null;
    }

    /** Por qué el servidor no ha guardado el creativo de este rango la última vez que se le pidió (la clave del texto), o null. */
    private String motivoCreativo() {
        PanelCliente.CreativoGuardado c = PanelCliente.creativoGuardado;
        if (c == null || c.motivo().isEmpty() || elegido == null) return null;
        // si el paquete no cabía, el servidor no llega a saber de qué rango era
        return c.rango().isEmpty() || c.rango().equals(elegido) ? c.motivo() : null;
    }

    private boolean creativoCambiado() {
        PanelCliente.CreativoDeRango c = creativoCargado;
        if (c == null) return false;
        if (limitado != c.limitado()) return true;
        return limitado && !objetos.equals(c.objetos());
    }

    // ------------------------------------------------------------------ guardar

    private boolean baseCambiada() {
        Rango r = PanelCliente.rango(elegido);
        return r != null && !(r.nombre().equals(nombre.texto().strip()) && r.etiqueta().equals(etiqueta.texto().strip())
                && r.color() == color && r.secciones().equals(secciones));
    }

    /** Si el borrador es distinto de lo que tiene el servidor. */
    private boolean cambiado() {
        return baseCambiada() || creativoCambiado();
    }

    private boolean vale() {
        return !nombre.texto().isBlank() && objetos.size() <= Creativo.MAX_OBJETOS;
    }

    /** Manda el borrador al servidor (como el botón «Guardar»). */
    public void guardar() {
        if (elegido == null || !cambiado() || !vale()) return;
        String id = elegido;
        if (baseCambiada()) {
            String n = nombre.texto().strip(), e = etiqueta.texto().strip();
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
        if (creativoCambiado()) {
            // lo que conteste el servidor a este guardado es lo que cuenta
            PanelCliente.creativoGuardado = null;
            boolean limite = limitado;
            List<String> pestanas = new ArrayList<>(limite ? enteras() : Set.of());
            long[] bits = Creativo.bits(objetos);
            PanelCliente.accion(Panel.RANGOS, "creativo", b -> {
                b.writeUtf(id);
                b.writeBoolean(limite);
                if (!limite) return;
                b.writeCollection(pestanas, (bb, p) -> bb.writeUtf(p));
                b.writeLongArray(bits);
            });
        }
    }

    @Override
    public void tic() {
        nombre.tic();
        etiqueta.tic();
        if (version != PanelCliente.version) {
            // han llegado datos del servidor: si se acaba de crear un rango, se elige; si no, se refresca el borrador
            if (esperandoNuevo && PanelCliente.RANGOS.size() > rangosAntes) {
                esperandoNuevo = false;
                elegir(PanelCliente.RANGOS.get(PanelCliente.RANGOS.size() - 1).id());
                pestana = RANGO;
                nombre.foco = true;
                etiqueta.foco = false;
            } else {
                version = PanelCliente.version;
                Rango r = PanelCliente.rango(elegido);
                if (r == null) {
                    // no hay ninguno elegido, o el elegido ya no existe: el primero
                    elegido = null;
                    nombre.foco = etiqueta.foco = false;
                    if (!PanelCliente.RANGOS.isEmpty()) elegir(PanelCliente.RANGOS.get(0).id());
                } else if (!r.equals(cargado)) cargar();
                // si el rango elegido no ha cambiado en el servidor, lo que se esté escribiendo se queda como está
                miembrosPedidos = "";
            }
        }
        ponerAlDiaElCreativo();
        // quién lo tiene: se pide al abrir la pestaña y cada vez que cambian los datos del servidor
        if (elegido != null && pestana == MIEMBROS && !elegido.equals(miembrosPedidos)) {
            miembrosPedidos = elegido;
            PanelCliente.pedirMiembros(elegido, 0);
        }
    }

    // ------------------------------------------------------------------ dónde está cada cosa (a la derecha de la lista)

    private int dx() {
        return x + IZQ + HUECO;
    }

    private int dw() {
        return w - IZQ - HUECO;
    }

    /** El ancho de la pestaña {@code i} de la tira: iguales, y la última se queda con lo que sobre para llegar al borde. */
    private int anchoTira(int i) {
        int ancho = (dw() - 4) / 3;
        return i == NOMBRES.length - 1 ? dw() - 2 * (ancho + 2) : ancho;
    }

    private int xTira(int i) {
        return dx() + i * ((dw() - 4) / 3 + 2);
    }

    /** Donde empieza el contenido de la pestaña, bajo la tira. */
    private int cy() {
        return y + ARRIBA;
    }

    private int anchoNombre() {
        return (dw() - 6) / 2;
    }

    private int yColores() {
        return cy() + 11 + CAMPO + 8 + 11;
    }

    private int xColor(int i) {
        return dx() + (i % 8) * (MUESTRA + 3);
    }

    private int yColor(int i) {
        return yColores() + (i / 8) * (MUESTRA + 3);
    }

    private int yMuestra() {
        return yColores() + 2 * (MUESTRA + 3) + 7;
    }

    private int anchoSeccion() {
        return (dw() - 6) / 2;
    }

    private int xSeccion(int i) {
        return dx() + (i % 2) * (anchoSeccion() + 6);
    }

    private int ySeccion(int i) {
        return cy() + 11 + (i / 2) * 18;
    }

    private int yCreativo() {
        return ySeccion(repartibles().size() + 1) + 6 + 11;
    }

    private int yElegir() {
        return yCreativo() + 30 + 4;
    }

    private int yBotones() {
        return y + h - BOTON;
    }

    /** El alto del hueco de las listas de la derecha (miembros, pestañas del creativo, objetos). */
    private int altoLista() {
        return yBotones() - 6 - (cy() + 12);
    }

    private int columnas() {
        return Math.max(1, (dw() - 4) / CELDA);
    }

    private int xCelda(int i) {
        return dx() + (dw() - 4 - columnas() * CELDA) / 2 + (i % columnas()) * CELDA;
    }

    // ------------------------------------------------------------------ dibujar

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
        PanelUi.boton(g, x, yBotones(), IZQ - 4, BOTON, I18n.get(lleno ? "panel.nova3.rangos.lleno" : "panel.nova3.rangos.nuevo"),
                Ui.TARJETA, lleno ? PanelUi.APAGADO : Ui.ACENTO, !lleno && Ui.dentro(mx, my, x, yBotones(), IZQ - 4, BOTON));

        int dx = dx(), dw = dw();
        Ui.rect(g, x + IZQ + HUECO / 2 - 1, y, 1, h, Ui.LINEA);
        if (PanelCliente.rango(elegido) == null) {
            Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.rangos.elige"), dw), dx, y + 13 + 4, Ui.TEXTO2);
            return;
        }
        if (eligiendo) {
            dibujarSelector(g, mx, my);
            return;
        }

        // la tira de pestañas del rango
        for (int i = 0; i < NOMBRES.length; i++) {
            int tx = xTira(i), tw = anchoTira(i);
            boolean actual = i == pestana, encimaT = Ui.dentro(mx, my, tx, y, tw, TIRA);
            Ui.redondo(g, tx, y, tw, TIRA, 3, actual ? PanelUi.ELEGIDO : encimaT ? PanelUi.ENCIMA : Ui.TARJETA);
            if (actual) Ui.rect(g, tx + 6, y + TIRA - 2, tw - 12, 1, Ui.ACENTO);
            Ui.centrado(g, Ui.cortar(I18n.get("panel.nova3.rangos.pestana." + NOMBRES[i]), tw - 6), tx + tw / 2, y + 3, actual ? Ui.TEXTO : Ui.TEXTO2);
        }
        if (pestana == RANGO) dibujarRango(g, mx, my);
        else if (pestana == PERMISOS) dibujarPermisos(g, mx, my);
        else dibujarMiembros(g, mx, my);

        // guardar y borrar
        boolean cambiado = cambiado(), puede = cambiado && vale();
        int bw = 64;
        PanelUi.boton(g, dx + dw - bw, yBotones(), bw, BOTON, I18n.get(cambiado ? "panel.nova3.rangos.guardar" : "panel.nova3.rangos.guardado"),
                puede ? Ui.ACENTO : Ui.TARJETA, puede ? 0xFF0F1419 : PanelUi.APAGADO, puede && Ui.dentro(mx, my, dx + dw - bw, yBotones(), bw, BOTON));
        PanelUi.boton(g, dx, yBotones(), bw, BOTON, I18n.get(seguro ? "panel.nova3.rangos.seguro" : "panel.nova3.rangos.borrar"),
                seguro ? Ui.ROJO : Ui.TARJETA, seguro ? Ui.BLANCO : Ui.ROJO, Ui.dentro(mx, my, dx, yBotones(), bw, BOTON));
    }

    private void dibujarRango(GuiGraphics g, int mx, int my) {
        int dx = dx(), dw = dw(), an = anchoNombre(), cy = cy();
        PanelUi.rotulo(g, I18n.get("panel.nova3.rangos.nombre"), dx, cy);
        PanelUi.rotulo(g, I18n.get("panel.nova3.rangos.etiqueta"), dx + an + 6, cy);
        nombre.dibujar(g, dx, cy + 11, an, CAMPO);
        etiqueta.dibujar(g, dx + an + 6, cy + 11, dw - an - 6, CAMPO);

        PanelUi.rotulo(g, I18n.get("panel.nova3.rangos.color"), dx, yColores() - 11);
        for (int i = 0; i < Rangos.COLORES; i++) {
            int cx = xColor(i), ccy = yColor(i);
            boolean encimaC = Ui.dentro(mx, my, cx, ccy, MUESTRA, MUESTRA);
            if (i == color) Ui.redondo(g, cx - 2, ccy - 2, MUESTRA + 4, MUESTRA + 4, 3, Ui.TEXTO);
            else Ui.redondo(g, cx - 1, ccy - 1, MUESTRA + 2, MUESTRA + 2, 3, encimaC ? Ui.TEXTO2 : 0xFF3A444F);
            Ui.redondo(g, cx, ccy, MUESTRA, MUESTRA, 2, PanelUi.color(i));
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
    }

    /** El resumen de lo que el borrador deja coger en creativo. */
    private String resumenCreativo() {
        if (!creativoListo()) return I18n.get("panel.nova3.creativo.cargando");
        if (!limitado) return I18n.get("panel.nova3.creativo.sin_limite");
        if (objetos.isEmpty()) return I18n.get("panel.nova3.creativo.nada");
        int cuantas = enteras().size();
        return cuantas == 0 ? I18n.get("panel.nova3.creativo.resumen0", objetos.size())
                : cuantas == 1 ? I18n.get("panel.nova3.creativo.resumen1", objetos.size()) : I18n.get("panel.nova3.creativo.resumen", objetos.size(), cuantas);
    }

    private void dibujarPermisos(GuiGraphics g, int mx, int my) {
        int dx = dx(), dw = dw();
        PanelUi.rotulo(g, Ui.cortar(I18n.get("panel.nova3.rangos.puede"), dw), dx, cy());
        List<Seccion> rep = repartibles();
        for (int i = 0; i < rep.size(); i++) {
            String id = rep.get(i).id();
            int sx = xSeccion(i), sy = ySeccion(i), sw = anchoSeccion();
            Ui.redondo(g, sx, sy, sw, 16, 3, Ui.dentro(mx, my, sx, sy, sw, 16) ? PanelUi.ENCIMA : Ui.TARJETA);
            Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.seccion." + id), sw - 34), sx + 6, sy + 4, Ui.TEXTO);
            Ui.interruptor(g, sx + sw - 25, sy + 2, secciones.contains(id));
        }

        // el creativo: una tarjeta con el interruptor del límite y, debajo, el botón que abre el selector
        int ty = yCreativo();
        PanelUi.rotulo(g, Ui.cortar(I18n.get("panel.nova3.creativo.titulo"), dw), dx, ty - 11);
        boolean listo = creativoListo();
        Ui.redondo(g, dx, ty, dw, 30, 4, listo && Ui.dentro(mx, my, dx, ty, dw, 30) ? PanelUi.ENCIMA : Ui.TARJETA);
        Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.creativo.limitar"), dw - 44), dx + 7, ty + 5, listo ? Ui.TEXTO : PanelUi.APAGADO);
        boolean aviso = limitado && (objetos.size() > Creativo.MAX_OBJETOS || nuevosEnPestanas && creativoCambiado());
        // si el servidor no ha querido guardarlo, se dice por qué (hasta que se vuelva a guardar)
        String motivo = motivoCreativo();
        String resumen = motivo != null ? I18n.get(motivo) : objetos.size() > Creativo.MAX_OBJETOS ? I18n.get("panel.nova3.creativo.demasiados", Creativo.MAX_OBJETOS)
                : aviso ? I18n.get("panel.nova3.creativo.nuevos") : resumenCreativo();
        Ui.texto(g, Ui.cortar(resumen, dw - 14), dx + 7, ty + 17, motivo != null ? Ui.ROJO : aviso ? Ui.AMARILLO : limitado ? Ui.ACENTO : Ui.TEXTO2);
        Ui.interruptor(g, dx + dw - 29, ty + 5, limitado);
        boolean puede = listo && limitado;
        PanelUi.boton(g, dx, yElegir(), dw, BOTON, I18n.get("panel.nova3.creativo.elegir"), Ui.TARJETA, puede ? Ui.ACENTO : PanelUi.APAGADO,
                puede && Ui.dentro(mx, my, dx, yElegir(), dw, BOTON));
    }

    private void dibujarMiembros(GuiGraphics g, int mx, int my) {
        int dx = dx(), dw = dw();
        boolean suyos = elegido.equals(PanelCliente.miembrosDe);
        List<PanelCliente.Miembro> ms = suyos ? PanelCliente.MIEMBROS : List.of();
        int total = suyos ? PanelCliente.miembrosTotal : PanelCliente.resumen(elegido).miembros();
        PanelUi.rotulo(g, Ui.cortar(I18n.get("panel.nova3.rangos.miembros", total), dw), dx, cy());
        if (total == 0) {
            Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.rangos.sin_miembros"), dw), dx, cy() + 16, PanelUi.APAGADO);
            Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.rangos.sin_miembros2"), dw), dx, cy() + 27, PanelUi.APAGADO);
            return;
        }
        boolean faltan = suyos && ms.size() < total;
        filasMiembros.colocar(dx, cy() + 12, dw, altoLista(), FILA, ms.size() + (faltan ? 1 : 0));
        int encima = filasMiembros.filaEn(mx, my);
        String quitar = I18n.get("panel.nova3.rangos.quitar");
        int anchoQuitar = Ui.ancho(quitar) + 10;
        filasMiembros.dibujar(g, () -> {
            for (int i = 0; i < ms.size(); i++) {
                PanelCliente.Miembro m = ms.get(i);
                int fy = filasMiembros.yDe(i);
                if (i == encima) Ui.redondo(g, dx, fy, dw - 4, FILA - 2, 3, PanelUi.ENCIMA);
                Ui.circulo(g, dx + 8, fy + 8, 3, m.conectado() ? Ui.ACENTO : 0xFF3A444F);
                Ui.texto(g, Ui.cortar(m.nombre(), dw - 26 - anchoQuitar), dx + 17, fy + 4, m.conectado() ? Ui.TEXTO : Ui.TEXTO2);
                boolean encimaQ = i == encima && Ui.dentro(mx, my, dx + dw - 6 - anchoQuitar, fy, anchoQuitar, FILA - 2);
                if (encimaQ) Ui.redondo(g, dx + dw - 6 - anchoQuitar, fy + 1, anchoQuitar, FILA - 4, 3, Ui.ROJO);
                Ui.texto(g, quitar, dx + dw - 1 - anchoQuitar, fy + 4, encimaQ ? Ui.BLANCO : i == encima ? Ui.ROJO : PanelUi.APAGADO);
            }
            if (faltan) {
                int fy = filasMiembros.yDe(ms.size());
                if (encima == ms.size()) Ui.redondo(g, dx, fy, dw - 4, FILA - 2, 3, PanelUi.ENCIMA);
                Ui.centrado(g, I18n.get("panel.nova3.rangos.ver_mas", total - ms.size()), dx + (dw - 4) / 2, fy + 4, Ui.ACENTO);
            }
        });
    }

    private void dibujarSelector(GuiGraphics g, int mx, int my) {
        int dx = dx(), dw = dw();
        // la cabecera: volver, dónde estamos y, dentro de una pestaña, el interruptor de «toda la pestaña»
        boolean encimaAtras = Ui.dentro(mx, my, dx, y, TIRA, TIRA);
        Ui.redondo(g, dx, y, TIRA, TIRA, 3, encimaAtras ? PanelUi.ENCIMA : Ui.TARJETA);
        Ui.glifo(g, Ui.G_ATRAS, dx + 2, y + 3, Ui.TEXTO);
        Rango r = PanelCliente.rango(elegido);
        if (dentro == null) {
            Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.creativo.de", r.nombre()), dw - TIRA - 6), dx + TIRA + 6, y + 3, Ui.TEXTO);
            dibujarPestanasCreativo(g, mx, my);
        } else {
            String toda = I18n.get("panel.nova3.creativo.toda");
            int anchoToda = Ui.ancho(toda);
            Ui.texto(g, Ui.cortar(dentro.getDisplayName().getString(), dw - TIRA - 6 - anchoToda - 36), dx + TIRA + 6, y + 3, Ui.TEXTO);
            Ui.texto(g, toda, dx + dw - 28 - anchoToda, y + 3, Ui.TEXTO2);
            Ui.interruptor(g, dx + dw - 22, y + 1, enteras().contains(CreativoCliente.id(dentro)));
            dibujarObjetos(g, mx, my);
        }
        // abajo: lo que hay bajo el ratón o el resumen, y el botón de terminar
        int bw = 54;
        Item bajoElRaton = dentro == null ? null : objetoEn(mx, my);
        String pie = bajoElRaton != null ? new ItemStack(bajoElRaton).getHoverName().getString() : I18n.get("panel.nova3.creativo.pie", objetos.size());
        Ui.texto(g, Ui.cortar(pie, dw - bw - 8), dx, yBotones() + 4, bajoElRaton != null ? Ui.TEXTO : Ui.TEXTO2);
        PanelUi.boton(g, dx + dw - bw, yBotones(), bw, BOTON, I18n.get("panel.nova3.creativo.listo"), Ui.ACENTO, 0xFF0F1419,
                Ui.dentro(mx, my, dx + dw - bw, yBotones(), bw, BOTON));
    }

    private void dibujarPestanasCreativo(GuiGraphics g, int mx, int my) {
        int dx = dx(), dw = dw();
        List<CreativeModeTab> ts = pestanasCreativo();
        filasPestanas.colocar(dx, y + ARRIBA, dw, yBotones() - 6 - (y + ARRIBA), FILA_PESTANA, ts.size());
        int encima = filasPestanas.filaEn(mx, my);
        filasPestanas.dibujar(g, () -> {
            for (int i = 0; i < ts.size(); i++) {
                CreativeModeTab t = ts.get(i);
                int fy = filasPestanas.yDe(i), suyos = objetosDe(t).size(), permitidos = permitidosDe(t);
                boolean entera = permitidos == suyos;
                Ui.redondo(g, dx, fy, dw - 4, FILA_PESTANA - 2, 3, i == encima ? PanelUi.ENCIMA : Ui.TARJETA);
                g.renderItem(t.getIconItem(), dx + 3, fy + 1);
                String cuantos = permitidos == 0 ? "" : entera ? I18n.get("panel.nova3.creativo.entera") : I18n.get("panel.nova3.creativo.sueltos", permitidos, suyos);
                int anchoCuantos = Ui.ancho(cuantos);
                Ui.texto(g, Ui.cortar(t.getDisplayName().getString(), dw - 62 - anchoCuantos), dx + 24, fy + 5, permitidos > 0 ? Ui.TEXTO : Ui.TEXTO2);
                Ui.texto(g, cuantos, dx + dw - 36 - anchoCuantos, fy + 5, entera ? Ui.ACENTO : Ui.AMARILLO);
                Ui.interruptor(g, dx + dw - 30, fy + 3, entera);
            }
        });
    }

    /** El objeto de la pestaña abierta que hay bajo el ratón, o null. */
    private Item objetoEn(double mx, double my) {
        if (dentro == null) return null;
        List<Item> suyos = objetosDe(dentro);
        int fila = filasObjetos.filaEn(mx, my);
        if (fila < 0) return null;
        int col = (int) Math.floor((mx - xCelda(0)) / CELDA);
        int i = fila * columnas() + col;
        return col >= 0 && col < columnas() && i >= 0 && i < suyos.size() ? suyos.get(i) : null;
    }

    private void dibujarObjetos(GuiGraphics g, int mx, int my) {
        int dx = dx(), dw = dw(), cols = columnas();
        List<Item> suyos = objetosDe(dentro);
        filasObjetos.colocar(dx, y + ARRIBA, dw, yBotones() - 6 - (y + ARRIBA), CELDA, (suyos.size() + cols - 1) / cols);
        Item encima = objetoEn(mx, my);
        filasObjetos.dibujar(g, () -> {
            for (int i = 0; i < suyos.size(); i++) {
                int fy = filasObjetos.yDe(i / cols);
                // lo que queda fuera del hueco no hace falta pintarlo (una pestaña puede traer cientos de objetos)
                if (fy + CELDA < y + ARRIBA || fy > yBotones()) continue;
                Item objeto = suyos.get(i);
                int cx = xCelda(i);
                boolean permitido = objetos.contains(objeto);
                Ui.redondo(g, cx, fy, CELDA - 1, CELDA - 1, 2, objeto == encima ? Ui.TEXTO2 : permitido ? Ui.ACENTO : Ui.LINEA);
                Ui.rect(g, cx + 1, fy + 1, CELDA - 3, CELDA - 3, permitido ? PERMITIDO : Ui.TARJETA);
                g.renderItem(new ItemStack(objeto), cx + 1, fy + 1);
                // lo que no se permite, apagado
                if (!permitido) g.fill(RenderType.guiOverlay(), cx + 1, fy + 1, cx + CELDA - 2, fy + CELDA - 2, 0xB4141A20);
            }
        });
    }

    // ------------------------------------------------------------------ clics y teclas

    @Override
    public boolean clic(double mx, double my, int boton) {
        boolean eraSeguro = seguro;
        seguro = false;
        int i = lista.filaEn(mx, my);
        if (i >= 0 && i < PanelCliente.RANGOS.size()) {
            Ui.clic();
            nombre.foco = etiqueta.foco = false;
            int queEstaba = pestana;
            elegir(PanelCliente.RANGOS.get(i).id());
            pestana = queEstaba;
            return true;
        }
        if (Ui.dentro(mx, my, x, yBotones(), IZQ - 4, BOTON)) {
            if (PanelCliente.RANGOS.size() >= Rangos.MAX_RANGOS) return true;
            Ui.clic();
            esperandoNuevo = true;
            rangosAntes = PanelCliente.RANGOS.size();
            String porDefecto = I18n.get("panel.nova3.rangos.nuevo");
            PanelCliente.accion(Panel.RANGOS, "crear", b -> b.writeUtf(porDefecto));
            return true;
        }
        if (PanelCliente.rango(elegido) == null) return false;
        if (eligiendo) return clicSelector(mx, my);

        int dx = dx(), dw = dw();
        for (int k = 0; k < NOMBRES.length; k++)
            if (Ui.dentro(mx, my, xTira(k), y, anchoTira(k), TIRA)) {
                Ui.clic();
                pestana(k);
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
        if (pestana == RANGO) return clicRango(mx, my);
        if (pestana == PERMISOS) return clicPermisos(mx, my);
        return clicMiembros(mx, my);
    }

    private boolean clicRango(double mx, double my) {
        int dx = dx(), dw = dw(), an = anchoNombre();
        nombre.foco = Ui.dentro(mx, my, dx, cy() + 11, an, CAMPO);
        etiqueta.foco = Ui.dentro(mx, my, dx + an + 6, cy() + 11, dw - an - 6, CAMPO);
        if (nombre.foco || etiqueta.foco) return true;
        for (int k = 0; k < Rangos.COLORES; k++)
            if (Ui.dentro(mx, my, xColor(k) - 1, yColor(k) - 1, MUESTRA + 3, MUESTRA + 3)) {
                Ui.clic();
                color = k;
                return true;
            }
        return false;
    }

    private boolean clicPermisos(double mx, double my) {
        int dx = dx(), dw = dw();
        List<Seccion> rep = repartibles();
        for (int k = 0; k < rep.size(); k++)
            if (Ui.dentro(mx, my, xSeccion(k), ySeccion(k), anchoSeccion(), 16)) {
                Ui.clic();
                String id = rep.get(k).id();
                if (!secciones.remove(id)) secciones.add(id);
                return true;
            }
        if (!creativoListo()) return false;
        if (Ui.dentro(mx, my, dx, yCreativo(), dw, 30)) {
            Ui.clic();
            limitado = !limitado;
            return true;
        }
        if (limitado && Ui.dentro(mx, my, dx, yElegir(), dw, BOTON)) {
            Ui.clic();
            abrirSelector(null);
            return true;
        }
        return false;
    }

    private boolean clicMiembros(double mx, double my) {
        if (!elegido.equals(PanelCliente.miembrosDe)) return false;
        int k = filasMiembros.filaEn(mx, my), dx = dx(), dw = dw();
        if (k < 0) return false;
        List<PanelCliente.Miembro> ms = PanelCliente.MIEMBROS;
        if (k == ms.size()) {
            Ui.clic();
            PanelCliente.pedirMiembros(elegido, PanelCliente.miembrosPaginas);
            return true;
        }
        int anchoQuitar = Ui.ancho(I18n.get("panel.nova3.rangos.quitar")) + 10;
        if (k < ms.size() && Ui.dentro(mx, my, dx + dw - 6 - anchoQuitar, filasMiembros.yDe(k), anchoQuitar, FILA - 2)) {
            PanelCliente.Miembro m = ms.get(k);
            Ui.clic();
            PanelCliente.accion(Panel.JUGADORES, "rango", b -> {
                b.writeUUID(m.id());
                b.writeUtf("");
            });
            return true;
        }
        return false;
    }

    private boolean clicSelector(double mx, double my) {
        int dx = dx(), dw = dw(), bw = 54;
        if (Ui.dentro(mx, my, dx, y, TIRA, TIRA)) {
            Ui.clic();
            if (dentro != null) dentro = null;
            else eligiendo = false;
            return true;
        }
        if (Ui.dentro(mx, my, dx + dw - bw, yBotones(), bw, BOTON)) {
            Ui.clic();
            eligiendo = false;
            dentro = null;
            return true;
        }
        if (dentro == null) {
            int k = filasPestanas.filaEn(mx, my);
            List<CreativeModeTab> ts = pestanasCreativo();
            if (k < 0 || k >= ts.size()) return false;
            Ui.clic();
            CreativeModeTab t = ts.get(k);
            // en el interruptor, la pestaña entera; en el resto de la fila, se entra a elegir objetos sueltos
            if (mx >= dx + dw - 34) marcarPestana(t, permitidosDe(t) != objetosDe(t).size());
            else dentro = t;
            return true;
        }
        if (Ui.dentro(mx, my, dx + dw - 30 - Ui.ancho(I18n.get("panel.nova3.creativo.toda")), y, 30 + Ui.ancho(I18n.get("panel.nova3.creativo.toda")), TIRA)) {
            Ui.clic();
            marcarPestana(dentro, !enteras().contains(CreativoCliente.id(dentro)));
            return true;
        }
        Item objeto = objetoEn(mx, my);
        if (objeto == null) return false;
        Ui.clic();
        marcar(objeto, !objetos.contains(objeto));
        return true;
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        if (lista.rueda(mx, my, cuanto)) return true;
        if (eligiendo) return dentro == null ? filasPestanas.rueda(mx, my, cuanto) : filasObjetos.rueda(mx, my, cuanto);
        return pestana == MIEMBROS && filasMiembros.rueda(mx, my, cuanto);
    }

    @Override
    public boolean tecla(int codigo) {
        if (eligiendo && codigo == GLFW.GLFW_KEY_ESCAPE) {
            // Escape sale del selector paso a paso, no del panel
            if (dentro != null) dentro = null;
            else eligiendo = false;
            return true;
        }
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
        return pestana == RANGO && !eligiendo && (nombre.foco || etiqueta.foco);
    }
}
