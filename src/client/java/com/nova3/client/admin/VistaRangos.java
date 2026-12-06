package com.nova3.client.admin;

import com.nova3.admin.Creativo;
import com.nova3.admin.Panel;
import com.nova3.admin.Rango;
import com.nova3.admin.Rangos;
import com.nova3.admin.Seccion;
import com.nova3.admin.Secciones;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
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
import java.util.UUID;

/**
 * La sección Rangos: la lista de rangos a la izquierda y, a la derecha, el rango elegido en tres pestañas (botones de
 * vanilla; la elegida, apagada):
 * <ul>
 *   <li><b>Rango</b>: nombre y etiqueta (cajas de texto del juego) y el color de la etiqueta;</li>
 *   <li><b>Permisos</b>: interruptores con las secciones del panel que da y lo que deja coger en creativo (con su
 *       selector de pestañas del creativo y objetos sueltos);</li>
 *   <li><b>Miembros</b>: quién lo tiene, esté conectado o no, y quitárselo.</li>
 * </ul>
 * Los cambios de las dos primeras se quedan aquí hasta pulsar «Guardar» (abajo, con «Nuevo rango» y «Borrar»).
 */
public class VistaRangos extends VistaPanel {

    private static final int FILA = 20, FILA_PESTANA = 24, CELDA = 18, ROTULO = 14, ENTRE = 10, MUESTRA = 16;
    /** Las pestañas del rango elegido. */
    public static final int RANGO = 0, PERMISOS = 1, MIEMBROS = 2;
    private static final String[] NOMBRES = {"rango", "permisos", "miembros"};

    private String nombreTexto = "", etiquetaTexto = "";
    private String elegido;
    private int pestana = RANGO;
    private int color;
    private final Set<String> secciones = new LinkedHashSet<>();
    /** La versión de los datos del servidor con la que se rellenó el borrador, y si se acaba de pedir un rango nuevo. */
    private int version = -1, versionDetalle = -1;
    private boolean esperandoNuevo, enfocarNombre;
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
    private UUID miembroElegido;

    // ---- los widgets de ahora
    private PanelUi.Lista lista, listaDerecha;
    private EditBox cajaNombre, cajaEtiqueta;
    private Button nuevo, borrar, guardarB, elegirB, quitarB;
    private CycleButton<Boolean> limitarB;
    private final Map<String, CycleButton<Boolean>> interruptores = new HashMap<>();
    private Checkbox entera;
    /** El objeto que hay bajo el ratón en el selector (para su nombre encima de todo). */
    private ItemStack bajoElRaton;

    private static List<Seccion> repartibles() {
        List<Seccion> l = new ArrayList<>();
        for (Seccion s : Secciones.todas())
            if (!s.soloOp() && I18n.exists("panel.nova3.seccion." + s.id())) l.add(s);
        return l;
    }

    /** Elige ese rango (como si se hiciera clic en su fila) y carga sus datos en el borrador. */
    public void elegir(String id) {
        elegido = id;
        eligiendo = false;
        dentro = null;
        creativoCargado = null;
        creativoPedido = "";
        // lo que el servidor contestó al guardar otro rango (o este, otra vez) ya no viene a cuento
        PanelCliente.creativoGuardado = null;
        miembrosPedidos = "";
        miembroElegido = null;
        cargar();
        rehacer();
    }

    /** Cambia a esa pestaña del rango elegido ({@link #RANGO}, {@link #PERMISOS} o {@link #MIEMBROS}). */
    public void pestana(int cual) {
        pestana = cual;
        eligiendo = false;
        dentro = null;
        miembrosPedidos = "";
        rehacer();
    }

    private void cargar() {
        version = PanelCliente.version;
        Rango r = PanelCliente.rango(elegido);
        cargado = r;
        if (r == null) {
            elegido = null;
            return;
        }
        nombreTexto = r.nombre();
        etiquetaTexto = r.etiqueta();
        if (cajaNombre != null) cajaNombre.setValue(nombreTexto);
        if (cajaEtiqueta != null) cajaEtiqueta.setValue(etiquetaTexto);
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
        rehacer();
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
        rehacer();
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
        return r != null && !(r.nombre().equals(nombreTexto.strip()) && r.etiqueta().equals(etiquetaTexto.strip())
                && r.color() == color && r.secciones().equals(secciones));
    }

