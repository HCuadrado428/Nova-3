package com.nova3.client.admin.reportes;

import com.nova3.admin.moderar.Moderacion;
import com.nova3.admin.reportes.Reporte;
import com.nova3.admin.reportes.Reportes;
import com.nova3.client.admin.PanelCliente;
import com.nova3.client.admin.PanelScreen;
import com.nova3.client.admin.PanelUi;
import com.nova3.client.admin.VistaPanel;
import com.nova3.client.admin.moderar.VistaModerar;
import com.nova3.client.movil.fotos.FotosCliente;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * La sección Reportes: a la izquierda, el filtro (abiertos, los que atiendo, cerrados) y la lista; a la derecha, el
 * reporte elegido (quién, de quién, cuándo, dónde, el texto, la foto y la respuesta). Abajo, sus botones: atender (o
 * reabrir), ir allí, ir al jugador y moderar a quien se reporta; encima, la respuesta y «Responder y cerrar».
 */
public class VistaReportes extends VistaPanel {

    private static final int FILA = 24, CABEZA = 24, ENTRE = 6;
    private static final String[] FILTROS = {"panel.nova3.reportes.filtro.abiertos", "panel.nova3.reportes.filtro.mios", "panel.nova3.reportes.filtro.cerrados"};

    private int filtro = Reportes.ABIERTOS;
    private long elegido = -1;
    /** Si la foto se ve en grande (ocupando la derecha). */
    private boolean fotoGrande;
    private String respuesta = "";
    private boolean respuestaEnfocada;
    private EditBox caja;
    private PanelUi.Lista lista;
    private int version = -1;

    public VistaReportes() {
        pedirLista();
    }

    private void pedirLista() {
        ReportesCliente.listaVieja = false;
        ReportesCliente.pedirLista(filtro, Long.MAX_VALUE);
    }

    // ------------------------------------------------------------------ medidas

    private int izq() {
        return Math.max(130, Math.min(220, w * 2 / 5));
    }

    private int dx() {
        return x + izq() + ENTRE;
    }

    private int dw() {
        return w - izq() - ENTRE;
    }

    /** El reporte elegido, si ha llegado. */
    private ReportesCliente.Detalle detalle() {
        ReportesCliente.Detalle d = ReportesCliente.detalle;
        return d != null && d.n() == elegido ? d : null;
    }

    // ------------------------------------------------------------------ lo que se puede hacer desde fuera

    /** Elige ese reporte (como si se pulsara su fila) y lo pide entero. */
    public void abrirReporte(long n) {
        elegido = n;
        fotoGrande = false;
        ReportesCliente.aviso = "";
        ReportesCliente.pedirReporte(n);
        rehacer();
    }

    /** Cambia el filtro de la lista (como si se pulsara el botón de arriba). */
    public void filtro(int f) {
        filtro = f;
        pedirLista();
        rehacer();
    }

    /** Ve la foto en grande o la vuelve a dejar pequeña. */
    public void fotoGrande(boolean si) {
        fotoGrande = si;
        rehacer();
    }

    /** Escribe una respuesta en la caja (para las pruebas). */
    public void escribir(String texto) {
        respuesta = texto;
        if (caja != null) caja.setValue(texto);
    }

    /** Hasta dónde llega el texto (debajo queda un renglón para los avisos y, si está abierto, la fila de la respuesta). */
    private int abajoTexto(ReportesCliente.Detalle d) {
        return y + h - (d.estado() == Reporte.CERRADO ? 0 : BOTON + HUECO) - 11;
    }

    /**
     * Dónde va la foto pequeña, arriba a la derecha (con su botón «Ampliar» debajo): x, y, ancho, alto; o null si no
     * lleva. Lo demás del reporte se escribe a su izquierda.
     */
    private int[] cajaFoto(ReportesCliente.Detalle d) {
        if (d.foto().isEmpty()) return null;
        int fw = Math.min(140, dw() * 2 / 5), fh = Math.min(fw * 3 / 4, abajoTexto(d) - y - BOTON - 2);
        return new int[]{dx() + dw() - fw, y, fw, Math.max(0, fh)};
    }

    /** El ancho de lo que se escribe del reporte (a la izquierda de la foto, si la hay). */
    private int anchoTexto(ReportesCliente.Detalle d) {
        int[] f = cajaFoto(d);
        return f == null ? dw() : dw() - f[2] - 8;
    }

    // ------------------------------------------------------------------ widgets

    @Override
    public boolean usaPie() {
        return true;
    }

