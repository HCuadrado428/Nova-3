package com.nova3.client.admin.moderar;

import com.nova3.admin.moderar.Moderacion;
import com.nova3.banco.Movimiento;
import com.nova3.client.admin.PanelUi;
import com.nova3.client.banco.BancoUi;
import com.nova3.client.movil.fotos.FotosCliente;
import com.nova3.client.movil.fotos.Reproductor;
import com.nova3.client.movil.fotos.VideosCliente;
import com.nova3.movil.chats.Mensaje;
import com.nova3.movil.fotos.FotoInfo;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.llamadas.Llamadas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * La sección Móvil (solo op): del jugador elegido, con el botón de arriba, sus chats (y leerlos), su banco (y ajustar
 * el saldo), sus fotos y vídeos (verlos, reproducirlos y borrarlos), sus publicaciones y comentarios de Minegram (borrarlos), quitarle el móvil,
 * su historial de llamadas (con quién, cuándo y cuánto duró) y el registro de lecturas de todos los admins. Lo que se lee aquí queda apuntado en el servidor; el jugador no se
 * entera. Borrar y ajustar piden un motivo, que se escribe en la caja de abajo.
 */
public class VistaMoviles extends VistaModeracion {

    public static final int CHATS = 0, BANCO = 1, FOTOS = 2, PUBLICACIONES = 3, COMENTARIOS = 4, MOVIL = 5, LLAMADAS = 6, LECTURAS = 7;

    /** El chat que se está leyendo (-1: la lista de chats) y la foto que se ve en grande (null: ninguna). */
    private int chat = -1;
    private String foto;
    /** Lo elegido en la lista de cada momento (una foto, una publicación, un comentario). */
    private Object fila;
    private int duracion;
    private PanelUi.Lista lista;
    /** Con un vídeo en grande: el botón de reproducir/pausa (cambia de texto al dibujar). */
    private Button play;

    public VistaMoviles() {
        super(Moderacion.MOVILES, "panel.nova3.moviles.modo.chats", "panel.nova3.moviles.modo.banco", "panel.nova3.moviles.modo.fotos",
                "panel.nova3.moviles.modo.publicaciones", "panel.nova3.moviles.modo.comentarios", "panel.nova3.moviles.modo.movil",
                "panel.nova3.moviles.modo.llamadas", "panel.nova3.moviles.modo.lecturas");
    }

    @Override
    protected void alElegir() {
        chat = -1;
        foto = null;
        fila = null;
        ModeracionCliente.pedirEstado(seccion, elegido);
        switch (modo) {
            case CHATS -> pedirChats(0);
            case BANCO -> pedirBanco(Long.MAX_VALUE);
            case FOTOS -> pedirFotos(Long.MAX_VALUE);
            case PUBLICACIONES -> pedirPublicaciones(Long.MAX_VALUE);
            case COMENTARIOS -> pedirComentarios(0);
            case LLAMADAS -> pedirLlamadas(0);
            case LECTURAS -> pedirLecturas(Long.MAX_VALUE);
            default -> {}
        }
    }

    // ------------------------------------------------------------------ lo que se pide

    private void pedirChats(int desde) {
        ModeracionCliente.accion(seccion, "pedir_chats", b -> {
            b.writeUUID(elegido);
            b.writeVarInt(desde);
        });
    }

    /** Abre (o pide más de) un chat: cada página que se pide queda apuntada en el servidor como lectura. */
    public void leer(int id, long antesDe) {
        chat = id;
        // lo que llegue tarde de otro chat (o de otra persona) se tira
        ModeracionCliente.chatPedido = id;
        ModeracionCliente.chatPedidoDe = elegido;
        // abrirlo de nuevo: lo de la vez anterior ya no vale (si no, la lista se quedaría donde estaba, sin lo último)
        if (antesDe == Long.MAX_VALUE) {
            ModeracionCliente.MENSAJES.clear();
            ModeracionCliente.mensajesChat = -1;
        }
        ModeracionCliente.accion(seccion, "leer_chat", b -> {
            b.writeUUID(elegido);
            b.writeVarInt(id);
            b.writeLong(antesDe);
        });
        rehacer();
    }

    private void pedirBanco(long antesDe) {
        ModeracionCliente.accion(seccion, "pedir_banco", b -> {
            b.writeUUID(elegido);
            b.writeLong(antesDe);
        });
    }

