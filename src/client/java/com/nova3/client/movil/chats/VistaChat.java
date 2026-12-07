package com.nova3.client.movil.chats;

import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.fotos.FotosCliente;
import com.nova3.client.movil.fotos.VistaFoto;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.CampoTexto;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.chats.Mensaje;
import com.nova3.movil.chats.Resumen;
import com.nova3.movil.fotos.Fotos;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Un chat abierto: los mensajes en burbujas (los míos a la derecha), la caja para escribir e Intro para enviar. Al
 * abrirlo se pide la última página de mensajes; las anteriores, tocando «Mensajes anteriores» arriba del todo.
 */
public class VistaChat extends Vista {

    private static final int ANCHO_TEXTO = 92, HUECO = 4, ALTO_ANTERIORES = 16, CAJA = 16;
    private static final int MIA = 0xFF1F5E43, AJENA = 0xFF222C36, HORA_MIA = 0xFF9AD9BC;
    /** Lo que mide una foto dentro de su burbuja (de ancho, y de alto como mucho), y el glifo de foto. */
    private static final int FOTO_ANCHO = 90, FOTO_ALTO = 112, G_FOTO = 17;

    /** Un mensaje ya partido en líneas y medido, para no rehacerlo en cada fotograma. */
    private static final class Burbuja {
        final Mensaje m;
        final boolean mia, conNombre;
        final List<FormattedCharSequence> lineas;
        final String hora;
        /** La foto que lleva (su id), o null; y lo que mide dentro de la burbuja. */
        final String foto;
        final int fotoW, fotoH;
        /** Si la foto es un vídeo, lo que dura (ms). */
        final int duracion;
        final int ancho, alto;
        /** Dónde se dibujó por última vez (para saber qué se toca). */
        int x, y = -10000;

        Burbuja(Mensaje m, boolean grupo) {
            this.m = m;
            mia = m.autor().equals(ChatsCliente.yo());
            conNombre = grupo && !mia;
            foto = m.tipoAdjunto().equals(Fotos.TIPO) ? m.adjunto().getString("id") : null;
            duracion = foto == null ? 0 : Math.max(0, m.adjunto().getInt("duracion"));
            if (foto != null) {
                // la foto ocupa lo ancho de la burbuja; de alto, lo que le toque, sin pasarse
                int fw = m.adjunto().getInt("ancho"), fh = m.adjunto().getInt("alto");
                fotoW = FOTO_ANCHO;
                fotoH = fw <= 0 || fh <= 0 ? FOTO_ANCHO : Math.max(44, Math.min(FOTO_ALTO, Math.round(FOTO_ANCHO * fh / (float) fw)));
            } else {
                fotoW = 0;
                fotoH = 0;
            }
            lineas = foto != null && m.texto().isEmpty() ? List.of() : Ui.fuente().split(Component.literal(m.texto()), ANCHO_TEXTO);
            hora = Gente.hora(m.cuando());
            int w = Ui.anchoMini(hora);
            for (FormattedCharSequence l : lineas) w = Math.max(w, Ui.fuente().width(l));
            if (conNombre) w = Math.max(w, Math.min(ANCHO_TEXTO, Ui.ancho(m.nombre())));
            if (foto != null) {
                ancho = fotoW + 6;
                alto = 3 + (conNombre ? 11 : 0) + fotoH + 2 + lineas.size() * 9 + 9;
            } else {
                ancho = w + 10;
                alto = 4 + (conNombre ? 10 : 0) + lineas.size() * 9 + 9;
            }
        }

        boolean tocaFoto(double mx, double my) {
            if (foto == null) return false;
            int fy = y + 3 + (conNombre ? 11 : 0);
            return Ui.dentro(mx, my, x + 3, fy, fotoW, fotoH);
        }

