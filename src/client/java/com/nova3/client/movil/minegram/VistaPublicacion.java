package com.nova3.client.movil.minegram;

import com.nova3.client.banco.BancoUi;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.fotos.VistaFoto;
import com.nova3.client.movil.ui.CampoTexto;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.minegram.Info;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Una publicación abierta: la tarjeta con el pie entero y, debajo, los comentarios (del más nuevo al más viejo, por
 * páginas al bajar) y la caja para comentar. Doble clic en la foto: me gusta; un clic: la foto a pantalla completa.
 * Si es mía, se puede borrar (con confirmación) desde la cabecera; los comentarios míos, o todos si la publicación es
 * mía, tienen su papelera.
 */
public class VistaPublicacion extends Vista {

    private static final int CAJA = 16, TEXTO_X = 22, ANCHO_TEXTO = W - TEXTO_X - 16;

    public final long n;
    private final Tarjetas tarjetas = new Tarjetas();
    private final Lista lista = new Lista();
    private final CampoTexto campo = new CampoTexto(MinegramCliente.maxComentario, I18n.get("movil.nova3.minegram.comentar_pista"));
    private final Map<Long, List<FormattedCharSequence>> lineas = new HashMap<>();
    private List<Info.Comentario> orden = List.of();
    private boolean confirmando, subir;

    public VistaPublicacion(long n) {
        this.n = n;
    }

    private Info.Publicacion pub() {
        return MinegramCliente.pub(n);
    }

