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
    /** Con un vídeo en grande: el botón de reproducir/pausa (cambia de texto al dibujar). */
    private Button play;
    private String respuesta = "";
    private boolean respuestaEnfocada;
    private EditBox caja;
    private PanelUi.Lista lista;
    /** La zona del reporte elegido (cabecera, texto y respuesta), que se desplaza con la rueda, y de qué reporte es. */
    private PanelUi.Lista zona;
    private long zonaDe = -1;
    /** El reporte que atiende otro admin y que se ha pulsado «Atender» una vez: la segunda, se le quita. */
    private long confirmar = -1;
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
        confirmar = -1;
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

    /**
     * El reproductor del vídeo adjunto (se pide en cada fotograma en que se dibuja), o null si lo adjunto no es un vídeo.
     * El vídeo se pide por esta sección ({@code ver_video}), y queda apuntado como lectura con el número del reporte.
     */
    public com.nova3.client.movil.fotos.Reproductor reproductor() {
        ReportesCliente.Detalle d = detalle();
        return d == null || !d.video() ? null : com.nova3.client.movil.fotos.VideosCliente.reproductor("reporte:" + d.foto(), d.foto(), false);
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

    /** Mueve la zona del texto (para las pruebas): 0, arriba del todo; 1, abajo del todo. */
    public void desplazarTexto(double parte) {
        if (zona == null) return;
        // lo que se puede bajar: lo que miden los renglones menos lo que se ve (setScrollAmount no deja pasarse)
        int max = Math.max(0, zona.children().size() * RENGLON + 4 - (zona.abajo() - zona.arriba() - 4));
        zona.setScrollAmount(parte * max);
    }

    /** Hasta dónde llega el texto (debajo queda un renglón para los avisos y, si está abierto, la fila de la respuesta). */
    private int abajoTexto(ReportesCliente.Detalle d) {
        return y + h - (d.estado() == Reporte.CERRADO ? 0 : BOTON + HUECO) - 11;
    }

    /**
     * Dónde va la foto pequeña, arriba a la derecha (con su botón «Ampliar» debajo): x, y, ancho, alto; o null si no
     * lleva. Lo demás del reporte va a su izquierda, en una zona que se desplaza con la rueda.
     */
    private int[] cajaFoto(ReportesCliente.Detalle d) {
        if (d.foto().isEmpty()) return null;
        int fw = Math.min(140, dw() * 2 / 5), fh = Math.min(fw * 3 / 4, abajoTexto(d) - y - BOTON - 2);
        return new int[]{dx() + dw() - fw, y, fw, Math.max(0, fh)};
    }

    /** El ancho de la zona del texto (a la izquierda de la foto, si la hay). */
    private int anchoTexto(ReportesCliente.Detalle d) {
        int[] f = cajaFoto(d);
        return f == null ? dw() : dw() - f[2] - 6;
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
                    String arriba = "#" + f.n() + " " + I18n.get("reportes.nova3.tipo." + Reporte.tipoMostrado(f.tipo())) + " · " + f.autor()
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
        else if (hay && !d.atiende().isEmpty() && !d.atiende().equals(yo)) {
            // lo atiende otro admin: la primera vez pregunta, la segunda se lo quita (y a él le llega un aviso)
            boolean seguro = confirmar == elegido;
            Button a = botonPie(0, n, Component.translatable(seguro ? "panel.nova3.reportes.atender_seguro" : "panel.nova3.reportes.atender"), b -> {
                if (confirmar == elegido) {
                    confirmar = -1;
                    atender(true);
                } else confirmar = elegido;
                rehacer();
            });
            a.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(
                    seguro ? "panel.nova3.reportes.atender_quitar" : "panel.nova3.reportes.atender_otro", d.atiende())));
        } else botonPie(0, n, Component.translatable("panel.nova3.reportes.atender"), b -> atender(false)).active = hay && !d.atiende().equals(yo);
        botonPie(1, n, Component.translatable("panel.nova3.reportes.ir_alli"), b -> accion("ir_alli")).active = hay;
        Button irJugador = botonPie(2, n, Component.translatable("panel.nova3.reportes.ir_jugador"), b -> accion("ir_jugador"));
        irJugador.active = hay && d.autorAqui();
        if (hay && !d.autorAqui())
            irJugador.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("panel.nova3.reportes.no_conectado")));
        if (moderar) {
            UUID quien = hay ? (d.contra() != null ? d.contra() : d.autor()) : null;
            String nombre = hay ? (d.contra() != null ? d.contraNombre() : d.autorNombre()) : "";
            Button m = botonPie(3, 4, Component.translatable("panel.nova3.reportes.moderar"), b -> moderarA(quien));
            m.active = hay;
            if (hay) m.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("panel.nova3.reportes.moderar_a", nombre)));
        }

        // la foto: un botón debajo para verla en grande, y otro para volver
        play = null;
        if (hay && !d.foto().isEmpty()) {
            int[] f = cajaFoto(d);
            if (fotoGrande && d.video()) {
                // un vídeo: volver y reproducir/pausa, uno al lado del otro
                int bw = 120, bx = dx() + (dw() - 2 * bw - HUECO) / 2;
                boton(bx, y + h - BOTON, bw, Component.translatable("panel.nova3.reportes.foto_volver"), null, b -> fotoGrande(false));
                play = boton(bx + bw + HUECO, y + h - BOTON, bw, Component.translatable("panel.nova3.moviles.pausa"), null, b -> {
                    com.nova3.client.movil.fotos.Reproductor rep = reproductor();
                    if (rep != null) rep.alternar();
                });
            } else if (fotoGrande) boton(dx() + (dw() - 120) / 2, y + h - BOTON, 120, Component.translatable("panel.nova3.reportes.foto_volver"), null, b -> fotoGrande(false));
            else boton(f[0], f[1] + f[3] + 2, f[2], Component.translatable(d.video() ? "panel.nova3.reportes.video_ver" : "panel.nova3.reportes.foto_ampliar"),
                    null, b -> fotoGrande(true));
        }

        // lo del reporte (cabecera, texto y respuesta), en una zona que se desplaza con la rueda: así se lee entero
        PanelUi.Lista zonaAntes = zona;
        zona = null;
        if (hay && !fotoGrande) {
            int tw = anchoTexto(d);
            zona = anadir(new PanelUi.Lista(dx() - ENTRE, y, tw + ENTRE, abajoTexto(d) - y, RENGLON));
            zona.poner(renglones(d, zona.getRowWidth() - 2), null);
            if (zonaAntes != null && zonaDe == d.n()) zona.seguir(zonaAntes);
            zonaDe = d.n();
        }

        // la respuesta: una caja y su botón, abajo a la derecha (si no está cerrado)
        if (hay && !cerrado && !fotoGrande) {
            Component cerrar = Component.translatable("panel.nova3.reportes.cerrar");
            int dx = dx(), dw = dw(), bw = Math.min(dw / 2, PanelUi.letra().width(cerrar) + 16), yc = y + h - BOTON;
            caja = anadir(new EditBox(PanelUi.letra(), dx + 1, yc + 1, dw - bw - HUECO - 2, BOTON - 2, Component.translatable("panel.nova3.reportes.respuesta")));
            caja.setMaxLength(Reportes.MAX_TEXTO);
            caja.setValue(respuesta);
            caja.setHint(Component.translatable("panel.nova3.reportes.respuesta").withStyle(ChatFormatting.DARK_GRAY));
            caja.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("panel.nova3.reportes.respuesta.ayuda")));
            caja.setResponder(t -> respuesta = t);
            if (respuestaEnfocada) enfocar(caja);
            boton(dx + dw - bw, yc, bw, cerrar, "panel.nova3.reportes.cerrar.ayuda", b -> {
                long r = elegido;
                String t = respuesta;
                ReportesCliente.accion("cerrar", x -> {
                    x.writeVarLong(r);
                    x.writeUtf(t);
                });
            });
        }
    }

    /** Un renglón de la zona del reporte, de {@link #RENGLON} de alto. */
    private static final int RENGLON = 10;

    /**
     * Los renglones de la zona del reporte: la cabecera (número, tipo y estado; de quién y sobre quién; cuándo; dónde;
     * quién lo atiende o lo cerró; si el autor borró la foto), el texto y, si está cerrado, la respuesta. Todo partido
     * a {@code ancho}, sin cortar nada.
     */
    private static List<PanelUi.Fila> renglones(ReportesCliente.Detalle d, int ancho) {
        List<PanelUi.Fila> l = new ArrayList<>();
        String tipo = "#" + d.n() + " · " + I18n.get("reportes.nova3.tipo." + Reporte.tipoMostrado(d.tipo()));
        String estado = I18n.get("reportes.nova3.estado." + d.estado());
        l.add(new PanelUi.Fila(l.size(), Component.literal(tipo + " " + estado), (g, fx, fy, fw, fh, mx, my, encima) -> {
            int ae = PanelUi.letra().width(estado);
            PanelUi.texto(g, tipo, fx, fy + 1, fw - ae - 6, PanelUi.BLANCO);
            PanelUi.derecha(g, estado, fx + fw - 2, fy + 1, colorEstado(d.estado()));
        }, null));
        String de = I18n.get("panel.nova3.reportes.de", d.autorNombre());
        if (d.contra() != null) de += " · " + I18n.get("panel.nova3.reportes.sobre", d.contraNombre());
        partir(l, de, ancho, PanelUi.GRIS);
        partir(l, cuando(d.cuando()), ancho, PanelUi.GRIS);
        String dim = d.dimension().startsWith("minecraft:") ? d.dimension().substring(10) : d.dimension();
        partir(l, I18n.get("panel.nova3.reportes.donde", dim, d.x(), d.y(), d.z()), ancho, PanelUi.GRIS);
        if (d.estado() == Reporte.CERRADO) {
            String por = d.cerradoPor() + (d.enVanish() ? " (" + I18n.get("panel.nova3.reportes.en_vanish") + ")" : "");
            partir(l, I18n.get("panel.nova3.reportes.cerrado_por", por, cuando(d.cerrado())), ancho, PanelUi.VERDE);
        } else if (!d.atiende().isEmpty()) partir(l, I18n.get("panel.nova3.reportes.lo_atiende", d.atiende()), ancho, 0x55FFFF);
        if (d.fotoBorrada()) partir(l, I18n.get("panel.nova3.reportes.foto_borrada"), ancho, PanelUi.AMARILLO);
        partir(l, "", ancho, 0);
        partir(l, d.texto(), ancho, PanelUi.BLANCO);
        if (d.estado() == Reporte.CERRADO && !d.respuesta().isEmpty()) {
            partir(l, "", ancho, 0);
            partir(l, I18n.get("panel.nova3.reportes.respuesta_dada"), ancho, PanelUi.VERDE);
            partir(l, d.respuesta(), ancho, PanelUi.GRIS);
        }
        return l;
    }

    /** Añade un texto partido en renglones de ese ancho (uno vacío si no hay texto). */
    private static void partir(List<PanelUi.Fila> l, String texto, int ancho, int color) {
        if (texto.isEmpty()) {
            l.add(new PanelUi.Fila(l.size(), Component.empty(), (g, fx, fy, fw, fh, mx, my, encima) -> {}, null));
            return;
        }
        for (FormattedCharSequence r : PanelUi.letra().split(Component.literal(texto), Math.max(20, ancho)))
            l.add(new PanelUi.Fila(l.size(), Component.literal(texto), (g, fx, fy, fw, fh, mx, my, encima) ->
                    g.drawString(PanelUi.letra(), r, fx, fy + 1, color), null));
    }

    /** Se queda el reporte elegido; {@code quitar}: aunque lo atienda otro admin (ya se ha confirmado). */
    private void atender(boolean quitar) {
        long n = elegido;
        if (n < 0) return;
        ReportesCliente.aviso = "";
        ReportesCliente.accion("atender", b -> {
            b.writeVarLong(n);
            b.writeBoolean(quitar);
        });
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
        if (fotoGrande && d.video()) {
            dibujarVideo(g, d, dx, y, dw, h - BOTON - HUECO);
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

        // la foto, arriba a la derecha; lo demás va en la zona que se desplaza, a su izquierda
        int[] f = cajaFoto(d);
        if (f != null && f[3] > 8) {
            FotosCliente.Imagen im = FotosCliente.imagen(d.foto(), FotosCliente.Forma.CUADRADO);
            if (im != null) im.caber(g, f[0], f[1], f[2], f[3]);
            else PanelUi.centrado(g, I18n.get(FotosCliente.noHay(d.foto()) ? "panel.nova3.moviles.foto_no_hay" : "panel.nova3.moderar.cargando"),
                    f[0] + f[2] / 2, f[1] + f[3] / 2 - 4, f[2] - 4, PanelUi.APAGADO);
            // un vídeo: lo que dura, abajo a la izquierda (con la letra del juego, con sombra)
            // (la miniatura es cuadrada y va centrada en la caja: la esquina es la de la imagen, no la de la caja)
            if (d.video()) {
                int lado = Math.min(f[2], f[3]), ix = f[0] + (f[2] - lado) / 2;
                PanelUi.texto(g, "▶" + com.nova3.client.movil.fotos.VideosCliente.tiempo(d.videoMs()), ix + 3, f[1] + f[3] - 11, lado - 6, PanelUi.BLANCO);
            }

        }
    }

    /** El vídeo adjunto en grande: la imagen, debajo la barra de lo que lleva y el tiempo; el botón de abajo dice qué hará. */
    private void dibujarVideo(GuiGraphics g, ReportesCliente.Detalle d, int vx, int vy, int vw, int vh) {
        com.nova3.client.movil.fotos.Reproductor rep = reproductor();
        int abajo = 16;
        if (rep.roto() || FotosCliente.noHay(d.foto())) {
            PanelUi.centrado(g, I18n.get(FotosCliente.noHay(d.foto()) ? "panel.nova3.moviles.foto_no_hay" : "panel.nova3.moviles.video_no"),
                    vx + vw / 2, vy + vh / 2 - 4, vw, PanelUi.APAGADO);
            if (play != null) play.active = false;
            return;
        }
        int[] donde = rep.dibujar(g, vx, vy, vw, vh - abajo, false);
        if (donde == null || !rep.listo())
            PanelUi.centrado(g, I18n.get("panel.nova3.moderar.cargando"), vx + vw / 2, vy + (vh - abajo) / 2 - 4, vw, PanelUi.APAGADO);
        int dur = rep.duracion() > 0 ? rep.duracion() : d.videoMs();
        String t = com.nova3.client.movil.fotos.VideosCliente.tiempo(rep.posicion()) + " / " + com.nova3.client.movil.fotos.VideosCliente.tiempo(dur);
        int anchoT = PanelUi.letra().width(t), ancho = Math.min(182, vw - anchoT - 8);
        int bx = vx + (vw - ancho - anchoT - 8) / 2, by = vy + vh - abajo + 6;
        PanelUi.barra(g, bx, by + 2, ancho, dur <= 0 ? 0F : (float) rep.posicion() / dur, PanelUi.BARRA_BLANCA);
        PanelUi.texto(g, t, bx + ancho + 8, by, anchoT + 2, PanelUi.GRIS);
        if (play != null) {
            play.active = rep.listo();
            play.setMessage(Component.translatable(rep.reproduciendo() ? "panel.nova3.moviles.pausa" : "panel.nova3.moviles.reproducir"));
        }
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