        void dibujar(GuiGraphics g, int y) {
            int x = mia ? W - 5 - ancho : 5;
            this.x = x;
            this.y = y;
            Ui.redondo(g, x, y, ancho, alto, 5, mia ? MIA : AJENA);
            int ty = y + (foto != null ? 3 : 4);
            if (conNombre) {
                Ui.texto(g, Ui.cortar(m.nombre(), foto != null ? fotoW - 2 : ANCHO_TEXTO), x + (foto != null ? 4 : 5), ty + (foto != null ? 1 : 0), Gente.color(m.nombre()));
                ty += foto != null ? 11 : 10;
            }
            if (foto != null) {
                FotosCliente.Imagen im = FotosCliente.imagen(foto, FotosCliente.Forma.MINI);
                if (im != null) {
                    im.llenar(g, x + 3, ty, fotoW, fotoH);
                    if (duracion > 0) com.nova3.client.movil.fotos.VideosCliente.insignia(g, x + 3, ty, fotoW, fotoH, duracion);
                } else {
                    Ui.rect(g, x + 3, ty, fotoW, fotoH, 0xFF151B21);
                    if (FotosCliente.noHay(foto)) Ui.centrado(g, I18n.get("movil.nova3.fotos.borrada"), x + 3 + fotoW / 2, ty + fotoH / 2 - 4, Ui.TEXTO2);
                    else Ui.glifo(g, G_FOTO, x + 3 + fotoW / 2 - 4, ty + fotoH / 2 - 4, 0xFF3A4652);
                }
                ty += fotoH + 2;
            }
            for (FormattedCharSequence l : lineas) {
                g.drawString(Ui.fuente(), l, x + 5, ty, Ui.TEXTO, false);
                ty += 9;
            }
            Ui.mini(g, hora, x + ancho - 5 - Ui.anchoMini(hora), ty + 1, mia ? HORA_MIA : Ui.TEXTO2);
        }
    }

    /**
     * Dónde están las fotos (y vídeos) de las burbujas que se ven enteras ahora mismo, en coordenadas de la vista
     * ({@code {x, y, w, h}}): para que la prueba en el juego mire que no salen lisas.
     */
    public List<int[]> zonasFotos() {
        List<int[]> zonas = new ArrayList<>();
        int abajo = yCaja() - 3;
        for (Burbuja b : burbujas.values()) {
            if (b.foto == null || b.y == -10000) continue;
            int fy = b.y + 3 + (b.conNombre ? 11 : 0);
            if (fy >= ARRIBA && fy + b.fotoH <= abajo) zonas.add(new int[]{b.x + 3, fy, b.fotoW, b.fotoH});
        }
        return zonas;
    }

    /** El número del chat que se está viendo. */
    public final int chat;

    private final Lista lista = new Lista();
    private final CampoTexto campo = new CampoTexto(ChatsCliente.maxLargo, I18n.get("movil.nova3.chats.mensaje"));
    private final Map<Long, Burbuja> burbujas = new HashMap<>();
    /** Cómo estaba el contenido en el fotograma anterior, para no perder el sitio cuando llegan mensajes. */
    private long primeroVisto = -1;
    private int altoVisto, vistos;
    /** Se han pedido los mensajes anteriores y aún no han llegado. */
    private boolean pidiendo;
    /** Acabo de enviar: cuando llegue mi mensaje, la lista baja hasta él. */
    private boolean bajar;
    private int esperaLeido, esperaPagina;

    public VistaChat(int chat) {
        this.chat = chat;
    }

    private Resumen resumen() {
        return ChatsCliente.CHATS.get(chat);
    }

    @Override
    public Component titulo() {
        Resumen r = resumen();
        return Component.literal(r == null ? "" : r.nombre());
    }

    /**
     * Un botón que otra app pone en la cabecera de los chats entre dos (el mapa: compartir la ubicación con esa
     * persona). Así esa app no toca esta vista.
     *
     * @param glifo   el glifo del botón ({@code Ui.G_*})
     * @param visible si sale en ese chat
     * @param alTocar qué hace al tocarlo
     */
    public record BotonCabecera(int glifo, java.util.function.Predicate<Resumen> visible,
                                java.util.function.BiConsumer<com.nova3.client.movil.MovilScreen, Resumen> alTocar) {}

    /** Los botones que han puesto las apps para los chats entre dos, en el orden en que se registraron. */
    private static final java.util.List<BotonCabecera> BOTONES_PRIVADOS = new java.util.ArrayList<>();