    @Override
    protected void iniciar() {
        version = ReportesCliente.version;
        caja = null;
        int izq = izq();
        List<Integer> valores = List.of(Reportes.ABIERTOS, Reportes.MIOS, Reportes.CERRADOS);
        anadir(CycleButton.<Integer>builder(i -> Component.translatable(FILTROS[i])).withValues(valores).withInitialValue(filtro)
                .create(x, y, izq, BOTON, Component.translatable("panel.nova3.reportes.ver"), (b, v) -> filtro(v)));

        PanelUi.Lista antes = lista;
        lista = anadir(new PanelUi.Lista(x, y + CABEZA, izq, h - CABEZA, FILA));
        List<PanelUi.Fila> filas = new ArrayList<>();
        if (ReportesCliente.filtro == filtro) {
            for (ReportesCliente.Fila f : ReportesCliente.LISTA)
                filas.add(new PanelUi.Fila(f.n(), Component.literal("#" + f.n() + " " + f.previa()), (g, fx, fy, fw, fh, mx, my, encima) -> {
                    String arriba = "#" + f.n() + " " + I18n.get("reportes.nova3.tipo." + f.tipo()) + " · " + f.autor()
                            + (f.contra().isEmpty() ? "" : " → " + f.contra());
                    String cuando = cuando(f.cuando());
                    int ad = PanelUi.letra().width(cuando) + 6;
                    PanelUi.texto(g, arriba, fx + 3, fy + 2, fw - 6 - ad, colorEstado(f.estado()));
                    PanelUi.derecha(g, cuando, fx + fw - 3, fy + 2, PanelUi.APAGADO);
                    String abajo = (f.foto() ? "[" + I18n.get("panel.nova3.reportes.foto") + "] " : "") + f.previa();
                    PanelUi.texto(g, abajo, fx + 3, fy + 12, fw - 6, f.estado() == Reporte.CERRADO ? PanelUi.GRIS : PanelUi.BLANCO);
                }, (mx, my, fx, fy, fw) -> abrirReporte(f.n())));
            if (ReportesCliente.hayMas && !ReportesCliente.LISTA.isEmpty()) {
                long ultimo = ReportesCliente.LISTA.get(ReportesCliente.LISTA.size() - 1).n();
                filas.add(new PanelUi.Fila(-2L, Component.translatable("panel.nova3.moderar.anteriores"), (g, fx, fy, fw, fh, mx, my, encima) ->
                        PanelUi.centrado(g, I18n.get("panel.nova3.moderar.anteriores"), fx + fw / 2, fy + 8, fw - 6, PanelUi.GRIS),
                        (mx, my, fx, fy, fw) -> ReportesCliente.pedirLista(filtro, ultimo)));
            }
        }
        lista.poner(filas, elegido < 0 ? null : elegido);
        lista.seguir(antes);

        ReportesCliente.Detalle d = detalle();
        boolean hay = d != null, cerrado = hay && d.estado() == Reporte.CERRADO;
        boolean moderar = PanelCliente.SECCIONES.contains(Moderacion.MODERAR);
        int n = moderar ? 4 : 3;
        String yo = Minecraft.getInstance().player == null ? "" : Minecraft.getInstance().player.getGameProfile().getName();
        if (cerrado) botonPie(0, n, Component.translatable("panel.nova3.reportes.reabrir"), b -> accion("reabrir"));
        else botonPie(0, n, Component.translatable("panel.nova3.reportes.atender"), b -> accion("atender")).active = hay && !d.atiende().equals(yo);
        botonPie(1, n, Component.translatable("panel.nova3.reportes.ir_alli"), b -> accion("ir_alli")).active = hay;
        Button irJugador = botonPie(2, n, Component.translatable("panel.nova3.reportes.ir_jugador"), b -> accion("ir_jugador"));
        irJugador.active = hay && d.autorAqui();
        if (hay && !d.autorAqui())
            irJugador.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("panel.nova3.moderar.no_conectado")));
        if (moderar) {
            UUID quien = hay ? (d.contra() != null ? d.contra() : d.autor()) : null;
            String nombre = hay ? (d.contra() != null ? d.contraNombre() : d.autorNombre()) : "";
            Button m = botonPie(3, 4, Component.translatable("panel.nova3.reportes.moderar"), b -> moderarA(quien));
            m.active = hay;
            if (hay) m.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("panel.nova3.reportes.moderar_a", nombre)));
        }

        // la foto: un botón debajo para verla en grande, y otro para volver
        if (hay && !d.foto().isEmpty()) {
            int[] f = cajaFoto(d);
            if (fotoGrande) boton(dx() + (dw() - 120) / 2, y + h - BOTON, 120, Component.translatable("panel.nova3.reportes.foto_volver"), null, b -> fotoGrande(false));
            else boton(f[0], f[1] + f[3] + 2, f[2], Component.translatable("panel.nova3.reportes.foto_ampliar"), null, b -> fotoGrande(true));
        }

        // la respuesta: una caja y su botón, abajo a la derecha (si no está cerrado)
        if (hay && !cerrado && !fotoGrande) {
            int dx = dx(), dw = dw(), bw = Math.min(130, dw / 2), yc = y + h - BOTON;
            caja = anadir(new EditBox(PanelUi.letra(), dx + 1, yc + 1, dw - bw - HUECO - 2, BOTON - 2, Component.translatable("panel.nova3.reportes.respuesta")));
            caja.setMaxLength(Reportes.MAX_TEXTO);
            caja.setValue(respuesta);
            caja.setHint(Component.translatable("panel.nova3.reportes.respuesta").withStyle(ChatFormatting.DARK_GRAY));
            caja.setResponder(t -> respuesta = t);
            if (respuestaEnfocada) enfocar(caja);
            boton(dx + dw - bw, yc, bw, Component.translatable("panel.nova3.reportes.cerrar"), "panel.nova3.reportes.cerrar.ayuda", b -> {
                long r = elegido;
                String t = respuesta;
                ReportesCliente.accion("cerrar", x -> {
                    x.writeVarLong(r);
                    x.writeUtf(t);
                });
            });
        }
    }

    private void accion(String que) {
        long n = elegido;
        if (n < 0) return;
        ReportesCliente.aviso = "";
        ReportesCliente.accion(que, b -> b.writeVarLong(n));
    }

    /** Abre la sección Moderar con ese jugador elegido. */
    private static void moderarA(UUID id) {
        if (id == null || !(Minecraft.getInstance().screen instanceof PanelScreen p) || !p.ir(Moderacion.MODERAR)) return;
        if (p.vista() instanceof VistaModerar v) v.elegir(id);
    }

    @Override
    public void tic() {
        respuestaEnfocada = caja != null && caja.isFocused();
        if (ReportesCliente.listaVieja) pedirLista();
        // si lo elegido ha cambiado (lo ha cerrado otro, por ejemplo), la respuesta escrita ya no vale
        ReportesCliente.Detalle d = detalle();
        if (d != null && d.estado() == Reporte.CERRADO && !respuesta.isEmpty()) respuesta = "";
        if (version != ReportesCliente.version) rehacer();
    }

    // ------------------------------------------------------------------ dibujar

    static int colorEstado(int estado) {
        return estado == Reporte.ABIERTO ? PanelUi.AMARILLO : estado == Reporte.ATENDIENDO ? 0x55FFFF : PanelUi.GRIS;
    }

    /** Cuándo fue algo: la hora si es de hoy y, si no, el día y la hora. */
    static String cuando(long ms) {
        LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault());
        String hora = String.format("%02d:%02d", t.getHour(), t.getMinute());
        return t.toLocalDate().equals(LocalDate.now()) ? hora : String.format("%02d/%02d ", t.getDayOfMonth(), t.getMonthValue()) + hora;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        int izq = izq(), dx = dx(), dw = dw();
        if (ReportesCliente.filtro == filtro && ReportesCliente.LISTA.isEmpty())
            PanelUi.centrado(g, I18n.get("panel.nova3.reportes.vacia"), x + izq / 2, y + CABEZA + 8, izq, PanelUi.APAGADO);
        if (elegido < 0) {
            PanelUi.centrado(g, I18n.get("panel.nova3.reportes.elige"), dx + dw / 2, y + h / 2 - 4, dw, PanelUi.GRIS);
            return;
        }
        ReportesCliente.Detalle d = detalle();
        if (d == null) {
            PanelUi.texto(g, I18n.get("panel.nova3.moderar.cargando"), dx, y + 4, dw, PanelUi.APAGADO);
            return;
        }
        if (fotoGrande && !d.foto().isEmpty()) {
            FotosCliente.Imagen im = FotosCliente.imagen(d.foto(), FotosCliente.Forma.GRANDE);
            if (im == null) im = FotosCliente.imagen(d.foto(), FotosCliente.Forma.CUADRADO);
            if (im != null) im.caber(g, dx, y, dw, h - BOTON - HUECO);
            else PanelUi.centrado(g, I18n.get(FotosCliente.noHay(d.foto()) ? "panel.nova3.moviles.foto_no_hay" : "panel.nova3.moderar.cargando"),
                    dx + dw / 2, y + h / 2 - 4, dw, PanelUi.APAGADO);
            return;
        }

        // la foto, arriba a la derecha; todo lo demás, a su izquierda
        int[] f = cajaFoto(d);
        if (f != null && f[3] > 8) {
            FotosCliente.Imagen im = FotosCliente.imagen(d.foto(), FotosCliente.Forma.CUADRADO);
            if (im != null) im.caber(g, f[0], f[1], f[2], f[3]);
            else PanelUi.centrado(g, I18n.get(FotosCliente.noHay(d.foto()) ? "panel.nova3.moviles.foto_no_hay" : "panel.nova3.moderar.cargando"),
                    f[0] + f[2] / 2, f[1] + f[3] / 2 - 4, f[2] - 4, PanelUi.APAGADO);
        }
        int tw = anchoTexto(d), abajo = abajoTexto(d);

        // la cabecera: número, tipo y estado; de quién y sobre quién; cuándo; dónde; quién lo atiende o lo cerró
        int ty = y + 1;
        String estado = I18n.get("reportes.nova3.estado." + d.estado());
        int ae = PanelUi.letra().width(estado);
        PanelUi.texto(g, "#" + d.n() + " · " + I18n.get("reportes.nova3.tipo." + d.tipo()), dx, ty, tw - ae - 8, PanelUi.BLANCO);
        PanelUi.derecha(g, estado, dx + tw, ty, colorEstado(d.estado()));
        ty += 12;
        String de = I18n.get("panel.nova3.reportes.de", d.autorNombre());
        if (d.contra() != null) de += " · " + I18n.get("panel.nova3.reportes.sobre", d.contraNombre());
        PanelUi.texto(g, de, dx, ty, tw, PanelUi.GRIS);
        ty += 11;
        PanelUi.texto(g, cuando(d.cuando()), dx, ty, tw, PanelUi.GRIS);
        ty += 11;
        String dim = d.dimension().startsWith("minecraft:") ? d.dimension().substring(10) : d.dimension();
        PanelUi.texto(g, I18n.get("panel.nova3.reportes.donde", dim, d.x(), d.y(), d.z()), dx, ty, tw, PanelUi.GRIS);
        ty += 11;
        if (d.estado() == Reporte.CERRADO) {
            String por = d.cerradoPor() + (d.enVanish() ? " (" + I18n.get("panel.nova3.reportes.en_vanish") + ")" : "");
            PanelUi.texto(g, I18n.get("panel.nova3.reportes.cerrado_por", por, cuando(d.cerrado())), dx, ty, tw, PanelUi.VERDE);
            ty += 11;
        } else if (!d.atiende().isEmpty()) {
            PanelUi.texto(g, I18n.get("panel.nova3.reportes.lo_atiende", d.atiende()), dx, ty, tw, 0x55FFFF);
            ty += 11;
        }
        ty += 4;

        // el texto y, si está cerrado, la respuesta (por debajo de la foto, a todo lo ancho)
        int finFoto = f == null ? y : f[1] + f[3] + 2 + BOTON + 2;
        ty = parrafo(g, d.texto(), dx, ty, tw, finFoto, dw, abajo, PanelUi.BLANCO);
        if (d.estado() == Reporte.CERRADO && !d.respuesta().isEmpty()) {
            ty += 5;
            if (ty + 9 <= abajo) PanelUi.texto(g, I18n.get("panel.nova3.reportes.respuesta_dada"), dx, ty, ty < finFoto ? tw : dw, PanelUi.VERDE);
            parrafo(g, d.respuesta(), dx, ty + 11, tw, finFoto, dw, abajo, PanelUi.GRIS);
        }
    }

    /**
     * Un texto partido en renglones, sin pasar de {@code abajo}: de ancho {@code ancho} mientras está al lado de la foto
     * (hasta {@code finFoto}) y de {@code anchoLibre} por debajo de ella. @return dónde acaba
     */
    private static int parrafo(GuiGraphics g, String texto, int px, int py, int ancho, int finFoto, int anchoLibre, int abajo, int color) {
        String resto = texto;
        while (!resto.isEmpty() && py + 9 <= abajo) {
            int w = py < finFoto ? ancho : anchoLibre;
            List<FormattedCharSequence> rs = PanelUi.letra().split(Component.literal(resto), Math.max(20, w));
            if (rs.isEmpty()) break;
            StringBuilder linea = new StringBuilder();
            rs.get(0).accept((k, estilo, letra) -> {
                linea.appendCodePoint(letra);
                return true;
            });
            g.drawString(PanelUi.letra(), rs.get(0), px, py, color);
            py += 10;
            if (linea.length() == 0 || linea.length() >= resto.length()) break;
            resto = resto.substring(linea.length()).stripLeading();
        }
        return py;
    }

    @Override
    public void dibujarEncima(GuiGraphics g, int mx, int my) {
        if (!ReportesCliente.hayAviso() || elegido < 0) return;
        String clave = ReportesCliente.aviso;
        boolean bien = clave.endsWith(".cerrado");
        ReportesCliente.Detalle d = detalle();
        int yAviso = d != null ? abajoTexto(d) + 2 : y + h - 10;
        PanelUi.centrado(g, I18n.get(clave), dx() + dw() / 2, yAviso, dw(), bien ? PanelUi.VERDE : PanelUi.ROJO);
    }
}