    /** Si el borrador es distinto de lo que tiene el servidor. */
    private boolean cambiado() {
        return baseCambiada() || creativoCambiado();
    }

    private boolean vale() {
        return !nombreTexto.isBlank() && objetos.size() <= Creativo.MAX_OBJETOS;
    }

    /** Manda el borrador al servidor (como el botón «Guardar»). */
    public void guardar() {
        if (elegido == null || !cambiado() || !vale()) return;
        String id = elegido;
        if (baseCambiada()) {
            String n = nombreTexto.strip(), e = etiquetaTexto.strip();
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
        if (version != PanelCliente.version) {
            // han llegado datos del servidor: si se acaba de crear un rango, se elige; si no, se refresca el borrador
            if (esperandoNuevo && PanelCliente.RANGOS.size() > rangosAntes) {
                esperandoNuevo = false;
                elegir(PanelCliente.RANGOS.get(PanelCliente.RANGOS.size() - 1).id());
                pestana = RANGO;
                enfocarNombre = true;
            } else {
                version = PanelCliente.version;
                Rango r = PanelCliente.rango(elegido);
                if (r == null) {
                    // no hay ninguno elegido, o el elegido ya no existe: el primero
                    elegido = null;
                    if (!PanelCliente.RANGOS.isEmpty()) elegir(PanelCliente.RANGOS.get(0).id());
                } else if (!r.equals(cargado)) cargar();
                // si el rango elegido no ha cambiado en el servidor, lo que se esté escribiendo se queda como está
                miembrosPedidos = "";
            }
            rehacer();
        }
        ponerAlDiaElCreativo();
        // quién lo tiene: se pide al abrir la pestaña y cada vez que cambian los datos del servidor
        if (elegido != null && pestana == MIEMBROS && !elegido.equals(miembrosPedidos)) {
            miembrosPedidos = elegido;
            PanelCliente.pedirMiembros(elegido, 0);
        }
        if (versionDetalle != PanelCliente.versionDetalle) {
            versionDetalle = PanelCliente.versionDetalle;
            if (pestana == MIEMBROS && !eligiendo) rehacer();
        }
    }

    // ------------------------------------------------------------------ dónde está cada cosa

    private int izq() {
        return Math.min(120, (w - ENTRE) / 3);
    }

    private int dx() {
        return x + izq() + ENTRE;
    }

    private int dw() {
        return w - izq() - ENTRE;
    }

    /** Donde empieza el contenido de la pestaña, bajo sus botones. */
    private int cy() {
        return y + BOTON + 6;
    }

    private int mitad() {
        return (dw() - 6) / 2;
    }

    private int porFila() {
        return dw() >= Rangos.COLORES * (MUESTRA + 1) ? Rangos.COLORES : (Rangos.COLORES + 1) / 2;
    }

    private int yColores() {
        return cy() + 11 + BOTON + 6 + 11;
    }

    private int yMuestra() {
        return yColores() + ((Rangos.COLORES + porFila() - 1) / porFila()) * (MUESTRA + 1) + 8;
    }

    private int yCreativo() {
        return cy() + 11 + ((repartibles().size() + 1) / 2) * (BOTON + HUECO) + 6;
    }

    // ------------------------------------------------------------------ los widgets

    @Override
    public boolean usaPie() {
        return true;
    }

    @Override
    protected void iniciar() {
        if (version == -1) tic();
        // si se estaba escribiendo, se sigue escribiendo en la caja nueva
        boolean enNombre = enfocarNombre || cajaNombre != null && cajaNombre.isFocused(), enEtiqueta = cajaEtiqueta != null && cajaEtiqueta.isFocused();
        enfocarNombre = false;
        cajaNombre = cajaEtiqueta = null;
        limitarB = null;
        elegirB = quitarB = null;
        entera = null;
        interruptores.clear();

        // la lista de rangos
        PanelUi.Lista antes = lista, antesD = listaDerecha;
        listaDerecha = null;
        lista = anadir(new PanelUi.Lista(x, y + ROTULO, izq(), h - ROTULO, FILA));
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (Rango r : PanelCliente.RANGOS)
            filas.add(new PanelUi.Fila(r.id(), Component.literal(r.nombre()), (g, fx, fy, fw, fh, mx, my, encima) -> {
                g.fill(fx + 3, fy + 4, fx + 11, fy + 12, 0xFF000000);
                g.fill(fx + 4, fy + 5, fx + 10, fy + 11, PanelUi.colorOpaco(r.color()));
                PanelUi.texto(g, r.nombre(), fx + 16, fy + 4, fw - 20, PanelUi.BLANCO);
            }, (mx, my, fx, fy, fw) -> {
                if (!r.id().equals(elegido)) elegir(r.id());
            }));
        lista.poner(filas, elegido);
        lista.seguir(antes);

        // abajo: nuevo, borrar y guardar
        nuevo = botonPie(0, 3, Component.translatable("panel.nova3.rangos.nuevo"), b -> {
            if (PanelCliente.RANGOS.size() >= Rangos.MAX_RANGOS) return;
            esperandoNuevo = true;
            rangosAntes = PanelCliente.RANGOS.size();
            String porDefecto = I18n.get("panel.nova3.rangos.nuevo");
            PanelCliente.accion(Panel.RANGOS, "crear", buf -> buf.writeUtf(porDefecto));
        });
        borrar = botonPie(1, 3, Component.translatable("panel.nova3.rangos.borrar"), b -> confirmarBorrar());
        guardarB = botonPie(2, 3, Component.translatable("panel.nova3.rangos.guardar"), b -> guardar());

        Rango r = PanelCliente.rango(elegido);
        if (r == null) return;
        if (eligiendo) {
            iniciarSelector(antesD);
            return;
        }
        // las pestañas del rango
        int dx = dx(), dw = dw(), ancho = (dw - 2 * HUECO) / 3;
        for (int i = 0; i < NOMBRES.length; i++) {
            int cual = i;
            Button b = boton(dx + i * (ancho + HUECO), y, i == NOMBRES.length - 1 ? dw - 2 * (ancho + HUECO) : ancho,
                    Component.translatable("panel.nova3.rangos.pestana." + NOMBRES[i]), null, btn -> pestana(cual));
            b.active = i != pestana;
        }
        if (pestana == RANGO) iniciarRango(enNombre, enEtiqueta);
        else if (pestana == PERMISOS) iniciarPermisos();
        else iniciarMiembros(antesD);
    }

    private void iniciarRango(boolean enNombre, boolean enEtiqueta) {
        int dx = dx(), dw = dw(), an = mitad(), cy = cy();
        cajaNombre = anadir(new EditBox(PanelUi.letra(), dx + 1, cy + 12, an - 2, BOTON - 2, Component.translatable("panel.nova3.rangos.nombre")));
        cajaNombre.setMaxLength(Rangos.MAX_NOMBRE);
        cajaNombre.setValue(nombreTexto);
        cajaNombre.setResponder(t -> nombreTexto = t);
        cajaEtiqueta = anadir(new EditBox(PanelUi.letra(), dx + an + 7, cy + 12, dw - an - 8, BOTON - 2, Component.translatable("panel.nova3.rangos.etiqueta")));
        cajaEtiqueta.setMaxLength(Rangos.MAX_ETIQUETA);
        cajaEtiqueta.setValue(etiquetaTexto);
        cajaEtiqueta.setResponder(t -> etiquetaTexto = t);
        if (enNombre) enfocar(cajaNombre);
        else if (enEtiqueta) enfocar(cajaEtiqueta);
        int n = porFila(), ancho = n * (MUESTRA + 1) - 1, mx0 = dx + (dw - ancho) / 2;
        for (int i = 0; i < Rangos.COLORES; i++)
            anadir(new Muestra(mx0 + (i % n) * (MUESTRA + 1), yColores() + (i / n) * (MUESTRA + 1), i));
    }

    /** Un cuadrito de color para la etiqueta: con marco blanco el elegido. */
    private class Muestra extends AbstractButton {

        private final int cual;

        Muestra(int x, int y, int cual) {
            super(x, y, MUESTRA, MUESTRA, Component.empty());
            this.cual = cual;
        }

        @Override
        public void onPress() {
            color = cual;
        }

        @Override
        public void renderWidget(GuiGraphics g, int mx, int my, float parcial) {
            int x0 = getX(), y0 = getY();
            int marco = cual == color ? 0xFFFFFFFF : isHoveredOrFocused() ? 0xFFA0A0A0 : 0xFF000000;
            g.fill(x0, y0, x0 + MUESTRA, y0 + MUESTRA, marco);
            g.fill(x0 + 1, y0 + 1, x0 + MUESTRA - 1, y0 + MUESTRA - 1, cual == color ? 0xFF000000 : marco);
            g.fill(x0 + 2, y0 + 2, x0 + MUESTRA - 2, y0 + MUESTRA - 2, PanelUi.colorOpaco(cual));
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput salida) {
            salida.add(NarratedElementType.TITLE, Component.translatable("panel.nova3.rangos.color"));
        }
    }

    private void iniciarPermisos() {
        int dx = dx(), dw = dw(), an = mitad();
        List<Seccion> rep = repartibles();
        for (int i = 0; i < rep.size(); i++) {
            String id = rep.get(i).id();
            CycleButton<Boolean> b = anadir(CycleButton.onOffBuilder(secciones.contains(id))
                    .create(dx + (i % 2) * (an + 6), cy() + 11 + (i / 2) * (BOTON + HUECO), i % 2 == 0 ? an : dw - an - 6, BOTON,
                            Component.translatable("panel.nova3.seccion." + id), (btn, si) -> {
                                if (si) secciones.add(id);
                                else secciones.remove(id);
                            }));
            interruptores.put(id, b);
        }
        int yc = yCreativo() + 11;
        limitarB = anadir(CycleButton.onOffBuilder(limitado)
                .withTooltip(si -> Tooltip.create(Component.translatable(si ? "panel.nova3.creativo.ayuda_si" : "panel.nova3.creativo.ayuda_no")))
                .create(dx, yc, an, BOTON, Component.translatable("panel.nova3.creativo.limitar"), (btn, si) -> limitado = si));
        elegirB = boton(dx + an + 6, yc, dw - an - 6, Component.translatable("panel.nova3.creativo.elegir"), null, b -> abrirSelector(null));
    }

    private void iniciarMiembros(PanelUi.Lista antes) {
        int dx = dx(), dw = dw();
        boolean suyos = elegido.equals(PanelCliente.miembrosDe);
        List<PanelCliente.Miembro> ms = suyos ? PanelCliente.MIEMBROS : List.of();
        int total = suyos ? PanelCliente.miembrosTotal : PanelCliente.resumen(elegido).miembros();
        if (total == 0) return;
        listaDerecha = anadir(new PanelUi.Lista(dx, cy() + 12, dw, y + h - BOTON - 4 - (cy() + 12), FILA));
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (PanelCliente.Miembro m : ms)
            filas.add(new PanelUi.Fila(m.id(), Component.literal(m.nombre()), (g, fx, fy, fw, fh, mx, my, encima) -> {
                PanelUi.cara(g, m.id(), fx + 2, fy, 16);
                PanelUi.texto(g, m.nombre(), fx + 23, fy + 4, fw - 60, m.conectado() ? PanelUi.BLANCO : PanelUi.GRIS);
                if (m.conectado()) PanelUi.derecha(g, I18n.get("panel.nova3.rangos.conectado"), fx + fw - 4, fy + 4, PanelUi.VERDE);
            }, (mx, my, fx, fy, fw) -> {
                miembroElegido = m.id();
                if (quitarB != null) quitarB.active = true;
            }));
        listaDerecha.poner(filas, miembroElegido);
        listaDerecha.seguir(antes);
        boolean faltan = suyos && ms.size() < total;
        int ancho = faltan ? (dw - HUECO) / 2 : dw;
        quitarB = boton(dx, y + h - BOTON, ancho, Component.translatable("panel.nova3.rangos.quitar"), "panel.nova3.rangos.quitar.ayuda", b -> {
            PanelCliente.Miembro m = null;
            for (PanelCliente.Miembro e : PanelCliente.MIEMBROS)
                if (e.id().equals(miembroElegido)) m = e;
            if (m == null) return;
            UUID id = m.id();
            miembroElegido = null;
            PanelCliente.accion(Panel.JUGADORES, "rango", buf -> {
                buf.writeUUID(id);
                buf.writeUtf("");
            });
        });
        quitarB.active = listaDerecha.getSelected() != null;
        if (faltan)
            boton(dx + ancho + HUECO, y + h - BOTON, dw - ancho - HUECO, Component.translatable("panel.nova3.rangos.ver_mas", total - ms.size()), null,
                    b -> PanelCliente.pedirMiembros(elegido, PanelCliente.miembrosPaginas));
    }

    private void iniciarSelector(PanelUi.Lista antes) {
        int dx = dx(), dw = dw();
        // arriba: volver y, dentro de una pestaña, «toda la pestaña»
        boton(dx, y, BOTON, Component.literal("<"), "panel.nova3.creativo.volver", b -> atras());
        int ly = y + BOTON + 4, lh = y + h - BOTON - 4 - ly;
        if (dentro == null) {
            listaDerecha = anadir(new PanelUi.Lista(dx, ly, dw, lh, FILA_PESTANA));
            listaDerecha.setRenderSelection(false);
            List<PanelUi.Fila> filas = new ArrayList<>();
            for (CreativeModeTab t : pestanasCreativo())
                filas.add(new PanelUi.Fila(t, t.getDisplayName(), (g, fx, fy, fw, fh, mx, my, encima) -> {
                    int suyos = objetosDe(t).size(), permitidos = permitidosDe(t);
                    boolean toda = permitidos == suyos;
                    if (encima) g.fill(fx - 2, fy - 2, fx + fw - 2, fy + fh + 2, 0x30FFFFFF);
                    g.renderItem(t.getIconItem(), fx + 2, fy + 2);
                    String cuantos = permitidos == 0 ? "" : toda ? I18n.get("panel.nova3.creativo.entera") : I18n.get("panel.nova3.creativo.sueltos", permitidos, suyos);
                    int anchoCuantos = PanelUi.letra().width(cuantos);
                    PanelUi.texto(g, t.getDisplayName().getString(), fx + 22, fy + 6, fw - 56 - anchoCuantos, permitidos > 0 ? PanelUi.BLANCO : PanelUi.GRIS);
                    PanelUi.derecha(g, cuantos, fx + fw - 28, fy + 6, toda ? PanelUi.VERDE : PanelUi.AMARILLO);
                    PanelUi.casilla(g, fx + fw - 24, fy, toda, encima && mx >= fx + fw - 26);
                }, (mx, my, fx, fy, fw) -> {
                    // en la casilla, la pestaña entera; en el resto de la fila, se entra a elegir objetos sueltos
                    if (mx >= fx + fw - 26) marcarPestana(t, permitidosDe(t) != objetosDe(t).size());
                    else abrirSelector(t);
                }));
            listaDerecha.poner(filas, null);
            listaDerecha.seguir(antes);
        } else {
            String toda = I18n.get("panel.nova3.creativo.toda");
            int ancho = 24 + PanelUi.letra().width(toda);
            entera = anadir(new Checkbox(dx + dw - ancho, y, ancho, BOTON, Component.literal(toda), enteras().contains(CreativoCliente.id(dentro))) {
                @Override
                public void onPress() {
                    super.onPress();
                    marcarPestana(dentro, selected());
                }
            });
            listaDerecha = anadir(new PanelUi.Lista(dx, ly, dw, lh, CELDA));
            listaDerecha.setRenderSelection(false);
            List<Item> suyos = objetosDe(dentro);
            int columnas = Math.max(1, listaDerecha.getRowWidth() / CELDA);
            List<PanelUi.Fila> filas = new ArrayList<>();
            for (int i = 0; i < suyos.size(); i += columnas) {
                List<Item> fila = suyos.subList(i, Math.min(suyos.size(), i + columnas));
                filas.add(new PanelUi.Fila(i, Component.empty(), (g, fx, fy, fw, fh, mx, my, encima) -> {
                    for (int k = 0; k < fila.size(); k++) dibujarCelda(g, fila.get(k), fx + k * CELDA, fy - 2, mx, my);
                }, (mx, my, fx, fy, fw) -> {
                    int k = (int) Math.floor((mx - fx) / CELDA);
                    if (k >= 0 && k < fila.size()) marcar(fila.get(k), !objetos.contains(fila.get(k)));
                }));
            }
            listaDerecha.poner(filas, null);
            listaDerecha.seguir(antes);
        }
        boton(dx + dw - 80, y + h - BOTON, 80, Component.translatable("panel.nova3.creativo.listo"), null, b -> {
            eligiendo = false;
            dentro = null;
            rehacer();
        });
    }

    /** Una casilla del selector, como las del inventario: clara si se puede coger, oscura y apagada si no. */
    private void dibujarCelda(GuiGraphics g, Item objeto, int cx, int cy, int mx, int my) {
        boolean permitido = objetos.contains(objeto), encima = mx >= cx && mx < cx + CELDA && my >= cy && my < cy + CELDA;
        if (permitido) {
            g.fill(cx, cy, cx + CELDA, cy + CELDA, 0xFF373737);
            g.fill(cx + 1, cy + 1, cx + CELDA, cy + CELDA, 0xFFFFFFFF);
            g.fill(cx + 1, cy + 1, cx + CELDA - 1, cy + CELDA - 1, 0xFF8B8B8B);
        } else g.fill(cx, cy, cx + CELDA, cy + CELDA, 0xFF1E1E1E);
        ItemStack cosa = new ItemStack(objeto);
        g.renderItem(cosa, cx + 1, cy + 1);
        if (!permitido) g.fill(RenderType.guiOverlay(), cx, cy, cx + CELDA, cy + CELDA, 0xA0000000);
        if (encima) {
            g.fill(RenderType.guiOverlay(), cx + 1, cy + 1, cx + CELDA - 1, cy + CELDA - 1, 0x80FFFFFF);
            bajoElRaton = cosa;
        }
    }

    private void atras() {
        if (dentro != null) dentro = null;
        else eligiendo = false;
        rehacer();
    }

    private void confirmarBorrar() {
        Rango r = PanelCliente.rango(elegido);
        if (r == null) return;
        Minecraft mc = Minecraft.getInstance();
        Screen panel = mc.screen;
        String id = r.id();
        mc.setScreen(new ConfirmScreen(si -> {
            if (si) PanelCliente.accion(Panel.RANGOS, "borrar", b -> b.writeUtf(id));
            mc.setScreen(panel);
        }, Component.translatable("panel.nova3.rangos.borrar_titulo", r.nombre()), Component.translatable("panel.nova3.rangos.borrar_aviso")));
    }

    // ------------------------------------------------------------------ dibujar

    /** El resumen de lo que el borrador deja coger en creativo. */
    private String resumenCreativo() {
        if (!creativoListo()) return I18n.get("panel.nova3.creativo.cargando");
        if (!limitado) return I18n.get("panel.nova3.creativo.sin_limite");
        if (objetos.isEmpty()) return I18n.get("panel.nova3.creativo.nada");
        int cuantas = enteras().size();
        return cuantas == 0 ? I18n.get("panel.nova3.creativo.resumen0", objetos.size())
                : cuantas == 1 ? I18n.get("panel.nova3.creativo.resumen1", objetos.size()) : I18n.get("panel.nova3.creativo.resumen", objetos.size(), cuantas);
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        bajoElRaton = null;
        List<Rango> rs = PanelCliente.RANGOS;
        int izq = izq(), dx = dx(), dw = dw();
        PanelUi.centrado(g, I18n.get("panel.nova3.rangos.cuantos", rs.size(), Rangos.MAX_RANGOS), x + izq / 2, y + 2, izq, PanelUi.BLANCO);

        // los botones de abajo, al día con el borrador
        boolean lleno = rs.size() >= Rangos.MAX_RANGOS, hay = PanelCliente.rango(elegido) != null, cambiado = hay && cambiado();
        if (nuevo != null) {
            nuevo.active = !lleno;
            nuevo.setMessage(Component.translatable(lleno ? "panel.nova3.rangos.lleno" : "panel.nova3.rangos.nuevo"));
        }
        if (borrar != null) borrar.active = hay;
        if (guardarB != null) {
            guardarB.active = cambiado && vale();
            guardarB.setMessage(Component.translatable(cambiado ? "panel.nova3.rangos.guardar" : "panel.nova3.rangos.guardado"));
        }
        if (!hay) {
            PanelUi.centrado(g, I18n.get("panel.nova3.rangos.elige"), dx + dw / 2, y + h / 2 - 4, dw, PanelUi.GRIS);
            return;
        }
        if (eligiendo) {
            dibujarSelector(g);
            return;
        }
        if (pestana == RANGO) dibujarRango(g);
        else if (pestana == PERMISOS) dibujarPermisos(g);
        else dibujarMiembros(g);
    }

    private void dibujarRango(GuiGraphics g) {
        int dx = dx(), dw = dw(), an = mitad(), cy = cy();
        g.drawString(PanelUi.letra(), I18n.get("panel.nova3.rangos.nombre"), dx, cy, PanelUi.GRIS);
        g.drawString(PanelUi.letra(), I18n.get("panel.nova3.rangos.etiqueta"), dx + an + 6, cy, PanelUi.GRIS);
        PanelUi.texto(g, I18n.get("panel.nova3.rangos.color"), dx, yColores() - 11, dw, PanelUi.GRIS);

        // cómo queda: la etiqueta delante del nombre de quien mira, como una línea del chat
        String rotulo = I18n.get("panel.nova3.rangos.asi"), e = etiquetaTexto.strip(), yo = Minecraft.getInstance().getUser().getName();
        int ym = yMuestra();
        g.drawString(PanelUi.letra(), rotulo, dx, ym + 3, PanelUi.GRIS);
        int bx = dx + PanelUi.letra().width(rotulo) + 6;
        g.fill(bx, ym, dx + dw, ym + 14, 0x80000000);
        int tx = bx + 3, queda = dx + dw - 3 - tx;
        if (!e.isEmpty()) {
            String corta = PanelUi.cortar(e, queda);
            g.drawString(PanelUi.letra(), corta, tx, ym + 3, PanelUi.color(color));
            tx += PanelUi.letra().width(corta) + 4;
            queda = dx + dw - 3 - tx;
        }
        if (queda > 12) PanelUi.texto(g, yo, tx, ym + 3, queda, PanelUi.BLANCO);
    }

    private void dibujarPermisos(GuiGraphics g) {
        int dx = dx(), dw = dw();
        // los interruptores, al día con el borrador (lo puede cambiar también quien llama a limitar())
        for (Map.Entry<String, CycleButton<Boolean>> e : interruptores.entrySet())
            if (e.getValue().getValue() != secciones.contains(e.getKey())) e.getValue().setValue(secciones.contains(e.getKey()));
        boolean listo = creativoListo();
        if (limitarB != null) {
            limitarB.active = listo;
            if (limitarB.getValue() != limitado) limitarB.setValue(limitado);
        }
        if (elegirB != null) elegirB.active = listo && limitado;

        PanelUi.texto(g, I18n.get("panel.nova3.rangos.puede"), dx, cy(), dw, PanelUi.GRIS);
        PanelUi.texto(g, I18n.get("panel.nova3.creativo.titulo"), dx, yCreativo(), dw, PanelUi.GRIS);
        boolean aviso = limitado && (objetos.size() > Creativo.MAX_OBJETOS || nuevosEnPestanas && creativoCambiado());
        // si el servidor no ha querido guardarlo, se dice por qué (hasta que se vuelva a guardar)
        String motivo = motivoCreativo();
        String resumen = motivo != null ? I18n.get(motivo) : objetos.size() > Creativo.MAX_OBJETOS ? I18n.get("panel.nova3.creativo.demasiados", Creativo.MAX_OBJETOS)
                : aviso ? I18n.get("panel.nova3.creativo.nuevos") : resumenCreativo();
        PanelUi.texto(g, resumen, dx, yCreativo() + 11 + BOTON + 6, dw, motivo != null ? PanelUi.ROJO : aviso ? PanelUi.AMARILLO : limitado ? PanelUi.VERDE : PanelUi.GRIS);
    }

    private void dibujarMiembros(GuiGraphics g) {
        int dx = dx(), dw = dw();
        boolean suyos = elegido.equals(PanelCliente.miembrosDe);
        int total = suyos ? PanelCliente.miembrosTotal : PanelCliente.resumen(elegido).miembros();
        PanelUi.texto(g, I18n.get("panel.nova3.rangos.miembros", total), dx, cy(), dw, PanelUi.GRIS);
        if (total == 0) {
            PanelUi.centrado(g, I18n.get("panel.nova3.rangos.sin_miembros"), dx + dw / 2, cy() + 30, dw, PanelUi.APAGADO);
            PanelUi.centrado(g, I18n.get("panel.nova3.rangos.sin_miembros2"), dx + dw / 2, cy() + 42, dw, PanelUi.APAGADO);
        }
    }

    private void dibujarSelector(GuiGraphics g) {
        int dx = dx(), dw = dw();
        if (entera != null && entera.selected() != enteras().contains(CreativoCliente.id(dentro))) {
            // la casilla de «toda la pestaña» sigue al borrador (al marcar objetos sueltos puede quedar entera o dejar de estarlo)
            rehacer();
        }
        Rango r = PanelCliente.rango(elegido);
        String titulo = dentro == null ? I18n.get("panel.nova3.creativo.de", r.nombre()) : dentro.getDisplayName().getString();
        int ancho = dw - BOTON - 8 - (entera != null ? entera.getWidth() + 6 : 0);
        if (dentro != null) g.renderItem(dentro.getIconItem(), dx + BOTON + 4, y + 2);
        int tx = dx + BOTON + (dentro != null ? 24 : 6);
        PanelUi.texto(g, titulo, tx, y + 6, ancho - (tx - dx - BOTON - 6), PanelUi.BLANCO);
        PanelUi.texto(g, I18n.get("panel.nova3.creativo.pie", objetos.size()), dx, y + h - BOTON + 6, dw - 86, PanelUi.GRIS);
    }

    @Override
    public void dibujarEncima(GuiGraphics g, int mx, int my) {
        if (bajoElRaton != null && eligiendo && dentro != null) g.renderTooltip(PanelUi.letra(), bajoElRaton, mx, my);
    }

    // ------------------------------------------------------------------ teclas

    @Override
    public boolean tecla(int codigo) {
        if (eligiendo && codigo == GLFW.GLFW_KEY_ESCAPE) {
            // Escape sale del selector paso a paso, no del panel
            atras();
            return true;
        }
        boolean escribiendo = cajaNombre != null && cajaNombre.isFocused() || cajaEtiqueta != null && cajaEtiqueta.isFocused();
        if (escribiendo && (codigo == GLFW.GLFW_KEY_ENTER || codigo == GLFW.GLFW_KEY_KP_ENTER)) {
            guardar();
            return true;
        }
        return false;
    }
}