    /**
     * Una app pone su botón en la cabecera de los chats entre dos. La cabecera tiene sitio para dos: salen los dos
     * primeros (en orden de registro) que digan que son visibles en ese chat.
     */
    public static void registrarBotonPrivado(BotonCabecera b) {
        BOTONES_PRIVADOS.add(b);
    }

    /** Los botones que han puesto las apps para los chats de grupo (al lado del de la gente del grupo). */
    private static final java.util.List<BotonCabecera> BOTONES_GRUPO = new java.util.ArrayList<>();

    /** Una app pone su botón en la cabecera de los chats de grupo, al lado del de su gente: sale el primero visible. */
    public static void registrarBotonGrupo(BotonCabecera b) {
        BOTONES_GRUPO.add(b);
    }

    /** El botón de las apps que sale en ese chat en el sitio {@code n} (0: el de la derecha; 1: el de al lado), o null. */
    private BotonCabecera boton(Resumen r, int n) {
        if (r == null) return null;
        // en un grupo, el de la derecha es siempre el de su gente
        if (r.grupo()) n--;
        if (n < 0) return null;
        for (BotonCabecera b : r.grupo() ? BOTONES_GRUPO : BOTONES_PRIVADOS)
            if (b.visible().test(r) && n-- == 0) return b;
        return null;
    }

    private BotonCabecera boton(Resumen r) {
        return boton(r, 0);
    }

    @Override
    public int glifoCabecera() {
        Resumen r = resumen();
        if (r != null && r.grupo()) return Ui.G_GRUPO;
        BotonCabecera b = boton(r);
        return b != null ? b.glifo() : -1;
    }

    @Override
    public int glifoCabecera2() {
        BotonCabecera b = boton(resumen(), 1);
        return b != null ? b.glifo() : -1;
    }

    @Override
    public void clicCabecera2() {
        Resumen r = resumen();
        BotonCabecera b = boton(r, 1);
        if (b != null) b.alTocar().accept(movil, r);
    }

    @Override
    public void clicCabecera() {
        Resumen r = resumen();
        if (r != null && r.grupo()) {
            movil.abrir(new VistaGrupo(chat));
            return;
        }
        BotonCabecera b = boton(r);
        if (b != null) b.alTocar().accept(movil, r);
    }

    @Override
    public void alAbrir() {
        campo.foco = true;
        ChatsCliente.pedirPagina(chat, Long.MAX_VALUE);
    }

    @Override
    public void tic() {
        campo.tic();
        Resumen r = resumen();
        if (r == null) {
            // ya no estoy en este chat (me han quitado o me he salido)
            movil.atras();
            return;
        }
        if (esperaLeido > 0) esperaLeido--;
        if (r.sinLeer() > 0 && esperaLeido == 0) {
            ChatsCliente.pedir("leido", chat);
            esperaLeido = 10;
        }
        if (pidiendo && --esperaPagina <= 0) pidiendo = false;
    }

