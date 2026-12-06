package com.nova3.client.admin.moderar;

import com.nova3.admin.moderar.Moderar;
import com.nova3.client.admin.PanelUi;
import com.nova3.client.admin.VistaPanel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Lo que comparten las secciones Moderar y Móvil: a la izquierda, buscar y elegir a un jugador (conectados primero; con
 * su cara y marcas de sus castigos); a la derecha, arriba, un botón de vanilla que cambia qué se ve de él («Pepe:
 * Chats»), y debajo lo de cada sección. Las cajas de texto guardan lo escrito y el foco aunque la vista se rehaga al
 * llegar datos del servidor.
 */
abstract class VistaModeracion extends VistaPanel {

    protected static final int FILA = 20, ENTRE = 6, CABEZA = 24;

    protected final String seccion;
    private final String[] modos;
    protected int modo;
    protected UUID elegido;
    private String buscar = "";
    private PanelUi.Lista jugadores;
    private int version = -1;
    /** Lo escrito en cada caja (por su nombre) y cuál tenía el foco. */
    private final Map<String, String> textos = new HashMap<>();
    private final Map<String, EditBox> cajas = new HashMap<>();
    private String enfocada;

    protected VistaModeracion(String seccion, String... modos) {
        this.seccion = seccion;
        this.modos = modos;
        ModeracionCliente.pedirJugadores(seccion, "", 0);
    }

    // ------------------------------------------------------------------ medidas

    protected int izq() {
        return Math.max(90, Math.min(150, w / 3));
    }

    protected int dx() {
        return x + izq() + ENTRE;
    }

    protected int dw() {
        return w - izq() - ENTRE;
    }

    // ------------------------------------------------------------------ elegir

    /** Elige a ese jugador (como si se pulsara su fila). */
    public void elegir(UUID id) {
        if (id.equals(elegido)) return;
        elegido = id;
        ModeracionCliente.aviso = "";
        alElegir();
        rehacer();
    }

    /** Cambia lo que se ve del elegido (como si se pulsara el botón de arriba). */
    public void modo(int m) {
        modo = m;
        ModeracionCliente.aviso = "";
        if (elegido != null) alElegir();
        rehacer();
    }

    /** Lo que se pide al servidor al elegir a alguien o cambiar lo que se ve de él. */
    protected abstract void alElegir();

    /** Crea los widgets de la derecha, debajo del botón de arriba. */
    protected abstract void iniciarDerecha(int dx, int dy, int dw, int dh);

    /** Dibuja lo que no son widgets a la derecha. */
    protected void dibujarDerecha(GuiGraphics g, int dx, int dy, int dw, int dh, int mx, int my) {}

    protected ModeracionCliente.Jugador elElegido() {
        for (ModeracionCliente.Jugador j : ModeracionCliente.JUGADORES)
            if (j.id().equals(elegido)) return j;
        return null;
    }

    /** El nombre del elegido (de su estado, o de la lista). */
    protected String nombreElegido() {
        ModeracionCliente.Estado e = ModeracionCliente.estado;
        if (e != null && e.id().equals(elegido)) return e.nombre();
        ModeracionCliente.Jugador j = elElegido();
        return j == null ? "?" : j.nombre();
    }

    /**
     * Por qué este admin no puede poner (con {@code puesto} false) o quitar (con {@code puesto} true) un castigo al
     * elegido: la clave de idioma del motivo, o null si sí puede. Lo decide el servidor; esto es para explicarlo.
     */
    protected String porQueNo(ModeracionCliente.Estado e, boolean puesto, boolean porOp, boolean soyOp) {
        if (e == null) return null;
        if (elegido.equals(net.minecraft.client.Minecraft.getInstance().player.getUUID())) return "panel.nova3.moderar.porque.tu";
        if (!puesto && e.op()) return "panel.nova3.moderar.porque.op";
        if (puesto && porOp && !soyOp) return "panel.nova3.moderar.porque.de_op";
        return null;
    }