    private void pedirFotos(long antesDe) {
        ModeracionCliente.accion(seccion, "pedir_fotos", b -> {
            b.writeUUID(elegido);
            b.writeLong(antesDe);
        });
    }

    private void pedirPublicaciones(long antesDe) {
        ModeracionCliente.accion(seccion, "pedir_publicaciones", b -> {
            b.writeUUID(elegido);
            b.writeLong(antesDe);
        });
    }

    private void pedirComentarios(int desde) {
        ModeracionCliente.accion(seccion, "pedir_comentarios", b -> {
            b.writeUUID(elegido);
            b.writeVarInt(desde);
        });
    }

    /** Una página de su historial de llamadas: cada una queda apuntada en el servidor como lectura. */
    private void pedirLlamadas(int desde) {
        ModeracionCliente.accion(seccion, "pedir_llamadas", b -> {
            b.writeUUID(elegido);
            b.writeVarInt(desde);
        });
    }

    private void pedirLecturas(long antesDe) {
        ModeracionCliente.accion(seccion, "pedir_lecturas", b -> b.writeLong(antesDe));
    }

    /**
     * El reproductor del vídeo que se ve en grande (se pide en cada fotograma en que se dibuja). El vídeo se pide por el
     * panel ({@code ver_video}), y cada vez queda apuntado como lectura en el servidor.
     */
    public Reproductor reproductor() {
        return foto == null || !ModeracionCliente.esVideo(foto) ? null : VideosCliente.reproductor("mod:" + foto, foto, false);
    }

    /** Ve una foto (o un vídeo) en grande. */
    public void verFoto(String id) {
        foto = id;
        rehacer();
    }

    // ------------------------------------------------------------------ widgets