    private boolean mia() {
        Info.Publicacion p = pub();
        return p != null && p.autor().equals(MinegramCliente.yo());
    }

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.minegram.publicacion");
    }

    @Override
    public int glifoCabecera() {
        return mia() ? Ui.G_PAPELERA : -1;
    }

    @Override
    public void clicCabecera() {
        confirmando = true;
    }

    @Override
    public void alAbrir() {
        MinegramCliente.pedirPublicacion(n);
        MinegramCliente.pedirComentarios(n, true);
    }

    /** Pone el foco en la caja de comentar (al abrirla desde el bocadillo). */
    public VistaPublicacion comentando() {
        campo.foco = true;
        return this;
    }

    @Override
    public void tic() {
        campo.tic();
        if (MinegramCliente.BORRADAS.contains(n)) {
            movil.atras();
            return;
        }
        // un clic en la foto que no ha tenido segundo: se abre a pantalla completa
        long espera = tarjetas.esperandoSegundo(n);
        Info.Publicacion p = pub();
        if (p != null && espera > Tarjetas.DOBLE_MS) {
            tarjetas.olvidarClic();
            movil.abrir(new VistaFoto(p.foto(), p.ancho(), p.alto(), p.cuando(), false, p.nombre(), p.duracion()));
            return;
        }
        MinegramCliente.Comentarios c = MinegramCliente.comentarios(n);
        if (c.recibida && c.hayMas && lista.alFinal() && !lista.alPrincipio()) MinegramCliente.pedirComentarios(n, false);
    }

    private static int yCaja() {
        return H - ABAJO - CAJA - 3;
    }

    private List<FormattedCharSequence> lineas(Info.Comentario c) {
        return lineas.computeIfAbsent(c.n(), x -> Ui.fuente().split(Component.literal(c.nombre()).withStyle(Style.EMPTY.withBold(true))
                .append(Component.literal(" " + c.texto()).withStyle(Style.EMPTY.withBold(false))), ANCHO_TEXTO));
    }

    private int altoComentario(Info.Comentario c) {
        return 4 + lineas(c).size() * 9 + 9;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        Info.Publicacion p = pub();
        int alto = yCaja() - 3 - ARRIBA;
        if (p == null) {
            Ui.miniCentrado(g, "...", W / 2, ARRIBA + 60, Ui.TEXTO2);
            return;
        }
        MinegramCliente.Comentarios c = MinegramCliente.comentarios(n);
        orden = new ArrayList<>(c.lista.values());
        int altoTarjeta = Tarjetas.alto(p, true);
        int total = altoTarjeta + 14;
        for (Info.Comentario x : orden) total += altoComentario(x);
        if (c.recibida && orden.isEmpty()) total += 24;
        if (c.hayMas) total += 12;
        lista.colocar(0, ARRIBA, W, alto, total);
        if (subir) {
            // acabo de comentar: el mío sale arriba de los comentarios, que se vea
            lista.irAlPrincipio();
            lista.mover(altoTarjeta - 20);
            subir = false;
        }
        boolean dentro = lista.dentro(mx, my) && !confirmando;
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            tarjetas.dibujar(g, p, y, true, mx, my, dentro);
            y += altoTarjeta;
            Ui.rect(g, 6, y + 2, W - 12, 1, Ui.LINEA);
            Ui.mini(g, I18n.get("movil.nova3.minegram.comentarios"), 6, y + 6, Ui.TEXTO2);
            y += 14;
            if (c.recibida && orden.isEmpty())
                Ui.centrado(g, I18n.get("movil.nova3.minegram.sin_comentarios"), W / 2, y + 6, Ui.TEXTO2);
            for (Info.Comentario x : orden) {
                int h = altoComentario(x);
                if (y + h >= ARRIBA && y <= ARRIBA + alto) comentario(g, x, y, dentro, mx, my);
                y += h;
            }
            if (c.hayMas) Ui.miniCentrado(g, "...", W / 2, y + 3, Ui.TEXTO2);
        });

        Ui.rect(g, 0, yCaja() - 3, W, 1, Ui.LINEA);
        campo.dibujar(g, 4, yCaja(), W - 8 - 20, CAJA);
        boolean vacio = campo.texto().isBlank();
        Ui.boton(g, W - 13, yCaja() + CAJA / 2, 8, vacio ? Ui.LINEA : MinegramUi.ROSA, Ui.G_ENVIAR, vacio ? Ui.TEXTO2 : Ui.BLANCO);
        if (confirmando) confirmacion(g, mx, my);
    }

    private void comentario(GuiGraphics g, Info.Comentario c, int y, boolean dentro, int mx, int my) {
        MinegramUi.avatar(g, c.nombre(), 12, y + 8, 6);
        int ty = y + 4;
        for (FormattedCharSequence l : lineas(c)) {
            g.drawString(Ui.fuente(), l, TEXTO_X, ty, Ui.TEXTO, false);
            ty += 9;
        }
        Ui.mini(g, MinegramUi.hace(c.cuando()), TEXTO_X, ty + 1, Ui.TEXTO2);
        if (c.puedoBorrar()) {
            boolean encima = dentro && Ui.dentro(mx, my, W - 14, y + 2, 12, 12);
            Ui.glifo(g, Ui.G_PAPELERA, W - 12, y + 4, encima ? MinegramUi.ROSA : 0xFF4A5562);
        }
    }

    private static final int CARTA_Y = 70, CARTA_H = 76, B_Y = CARTA_Y + CARTA_H - 22, B_W = 52, B_NO = 11, B_SI = W - 11 - B_W;

    private void confirmacion(GuiGraphics g, int mx, int my) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 100);
        Ui.rect(g, 0, 0, W, H, 0xB0000000);
        Ui.redondo(g, 5, CARTA_Y, W - 10, CARTA_H, 7, Ui.TARJETA);
        Ui.centrado(g, I18n.get("movil.nova3.minegram.borrar_pregunta"), W / 2, CARTA_Y + 9, Ui.TEXTO);
        Gente.parrafo(g, Component.translatable("movil.nova3.minegram.borrar_aviso"), W / 2, CARTA_Y + 23, W - 24, Ui.TEXTO2);
        boolean enNo = Ui.dentro(mx, my, B_NO, B_Y, B_W, 16), enSi = Ui.dentro(mx, my, B_SI, B_Y, B_W, 16);
        BancoUi.boton(g, B_NO, B_Y, B_W, 16, I18n.get("movil.nova3.fotos.cancelar"), enNo ? 0xFF34404C : Ui.LINEA, Ui.TEXTO);
        BancoUi.boton(g, B_SI, B_Y, B_W, 16, I18n.get("movil.nova3.fotos.borrar"), enSi ? BancoUi.aclarar(Ui.ROJO) : Ui.ROJO, Ui.BLANCO);
        g.pose().popPose();
    }

    private void enviar() {
        String t = campo.texto().strip();
        if (t.isEmpty()) return;
        MinegramCliente.comentar(n, t);
        campo.poner("");
        subir = true;
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (confirmando) {
            if (Ui.dentro(mx, my, B_NO, B_Y, B_W, 16)) {
                Ui.clic();
                confirmando = false;
            } else if (Ui.dentro(mx, my, B_SI, B_Y, B_W, 16)) {
                Ui.clic();
                confirmando = false;
                MinegramCliente.borrar(n);
            }
            return true;
        }
        Info.Publicacion p = pub();
        if (p == null) return false;
        if (lista.dentro(mx, my)) {
            int y = lista.origenY();
            switch (Tarjetas.parte(p, y, true, mx, my)) {
                case AUTOR -> {
                    Ui.clic();
                    movil.abrir(new VistaPerfil(p.autor(), p.nombre()));
                    return true;
                }
                case FOTO -> {
                    tarjetas.clicFoto(p);
                    return true;
                }
                case CORAZON -> {
                    tarjetas.corazon(p);
                    return true;
                }
                case COMENTAR -> {
                    Ui.clic();
                    campo.foco = true;
                    return true;
                }
                default -> {
                }
            }
            y += Tarjetas.alto(p, true) + 14;
            for (Info.Comentario c : orden) {
                int h = altoComentario(c);
                if (my >= y && my < y + h) {
                    if (c.puedoBorrar() && Ui.dentro(mx, my, W - 14, y + 2, 12, 12)) {
                        Ui.clic();
                        MinegramCliente.borrarComentario(n, c.n());
                    } else if (mx < TEXTO_X) {
                        Ui.clic();
                        movil.abrir(new VistaPerfil(c.autor(), c.nombre()));
                    }
                    return true;
                }
                y += h;
            }
            campo.foco = false;
            return true;
        }
        if (Ui.enCirculo(mx, my, W - 13, yCaja() + CAJA / 2, 9)) {
            Ui.clic();
            enviar();
            campo.foco = true;
            return true;
        }
        if (Ui.dentro(mx, my, 0, yCaja() - 2, W - 22, CAJA + 4)) {
            campo.foco = true;
            return true;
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

    @Override
    public boolean tecla(int codigo, int escaneo, int modificadores) {
        if (!campo.foco) return false;
        if (codigo == GLFW.GLFW_KEY_ENTER || codigo == GLFW.GLFW_KEY_KP_ENTER) {
            enviar();
            return true;
        }
        return campo.tecla(codigo);
    }

    @Override
    public boolean letra(char letra, int modificadores) {
        return campo.letra(letra);
    }

    @Override
    public boolean escribiendo() {
        return campo.foco;
    }

    /** Si está preguntando si se borra (para la prueba). */
    public boolean confirmando() {
        return confirmando;
    }
}