    /** Apaga ese botón si hay un motivo, y lo explica al pasar el ratón por encima. */
    protected static void explicar(net.minecraft.client.gui.components.AbstractWidget b, String motivo) {
        if (motivo == null) return;
        b.active = false;
        b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(motivo)));
    }

    /** El estado del elegido, si ha llegado. */
    protected ModeracionCliente.Estado estado() {
        ModeracionCliente.Estado e = ModeracionCliente.estado;
        return e != null && e.id().equals(elegido) ? e : null;
    }

    // ------------------------------------------------------------------ widgets

    @Override
    public boolean usaPie() {
        return true;
    }

    /** Una caja de texto que conserva lo escrito y el foco al rehacer la vista. */
    protected EditBox caja(String nombre, int cx, int cy, int cw, int maximo, String pista) {
        EditBox c = anadir(new EditBox(PanelUi.letra(), cx + 1, cy + 1, cw - 2, BOTON - 2, Component.translatable(pista)));
        c.setMaxLength(maximo);
        c.setValue(textos.getOrDefault(nombre, ""));
        c.setHint(Component.translatable(pista).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        c.setResponder(t -> textos.put(nombre, t));
        cajas.put(nombre, c);
        if (nombre.equals(enfocada)) enfocar(c);
        return c;
    }

    protected String texto(String nombre) {
        return textos.getOrDefault(nombre, "");
    }

    protected void vaciar(String nombre) {
        textos.remove(nombre);
        EditBox c = cajas.get(nombre);
        if (c != null) c.setValue("");
    }

    @Override
    protected void iniciar() {
        version = ModeracionCliente.version;
        cajas.clear();
        int izq = izq();
        EditBox b = caja("buscar", x, y, izq, 16, "panel.nova3.moderar.buscar");
        b.setResponder(t -> {
            textos.put("buscar", t);
            if (!t.equals(buscar)) {
                buscar = t;
                ModeracionCliente.pedirJugadores(seccion, t, 0);
            }
        });

        PanelUi.Lista antes = jugadores;
        jugadores = anadir(new PanelUi.Lista(x, y + CABEZA, izq, h - CABEZA, FILA));
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (ModeracionCliente.Jugador j : ModeracionCliente.JUGADORES)
            filas.add(new PanelUi.Fila(j.id(), Component.literal(j.nombre()), (g, fx, fy, fw, fh, mx, my, encima) -> {
                PanelUi.cara(g, j.id(), fx + 2, fy + 2, 16);
                int am = PanelUi.letra().width(marcas(j.marcas()));
                PanelUi.texto(g, j.nombre(), fx + 22, fy + 6, fw - 26 - am, j.conectado() ? PanelUi.BLANCO : PanelUi.APAGADO);
                // cada marca con su color, de derecha a izquierda
                int mx2 = fx + fw - 3;
                for (int k = MARCAS.length - 1; k >= 0; k--)
                    if ((j.marcas() & MARCAS[k]) != 0) mx2 = PanelUi.derecha(g, SIMBOLOS[k], mx2, fy + 6, COLORES[k]) - 1;
            }, (mx, my, fx, fy, fw) -> elegir(j.id())));
        jugadores.poner(filas, elegido);
        jugadores.seguir(antes);

        if (elegido == null) return;
        int dx = dx(), dw = dw();
        List<Integer> valores = new ArrayList<>();
        for (int i = 0; i < modos.length; i++) valores.add(i);
        anadir(CycleButton.<Integer>builder(i -> Component.translatable(modos[i]))
                .withValues(valores).withInitialValue(modo)
                .create(dx, y, dw, BOTON, Component.literal(nombreElegido()), (btn, v) -> modo(v)));
        iniciarDerecha(dx, y + CABEZA, dw, h - CABEZA);
    }

    /** Las marcas de cada jugador en su fila: congelado, silenciado, sin móvil y op; su símbolo y su color. */
    private static final int[] MARCAS = {Moderar.CONGELADO, Moderar.SILENCIADO, Moderar.SIN_MOVIL, Moderar.OP};
    private static final String[] SIMBOLOS = {"[C]", "[S]", "[M]", "★"};
    private static final int[] COLORES = {0x55FFFF, PanelUi.ROJO, PanelUi.DORADO, PanelUi.AMARILLO};

    static String marcas(int m) {
        StringBuilder s = new StringBuilder();
        for (int k = 0; k < MARCAS.length; k++)
            if ((m & MARCAS[k]) != 0) s.append(SIMBOLOS[k]).append(' ');
        return s.toString().strip();
    }

    @Override
    public void tic() {
        enfocada = null;
        for (Map.Entry<String, EditBox> e : cajas.entrySet())
            if (e.getValue().isFocused()) enfocada = e.getKey();
        if (version != ModeracionCliente.version) rehacer();
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        if (ModeracionCliente.JUGADORES.isEmpty())
            PanelUi.centrado(g, I18n.get("panel.nova3.moderar.nadie"), x + izq() / 2, y + CABEZA + 6, izq(), PanelUi.APAGADO);
        int dx = dx(), dw = dw();
        if (elegido == null) {
            PanelUi.centrado(g, I18n.get("panel.nova3.moderar.elige"), dx + dw / 2, y + h / 2 - 4, dw, PanelUi.GRIS);
            return;
        }
        dibujarDerecha(g, dx, y + CABEZA, dw, h - CABEZA, mx, my);
    }

    @Override
    public void dibujarEncima(GuiGraphics g, int mx, int my) {
        if (!ModeracionCliente.hayAviso() || elegido == null) return;
        String clave = ModeracionCliente.aviso;
        boolean bien = clave.endsWith(".quitado") || clave.endsWith(".ajustado") || clave.endsWith(".borrada") || clave.endsWith(".borrado");
        PanelUi.centrado(g, I18n.get(clave), dx() + dw() / 2, y + h - 10, dw(), bien ? PanelUi.VERDE : PanelUi.ROJO);
    }

    // ------------------------------------------------------------------ piezas para las vistas

    /** Una fila de dos renglones: arriba, en gris, de quién y cuándo; abajo, lo que es. */
    protected static void dosRenglones(GuiGraphics g, int fx, int fy, int fw, String arriba, String derecha, String abajo, int colorAbajo) {
        int ad = derecha.isEmpty() ? 0 : PanelUi.letra().width(derecha) + 6;
        PanelUi.texto(g, arriba, fx + 3, fy + 1, fw - 6 - ad, PanelUi.GRIS);
        if (!derecha.isEmpty()) PanelUi.derecha(g, derecha, fx + fw - 3, fy + 1, PanelUi.APAGADO);
        PanelUi.texto(g, abajo, fx + 3, fy + 11, fw - 6, colorAbajo);
    }

    /** Cuándo fue algo: la hora si es de hoy y, si no, el día y la hora. */
    protected static String cuando(long ms) {
        LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault());
        String hora = String.format("%02d:%02d", t.getHour(), t.getMinute());
        return t.toLocalDate().equals(LocalDate.now()) ? hora : String.format("%02d/%02d ", t.getDayOfMonth(), t.getMonthValue()) + hora;
    }

    /** Lo que queda de un castigo (hora de este cliente hasta la que dura), en palabras. */
    protected static String queda(long hasta) {
        if (hasta == Long.MAX_VALUE) return I18n.get("moderar.nova3.tiempo.siempre");
        long ms = Math.max(0, hasta - net.minecraft.Util.getMillis()), min = Math.max(1, (ms + 59_999L) / 60_000L);
        if (min < 60) return I18n.get("moderar.nova3.tiempo.min", min);
        long horas = (min + 59) / 60;
        return horas < 24 ? I18n.get("moderar.nova3.tiempo.h", horas) : I18n.get("moderar.nova3.tiempo.dias", (horas + 23) / 24);
    }

    /** Una línea del registro de moderación: qué fue, en palabras. */
    protected static String que(ModeracionCliente.Linea l) {
        String clave = "panel.nova3.registro." + l.tipo();
        String t = I18n.exists(clave) ? I18n.get(clave) : l.tipo();
        return l.detalle().isEmpty() ? t : t + ": " + l.detalle();
    }

    /** Las duraciones que se pueden elegir, en palabras. */
    protected static Component duracion(int i) {
        return Component.translatable("panel.nova3.moderar.duracion." + i);
    }
}