    private static int yCaja() {
        return H - ABAJO - CAJA - 3;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        Resumen r = resumen();
        if (r == null) return;
        ChatsCliente.Conversacion conv = ChatsCliente.conversacion(chat);
        int alto = yCaja() - 3 - ARRIBA;

        List<Burbuja> bs = new ArrayList<>(conv.mensajes.size());
        int total = HUECO + (conv.hayMas ? ALTO_ANTERIORES : 0);
        for (Mensaje m : conv.mensajes.values()) {
            // un mensaje que ha cambiado (un admin ha borrado su foto) se vuelve a montar
            Burbuja b = burbujas.get(m.n());
            if (b == null || !b.m.equals(m)) {
                b = new Burbuja(m, r.grupo());
                burbujas.put(m.n(), b);
            }
            bs.add(b);
            total += b.alto + HUECO;
        }
        boolean estabaAlFinal = lista.alFinal();
        long primero = conv.mensajes.isEmpty() ? -1 : conv.mensajes.firstKey();
        lista.colocar(0, ARRIBA, W, alto, total);
        if (primeroVisto != -1 && primero != -1 && primero < primeroVisto) {
            // han llegado mensajes anteriores: lo que se estaba viendo se queda donde estaba
            lista.mover(total - altoVisto);
            pidiendo = false;
        } else if (bs.size() != vistos && (estabaAlFinal || bajar)) {
            lista.irAlFinal();
            bajar = false;
        }
        primeroVisto = primero;
        altoVisto = total;
        vistos = bs.size();

        if (bs.isEmpty() && conv.recibida)
            Gente.parrafo(g, Component.translatable("movil.nova3.chats.sin_mensajes"), W / 2, ARRIBA + 60, W - 24, Ui.TEXTO2);
        boolean encimaAnteriores = conv.hayMas && Ui.dentro(mx, my, W / 2 - 46, lista.origenY() + HUECO, 92, 12) && lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY() + HUECO;
            if (conv.hayMas) {
                Ui.redondo(g, W / 2 - 46, y, 92, 12, 6, encimaAnteriores ? 0xFF34404C : Ui.LINEA);
                Ui.miniCentrado(g, pidiendo ? "..." : I18n.get("movil.nova3.chats.anteriores"), W / 2, y + 4, Ui.TEXTO);
                y += ALTO_ANTERIORES;
            }
            for (Burbuja b : bs) {
                if (y + b.alto >= ARRIBA && y <= ARRIBA + alto) b.dibujar(g, y);
                else b.y = -10000;
                y += b.alto + HUECO;
            }
        });

        // abajo: la caja para escribir, o por qué no se puede
        Ui.rect(g, 0, yCaja() - 3, W, 1, Ui.LINEA);
        if (r.activo()) {
            campo.dibujar(g, 4, yCaja(), W - 8 - 20, CAJA);
            Ui.boton(g, W - 13, yCaja() + CAJA / 2, 8, campo.texto().isBlank() ? Ui.LINEA : Ui.ACENTO, Ui.G_ENVIAR,
                    campo.texto().isBlank() ? Ui.TEXTO2 : Ui.BLANCO);
        } else {
            Ui.redondo(g, 4, yCaja(), W - 8, CAJA, 6, Ui.TARJETA);
            Ui.centrado(g, Ui.cortar(I18n.get("movil.nova3.chats.sin_movil", r.nombre()), W - 18), W / 2, yCaja() + 4, Ui.TEXTO2);
        }
    }

    private void enviar() {
        String texto = campo.texto().trim();
        Resumen r = resumen();
        if (texto.isEmpty() || r == null || !r.activo()) return;
        MovilCliente.accion(Chats.APP.id(), "enviar", b -> {
            b.writeVarInt(chat);
            b.writeUtf(texto);
        });
        campo.poner("");
        bajar = true;
    }

    private void pedirAnteriores() {
        ChatsCliente.Conversacion conv = ChatsCliente.conversacion(chat);
        if (pidiendo || !conv.hayMas || conv.mensajes.isEmpty()) return;
        pidiendo = true;
        esperaPagina = 60;
        ChatsCliente.pedirPagina(chat, conv.mensajes.firstKey());
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        Resumen r = resumen();
        if (r == null) return false;
        if (lista.dentro(mx, my)) {
            for (Burbuja b : burbujas.values()) {
                if (!b.tocaFoto(mx, my) || !ChatsCliente.conversacion(chat).mensajes.containsKey(b.m.n())) continue;
                Ui.clic();
                int w = b.m.adjunto().getInt("ancho"), h = b.m.adjunto().getInt("alto");
                movil.abrir(new VistaFoto(b.foto, w, h, b.m.cuando(), false, b.mia ? I18n.get("movil.nova3.chats.tu") : b.m.nombre(), b.duracion));
                return true;
            }
            if (ChatsCliente.conversacion(chat).hayMas && Ui.dentro(mx, my, W / 2 - 46, lista.origenY() + HUECO, 92, 12)) {
                Ui.clic();
                pedirAnteriores();
            } else campo.foco = false;
            return true;
        }
        if (!r.activo()) return false;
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
        if (!escribiendo()) return false;
        if (codigo == GLFW.GLFW_KEY_ENTER || codigo == GLFW.GLFW_KEY_KP_ENTER) {
            enviar();
            return true;
        }
        return campo.tecla(codigo);
    }

    @Override
    public boolean letra(char letra, int modificadores) {
        return escribiendo() && campo.letra(letra);
    }

    @Override
    public boolean escribiendo() {
        Resumen r = resumen();
        return campo.foco && r != null && r.activo();
    }
}