    /** La caja del motivo y, a su derecha, esos botones: es la fila de abajo de todo lo que borra o ajusta. */
    private Button[] pieConMotivo(Component[] textos, Button.OnPress[] acciones) {
        int n = textos.length, anchoB = Math.min(70, (pieW - HUECO * n) / (n + 2));
        int anchoCaja = pieW - n * (anchoB + HUECO);
        EditBox motivo = caja("motivo", pieX, pieY, anchoCaja, Moderacion.MAX_MOTIVO, "panel.nova3.moviles.motivo");
        motivo.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("panel.nova3.moviles.motivo.ayuda")));
        Button[] botones = new Button[n];
        for (int i = 0; i < n; i++)
            botones[i] = anadir(Button.builder(textos[i], acciones[i]).bounds(pieX + anchoCaja + HUECO + i * (anchoB + HUECO), pieY, anchoB, BOTON).build());
        return botones;
    }

    private String motivo() {
        return texto("motivo").strip();
    }

    /** Una fila al final de una lista para pedir lo siguiente. */
    private static PanelUi.Fila filaMas(Runnable pedir) {
        String t = I18n.get("panel.nova3.moderar.mas");
        return new PanelUi.Fila("mas", Component.literal(t), (g, fx, fy, fw, fh, mx, my, encima) ->
                PanelUi.centrado(g, t, fx + fw / 2, fy + fh / 2 - 4, fw, encima ? PanelUi.AMARILLO : PanelUi.GRIS), (mx, my, fx, fy, fw) -> pedir.run());
    }

    private PanelUi.Lista lista(int dx, int dy, int dw, int dh, int alto, List<PanelUi.Fila> filas, PanelUi.Lista antes) {
        lista = anadir(new PanelUi.Lista(dx, dy, dw, dh, alto));
        lista.poner(filas, fila);
        lista.seguir(antes);
        return lista;
    }

    @Override
    protected void iniciarDerecha(int dx, int dy, int dw, int dh) {
        PanelUi.Lista antes = lista;
        lista = null;
        if (foto != null) {
            iniciarFoto();
            return;
        }
        switch (modo) {
            case CHATS -> iniciarChats(dx, dy, dw, dh, antes);
            case BANCO -> iniciarBanco(dx, dy, dw, dh, antes);
            case FOTOS -> iniciarFotos(dx, dy, dw, dh, antes);
            case PUBLICACIONES -> iniciarPublicaciones(dx, dy, dw, dh, antes);
            case COMENTARIOS -> iniciarComentarios(dx, dy, dw, dh, antes);
            case MOVIL -> iniciarMovil(dx, dy, dw);
            case LLAMADAS -> iniciarLlamadas(dx, dy, dw, dh, antes);
            default -> iniciarLecturas(dx, dy, dw, dh, antes);
        }
    }

    private void iniciarFoto() {
        String id = foto;
        play = null;
        if (ModeracionCliente.esVideo(id)) {
            Button[] bs = pieConMotivo(new Component[]{Component.translatable("gui.back"), Component.translatable("panel.nova3.moviles.pausa"),
                    Component.translatable("panel.nova3.moviles.borrar")}, new Button.OnPress[]{b -> verFoto(null), b -> {
                Reproductor rep = reproductor();
                if (rep != null) rep.alternar();
            }, b -> borrarFoto(id)});
            play = bs[1];
            return;
        }
        pieConMotivo(new Component[]{Component.translatable("gui.back"), Component.translatable("panel.nova3.moviles.borrar")},
                new Button.OnPress[]{b -> verFoto(null), b -> borrarFoto(id)});
    }

    private void borrarFoto(String id) {
        String m = motivo();
        ModeracionCliente.accion(seccion, "borrar_foto", b -> {
            b.writeUtf(id, Fotos.LARGO_ID);
            b.writeUtf(m);
        });
        if (!m.isEmpty()) {
            foto = null;
            fila = null;
            vaciar("motivo");
            rehacer();
        }
    }

    private void iniciarChats(int dx, int dy, int dw, int dh, PanelUi.Lista antes) {
        if (chat >= 0) {
            botonPie(0, 1, Component.translatable("gui.back"), b -> {
                chat = -1;
                rehacer();
            });
            if (ModeracionCliente.mensajesChat != chat) return;
            List<PanelUi.Fila> filas = new ArrayList<>();
            List<Mensaje> ms = ModeracionCliente.MENSAJES;
            if (ModeracionCliente.mensajesMas && !ms.isEmpty()) {
                long antesDe = ms.get(0).n();
                filas.add(filaMas(() -> leer(chat, antesDe)));
            }
            for (Mensaje m : ms) {
                boolean conFoto = "foto".equals(m.tipoAdjunto());
                String idFoto = conFoto ? m.adjunto().getString("id") : null;
                String queEs = conFoto && m.adjunto().getInt("duracion") > 0
                        ? I18n.get("panel.nova3.moviles.video") + " " + VideosCliente.tiempo(m.adjunto().getInt("duracion")) : I18n.get("panel.nova3.moviles.foto");
                String texto = conFoto ? "[" + queEs + "] " + m.texto() : m.tipoAdjunto().isEmpty() ? m.texto()
                        : "[" + m.tipoAdjunto() + "] " + m.texto();
                filas.add(new PanelUi.Fila(m.n(), Component.literal(texto), (g, fx, fy, fw, fh, mx, my, encima) -> {
                    int ancho = fw;
                    if (conFoto) {
                        FotosCliente.Imagen im = FotosCliente.imagen(idFoto, FotosCliente.Forma.CUADRADO);
                        if (im != null) im.llenar(g, fx + fw - 21, fy + 1, 18, 18);
                        ancho -= 22;
                    }
                    dosRenglones(g, fx, fy, ancho, m.nombre(), cuando(m.cuando()), texto, PanelUi.BLANCO);
                }, conFoto ? (mx, my, fx, fy, fw) -> verFoto(idFoto) : null));
            }
            lista(dx, dy, dw, dh, 22, filas, antes);
            // se empieza por lo último
            if (antes == null) lista.setScrollAmount(Double.MAX_VALUE);
            return;
        }
        if (!elegido.equals(ModeracionCliente.chatsDe)) return;
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (ModeracionCliente.ChatDe c : ModeracionCliente.CHATS) {
            String detalle = I18n.get(c.grupo() ? "panel.nova3.moviles.chat_grupo" : "panel.nova3.moviles.chat_privado", c.miembros(), c.mensajes());
            filas.add(new PanelUi.Fila(c.id(), Component.literal(c.nombre()), (g, fx, fy, fw, fh, mx, my, encima) ->
                    dosRenglones(g, fx, fy, fw, detalle, cuando(c.ultimo()), c.nombre(), PanelUi.BLANCO),
                    (mx, my, fx, fy, fw) -> leer(c.id(), Long.MAX_VALUE)));
        }
        if (ModeracionCliente.CHATS.size() < ModeracionCliente.chatsTotal) {
            int desde = ModeracionCliente.CHATS.size();
            filas.add(filaMas(() -> pedirChats(desde)));
        }
        lista(dx, dy, dw, dh, 22, filas, antes);
    }

    private void iniciarBanco(int dx, int dy, int dw, int dh, PanelUi.Lista antes) {
        int mitad = (dw - HUECO) / 2;
        EditBox cantidad = caja("cantidad", dx + mitad + HUECO, dy, dw - mitad - HUECO, 10, "panel.nova3.moviles.cantidad");
        cantidad.setFilter(t -> t.chars().allMatch(Character::isDigit));
        pieConMotivo(new Component[]{Component.translatable("panel.nova3.moviles.sumar"), Component.translatable("panel.nova3.moviles.restar")},
                new Button.OnPress[]{b -> ajustar(1), b -> ajustar(-1)});
        if (!elegido.equals(ModeracionCliente.bancoDe)) return;
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (Movimiento m : ModeracionCliente.MOVIMIENTOS) {
            String importe = (m.cantidad() > 0 ? "+" : "") + BancoUi.importe(m.cantidad());
            String abajo = BancoUi.titulo(m) + (m.concepto().isEmpty() ? "" : ": " + m.concepto());
            filas.add(new PanelUi.Fila(m.n(), Component.literal(abajo), (g, fx, fy, fw, fh, mx, my, encima) -> {
                dosRenglones(g, fx, fy, fw, cuando(m.cuando()), "", abajo, PanelUi.BLANCO);
                PanelUi.derecha(g, importe, fx + fw - 3, fy + 1, m.cantidad() > 0 ? PanelUi.VERDE : PanelUi.ROJO);
            }, null));
        }
        if (ModeracionCliente.bancoMas && !ModeracionCliente.MOVIMIENTOS.isEmpty()) {
            long antesDe = ModeracionCliente.MOVIMIENTOS.get(ModeracionCliente.MOVIMIENTOS.size() - 1).n();
            filas.add(filaMas(() -> pedirBanco(antesDe)));
        }
        lista(dx, dy + CABEZA, dw, dh - CABEZA, 22, filas, antes);
    }

    private void ajustar(int signo) {
        long n;
        try {
            n = Long.parseLong(texto("cantidad"));
        } catch (NumberFormatException e) {
            return;
        }
        long cambio = signo * n;
        String m = motivo();
        ModeracionCliente.accion(seccion, "ajustar", b -> {
            b.writeUUID(elegido);
            b.writeLong(cambio);
            b.writeUtf(m);
        });
    }

    private void iniciarFotos(int dx, int dy, int dw, int dh, PanelUi.Lista antes) {
        Object elegida = fila;
        Button[] bs = pieConMotivo(new Component[]{Component.translatable("panel.nova3.moviles.ver"), Component.translatable("panel.nova3.moviles.borrar")},
                new Button.OnPress[]{b -> verFoto((String) elegida), b -> borrarFoto((String) elegida)});
        boolean hay = elegida instanceof String id && ModeracionCliente.FOTOS.stream().anyMatch(f -> f.id().equals(id));
        bs[0].active = bs[1].active = hay;
        if (!elegido.equals(ModeracionCliente.fotosDe)) return;
        // las miniaturas, más grandes cuanto más sitio hay (de 34 a 64), y las que quepan por fila
        int celda = Math.max(34, Math.min(64, (dw - 14) / 5)), porFila = Math.max(1, (dw - 14) / celda);
        List<PanelUi.Fila> filas = new ArrayList<>();
        List<FotoInfo> todas = ModeracionCliente.FOTOS;
        for (int i = 0; i < todas.size(); i += porFila) {
            List<FotoInfo> trozo = todas.subList(i, Math.min(todas.size(), i + porFila));
            filas.add(new PanelUi.Fila("f" + i, Component.literal(trozo.size() + ""), (g, fx, fy, fw, fh, mx, my, encima) -> {
                for (int k = 0; k < trozo.size(); k++) {
                    FotoInfo f = trozo.get(k);
                    int cx = fx + 1 + k * celda;
                    if (f.id().equals(fila)) g.fill(cx - 1, fy - 1, cx + celda - 1, fy + celda - 1, 0xFFFFFFFF);
                    FotosCliente.Imagen im = FotosCliente.imagen(f.id(), FotosCliente.Forma.CUADRADO);
                    if (im != null) im.llenar(g, cx, fy, celda - 2, celda - 2);
                    else g.fill(cx, fy, cx + celda - 2, fy + celda - 2, 0xFF000000);
                    // un vídeo: lo que dura, abajo a la izquierda (con la letra del juego, con sombra)
                    if (f.video()) PanelUi.texto(g, "▶" + VideosCliente.tiempo(f.duracion()), cx + 2, fy + celda - 12, celda - 4, PanelUi.BLANCO);
                }
            }, (mx, my, fx, fy, fw) -> {
                int k = (int) ((mx - fx - 1) / celda);
                if (k < 0 || k >= trozo.size()) return;
                String id = trozo.get(k).id();
                if (id.equals(fila)) verFoto(id);
                else {
                    fila = id;
                    rehacer();
                }
            }));
        }
        if (ModeracionCliente.fotosMas && !todas.isEmpty()) {
            long antesDe = todas.get(todas.size() - 1).n();
            filas.add(filaMas(() -> pedirFotos(antesDe)));
        }
        lista = anadir(new PanelUi.Lista(dx, dy, dw, dh, celda + 2));
        lista.poner(filas, null);
        lista.seguir(antes);
    }

    private void iniciarPublicaciones(int dx, int dy, int dw, int dh, PanelUi.Lista antes) {
        Object elegida = fila;
        ModeracionCliente.Publicacion p = null;
        for (ModeracionCliente.Publicacion x : ModeracionCliente.PUBLICACIONES)
            if (Objects.equals(x.n(), elegida)) p = x;
        ModeracionCliente.Publicacion laElegida = p;
        Button[] bs = pieConMotivo(new Component[]{Component.translatable("panel.nova3.moviles.ver"), Component.translatable("panel.nova3.moviles.borrar")},
                new Button.OnPress[]{b -> verFoto(laElegida.foto()), b -> {
                    String m = motivo();
                    ModeracionCliente.accion(seccion, "borrar_publicacion", x -> {
                        x.writeVarLong(laElegida.n());
                        x.writeUtf(m);
                    });
                    if (!m.isEmpty()) vaciar("motivo");
                }});
        bs[0].active = bs[1].active = p != null;
        if (!elegido.equals(ModeracionCliente.publicacionesDe)) return;
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (ModeracionCliente.Publicacion x : ModeracionCliente.PUBLICACIONES) {
            String pie = x.pie().isEmpty() ? I18n.get("panel.nova3.moviles.sin_pie") : x.pie();
            String datos = I18n.get("panel.nova3.moviles.megusta", x.megusta(), x.comentarios());
            filas.add(new PanelUi.Fila(x.n(), Component.literal(pie), (g, fx, fy, fw, fh, mx, my, encima) -> {
                FotosCliente.Imagen im = FotosCliente.imagen(x.foto(), FotosCliente.Forma.CUADRADO);
                if (im != null) im.llenar(g, fx + 1, fy + 1, 18, 18);
                dosRenglones(g, fx + 20, fy, fw - 20, datos, cuando(x.cuando()), pie, x.pie().isEmpty() ? PanelUi.GRIS : PanelUi.BLANCO);
            }, (mx, my, fx, fy, fw) -> {
                fila = x.n();
                rehacer();
            }));
        }
        if (ModeracionCliente.publicacionesMas && !ModeracionCliente.PUBLICACIONES.isEmpty()) {
            long antesDe = ModeracionCliente.PUBLICACIONES.get(ModeracionCliente.PUBLICACIONES.size() - 1).n();
            filas.add(filaMas(() -> pedirPublicaciones(antesDe)));
        }
        lista(dx, dy, dw, dh, 22, filas, antes);
    }

    private void iniciarComentarios(int dx, int dy, int dw, int dh, PanelUi.Lista antes) {
        ModeracionCliente.Comentario c = null;
        for (ModeracionCliente.Comentario x : ModeracionCliente.COMENTARIOS)
            if (Objects.equals(x.publicacion() + "/" + x.n(), fila)) c = x;
        ModeracionCliente.Comentario elElegido = c;
        Button[] bs = pieConMotivo(new Component[]{Component.translatable("panel.nova3.moviles.borrar")}, new Button.OnPress[]{b -> {
            String m = motivo();
            ModeracionCliente.accion(seccion, "borrar_comentario", x -> {
                x.writeVarLong(elElegido.publicacion());
                x.writeVarLong(elElegido.n());
                x.writeUtf(m);
            });
            if (!m.isEmpty()) vaciar("motivo");
        }});
        bs[0].active = c != null;
        if (!elegido.equals(ModeracionCliente.comentariosDe)) return;
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (ModeracionCliente.Comentario x : ModeracionCliente.COMENTARIOS) {
            String donde = I18n.get("panel.nova3.moviles.en_publicacion", x.publicacion());
            filas.add(new PanelUi.Fila(x.publicacion() + "/" + x.n(), Component.literal(x.texto()), (g, fx, fy, fw, fh, mx, my, encima) ->
                    dosRenglones(g, fx, fy, fw, donde, cuando(x.cuando()), "«" + x.texto() + "»", PanelUi.BLANCO), (mx, my, fx, fy, fw) -> {
                fila = x.publicacion() + "/" + x.n();
                rehacer();
            }));
        }
        if (ModeracionCliente.COMENTARIOS.size() < ModeracionCliente.comentariosTotal) {
            int desde = ModeracionCliente.COMENTARIOS.size();
            filas.add(filaMas(() -> pedirComentarios(desde)));
        }
        lista(dx, dy, dw, dh, 22, filas, antes);
    }

    private void iniciarMovil(int dx, int dy, int dw) {
        ModeracionCliente.Estado e = estado();
        boolean sinMovil = e != null && e.sinMovilHasta() != 0;
        String no = porQueNo(e, sinMovil, sinMovil && e.sinMovilPorOp(), true);
        int mitad = (dw - HUECO) / 2, fila = dy + 12;
        List<Integer> valores = new ArrayList<>();
        for (int i = 0; i < Moderacion.DURACIONES.length; i++) valores.add(i);
        CycleButton<Integer> dur = anadir(CycleButton.<Integer>builder(VistaModeracion::duracion).withValues(valores).withInitialValue(duracion)
                .displayOnlyValue().create(dx, fila, mitad, BOTON, Component.translatable("panel.nova3.moderar.duracion"), (b, v) -> duracion = v));
        dur.active = e != null;
        explicar(dur, sinMovil ? "panel.nova3.moviles.porque.ya_sin_movil" : no);
        Button quitar = boton(dx + mitad + HUECO, fila, dw - mitad - HUECO,
                Component.translatable(sinMovil ? "panel.nova3.moviles.devolver" : "panel.nova3.moviles.quitar_movil"),
                "panel.nova3.moviles.quitar_movil.ayuda", b -> ModeracionCliente.accion(seccion, "quitar_movil", x -> {
                    x.writeUUID(elegido);
                    x.writeVarInt(sinMovil ? -1 : duracion);
                }));
        quitar.active = e != null;
        explicar(quitar, no);
    }

    /**
     * Su historial de llamadas: arriba si la hizo, la recibió o la perdió (y si era videollamada) y cuándo; abajo con
     * quién (o qué grupo) y cuánto duró. Nada más: lo que se dijo o se vio no se guarda.
     */
    private void iniciarLlamadas(int dx, int dy, int dw, int dh, PanelUi.Lista antes) {
        if (!elegido.equals(ModeracionCliente.llamadasDe)) return;
        List<PanelUi.Fila> filas = new ArrayList<>();
        int i = 0;
        for (ModeracionCliente.LlamadaDe l : ModeracionCliente.LLAMADAS) {
            String tipo = I18n.get(l.tipo() == Llamadas.PERDIDA ? "panel.nova3.moviles.llamada.perdida"
                    : l.tipo() == Llamadas.HECHA ? "panel.nova3.moviles.llamada.hecha" : "panel.nova3.moviles.llamada.recibida");
            String arriba = l.video() ? I18n.get("panel.nova3.moviles.llamada.video", tipo) : tipo;
            String quien = l.grupo() ? I18n.get("panel.nova3.moviles.llamada.grupo", l.nombre()) : l.nombre();
            String abajo = l.ms() > 0 ? quien + " · " + Llamadas.duracion(l.ms()) : quien;
            filas.add(new PanelUi.Fila("l" + i++, Component.literal(abajo), (g, fx, fy, fw, fh, mx, my, encima) ->
                    dosRenglones(g, fx, fy, fw, arriba, cuando(l.cuando()), abajo, l.tipo() == Llamadas.PERDIDA ? PanelUi.ROJO : PanelUi.BLANCO), null));
        }
        if (ModeracionCliente.LLAMADAS.size() < ModeracionCliente.llamadasTotal) {
            int desde = ModeracionCliente.LLAMADAS.size();
            filas.add(filaMas(() -> pedirLlamadas(desde)));
        }
        lista(dx, dy, dw, dh, 22, filas, antes);
    }

    private void iniciarLecturas(int dx, int dy, int dw, int dh, PanelUi.Lista antes) {
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (ModeracionCliente.Linea l : ModeracionCliente.LECTURAS) {
            String arriba = l.autor() + " → " + l.objetivo();
            filas.add(new PanelUi.Fila(l.n(), Component.literal(que(l)), (g, fx, fy, fw, fh, mx, my, encima) ->
                    dosRenglones(g, fx, fy, fw, arriba, cuando(l.cuando()), que(l), PanelUi.BLANCO), null));
        }
        if (ModeracionCliente.lecturasMas && !ModeracionCliente.LECTURAS.isEmpty()) {
            long antesDe = ModeracionCliente.LECTURAS.get(ModeracionCliente.LECTURAS.size() - 1).n();
            filas.add(filaMas(() -> pedirLecturas(antesDe)));
        }
        lista(dx, dy, dw, dh, 22, filas, antes);
    }

    // ------------------------------------------------------------------ dibujar

    /** Un vídeo en grande: la imagen, debajo la barra de lo que lleva y el tiempo; el botón de abajo dice qué hará. */
    private void dibujarVideo(GuiGraphics g, int dx, int dy, int dw, int dh) {
        Reproductor rep = reproductor();
        int abajo = 16;
        if (rep.roto() || FotosCliente.noHay(foto)) {
            PanelUi.centrado(g, I18n.get(FotosCliente.noHay(foto) ? "panel.nova3.moviles.foto_no_hay" : "panel.nova3.moviles.video_no"),
                    dx + dw / 2, dy + dh / 2 - 4, dw, PanelUi.APAGADO);
            if (play != null) play.active = false;
            return;
        }
        int[] donde = rep.dibujar(g, dx, dy, dw, dh - abajo, false);
        if (donde == null || !rep.listo())
            PanelUi.centrado(g, I18n.get("panel.nova3.moderar.cargando"), dx + dw / 2, dy + (dh - abajo) / 2 - 4, dw, PanelUi.APAGADO);
        int dur = rep.duracion() > 0 ? rep.duracion() : ModeracionCliente.duracion(foto);
        String t = VideosCliente.tiempo(rep.posicion()) + " / " + VideosCliente.tiempo(dur);
        int anchoT = PanelUi.letra().width(t), ancho = Math.min(182, dw - anchoT - 8);
        int bx = dx + (dw - ancho - anchoT - 8) / 2, by = dy + dh - abajo + 6;
        PanelUi.barra(g, bx, by + 2, ancho, dur <= 0 ? 0F : (float) rep.posicion() / dur, PanelUi.BARRA_BLANCA);
        PanelUi.texto(g, t, bx + ancho + 8, by, anchoT + 2, PanelUi.GRIS);
        if (play != null) {
            play.active = rep.listo();
            play.setMessage(Component.translatable(rep.reproduciendo() ? "panel.nova3.moviles.pausa" : "panel.nova3.moviles.reproducir"));
        }
    }

    @Override
    protected void dibujarDerecha(GuiGraphics g, int dx, int dy, int dw, int dh, int mx, int my) {
        if (foto != null && ModeracionCliente.esVideo(foto)) {
            dibujarVideo(g, dx, dy, dw, dh);
            return;
        }
        if (foto != null) {
            FotosCliente.Imagen im = FotosCliente.imagen(foto, FotosCliente.Forma.GRANDE);
            if (im == null) im = FotosCliente.imagen(foto, FotosCliente.Forma.CUADRADO);
            if (im != null) im.caber(g, dx, dy, dw, dh);
            else PanelUi.centrado(g, I18n.get(FotosCliente.noHay(foto) ? "panel.nova3.moviles.foto_no_hay" : "panel.nova3.moderar.cargando"),
                    dx + dw / 2, dy + dh / 2 - 4, dw, PanelUi.APAGADO);
            return;
        }
        String vacio = null;
        switch (modo) {
            case CHATS -> {
                if (chat >= 0) vacio = ModeracionCliente.mensajesChat != chat ? "panel.nova3.moderar.cargando"
                        : ModeracionCliente.MENSAJES.isEmpty() ? "panel.nova3.moviles.chat_vacio" : null;
                else vacio = !elegido.equals(ModeracionCliente.chatsDe) ? "panel.nova3.moderar.cargando"
                        : ModeracionCliente.CHATS.isEmpty() ? "panel.nova3.moviles.sin_chats" : null;
            }
            case BANCO -> {
                if (!elegido.equals(ModeracionCliente.bancoDe)) vacio = "panel.nova3.moderar.cargando";
                else {
                    String s = ModeracionCliente.bancoCerrado ? I18n.get("panel.nova3.moviles.banco_cerrado")
                            : I18n.get("panel.nova3.moviles.saldo", BancoUi.importe(ModeracionCliente.saldo));
                    PanelUi.texto(g, s, dx, dy + 6, (dw - HUECO) / 2, ModeracionCliente.bancoCerrado ? PanelUi.ROJO : PanelUi.DORADO);
                    if (ModeracionCliente.MOVIMIENTOS.isEmpty())
                        PanelUi.texto(g, I18n.get("panel.nova3.moviles.sin_movimientos"), dx, dy + CABEZA + 4, dw, PanelUi.GRIS);
                }
            }
            case FOTOS -> vacio = !elegido.equals(ModeracionCliente.fotosDe) ? "panel.nova3.moderar.cargando"
                    : ModeracionCliente.FOTOS.isEmpty() ? "panel.nova3.moviles.sin_fotos" : null;
            case PUBLICACIONES -> vacio = !elegido.equals(ModeracionCliente.publicacionesDe) ? "panel.nova3.moderar.cargando"
                    : ModeracionCliente.PUBLICACIONES.isEmpty() ? "panel.nova3.moviles.sin_publicaciones" : null;
            case COMENTARIOS -> vacio = !elegido.equals(ModeracionCliente.comentariosDe) ? "panel.nova3.moderar.cargando"
                    : ModeracionCliente.COMENTARIOS.isEmpty() ? "panel.nova3.moviles.sin_comentarios" : null;
            case LLAMADAS -> vacio = !elegido.equals(ModeracionCliente.llamadasDe) ? "panel.nova3.moderar.cargando"
                    : ModeracionCliente.LLAMADAS.isEmpty() ? "panel.nova3.moviles.sin_llamadas" : null;
            case MOVIL -> {
                ModeracionCliente.Estado e = estado();

                if (e == null) vacio = "panel.nova3.moderar.cargando";
                else {
                    boolean sin = e.sinMovilHasta() != 0;
                    PanelUi.texto(g, sin ? I18n.get("panel.nova3.moviles.sin_movil", queda(e.sinMovilHasta())) : I18n.get("panel.nova3.moviles.con_movil"),
                            dx, dy, dw, sin ? PanelUi.AMARILLO : PanelUi.VERDE);
                    String no = porQueNo(e, sin, sin && e.sinMovilPorOp(), true);
                    if (no != null) PanelUi.texto(g, I18n.get(no), dx, dy + 12 + BOTON + HUECO + 4, dw, PanelUi.GRIS);
                }
            }
            default -> vacio = ModeracionCliente.LECTURAS.isEmpty() ? "panel.nova3.moviles.sin_lecturas" : null;
        }
        if (vacio != null) PanelUi.texto(g, I18n.get(vacio), dx, dy + 4, dw, PanelUi.APAGADO);
    }
}
