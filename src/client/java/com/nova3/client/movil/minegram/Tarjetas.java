package com.nova3.client.movil.minegram;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.fotos.FotosCliente;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.minegram.Info;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cómo se dibuja una publicación: quién (con su avatar), la foto a todo lo ancho, el corazón y el bocadillo, cuántos
 * me gusta, el pie y cuántos comentarios. En el inicio el pie va cortado a dos líneas; abierta, entero. Cada vista
 * tiene las suyas (las animaciones de los corazones y el doble clic son de esa vista).
 */
public final class Tarjetas {

    private static final int W = Vista.W, CABEZA = 20, ACCIONES = 16, LINEA = 9, MARGEN = 6, ANCHO_TEXTO = W - 2 * MARGEN;
    /** Lo que se mide entre los dos clics de un doble clic. */
    public static final long DOBLE_MS = 320L;

    /** Lo que se ha tocado de una publicación. */
    public enum Parte { NADA, AUTOR, FOTO, CORAZON, COMENTAR, TEXTO }

    /** Las líneas del pie de cada publicación (el nombre en negrita delante), ya partidas. */
    private static final Map<Long, List<FormattedCharSequence>> LINEAS = new LinkedHashMap<>(32, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, List<FormattedCharSequence>> e) {
            return size() > 200;
        }
    };

    private final Map<Long, Long> grandes = new HashMap<>(), saltos = new HashMap<>();
    private long ultimoN = -1, ultimoClic;

    /**
     * Lo que mide la foto de una publicación a todo lo ancho (ni muy alta ni muy baja: se recorta). En el inicio, como
     * mucho lo justo para que debajo se vean el corazón y los me gusta; abierta, algo más.
     */
    public static int altoFoto(Info.Publicacion p, boolean entera) {
        int h = p.ancho() <= 0 || p.alto() <= 0 ? W : Math.round(W * p.alto() / (float) p.ancho());
        return Math.max(88, Math.min(entera ? 150 : 106, h));
    }

    private static List<FormattedCharSequence> lineas(Info.Publicacion p) {
        if (p.pie().isEmpty()) return List.of();
        return LINEAS.computeIfAbsent(p.n(), n -> Ui.fuente().split(Component.literal(p.nombre()).withStyle(Style.EMPTY.withBold(true))
                .append(Component.literal(" " + p.pie()).withStyle(Style.EMPTY.withBold(false))), ANCHO_TEXTO));
    }

    private static int lineasVisibles(Info.Publicacion p, boolean entera) {
        int n = lineas(p).size();
        return entera ? n : Math.min(n, 2);
    }

    private static boolean cortado(Info.Publicacion p, boolean entera) {
        return !entera && lineas(p).size() > 2;
    }

    /** Lo que mide entera la tarjeta de una publicación. */
    public static int alto(Info.Publicacion p, boolean entera) {
        int h = CABEZA + altoFoto(p, entera) + ACCIONES;
        if (p.megusta() > 0) h += 11;
        h += lineasVisibles(p, entera) * LINEA + (cortado(p, entera) ? LINEA : 0);
        if (!entera && p.comentarios() > 0) h += 11;
        return h + (entera ? 4 : 10);
    }

    private float segundos(Map<Long, Long> m, long n) {
        Long t = m.get(n);
        if (t == null) return -1;
        float s = (Util.getMillis() - t) / 1000F;
        if (s > 1.5F) m.remove(n);
        return s;
    }

    /** Dibuja la tarjeta con su esquina de arriba en {@code y}. */
    public void dibujar(GuiGraphics g, Info.Publicacion p, int y, boolean entera, int mx, int my, boolean raton) {
        // cabeza: avatar, nombre y cuánto hace
        MinegramUi.avatar(g, p.nombre(), 12, y + CABEZA / 2, 7);
        String hace = MinegramUi.hace(p.cuando());
        int anchoHace = Ui.anchoMini(hace);
        boolean enAutor = raton && Ui.dentro(mx, my, 0, y, W - anchoHace - 10, CABEZA);
        Ui.texto(g, Ui.cortar(p.nombre(), W - 24 - anchoHace - 10), 23, y + 6, enAutor ? Ui.BLANCO : Ui.TEXTO);
        Ui.mini(g, hace, W - MARGEN - anchoHace, y + 8, Ui.TEXTO2);
        // la foto
        int fy = y + CABEZA, fh = altoFoto(p, entera);
        FotosCliente.Imagen im = null;
        int[] video = null;
        // un vídeo, abierto, se reproduce en bucle; en la lista, su miniatura con la duración
        if (p.video() && entera && !FotosCliente.noHay(p.foto()))
            video = com.nova3.client.movil.fotos.VideosCliente.reproductor("pub:" + p.n(), p.foto(), true).dibujar(g, 0, fy, W, fh, true);
        if (video == null) im = FotosCliente.imagen(p.foto(), FotosCliente.Forma.PUBLICACION);
        if (video != null) {
            // ya está
        } else if (im != null) im.llenar(g, 0, fy, W, fh);
        else {
            Ui.rect(g, 0, fy, W, fh, 0xFF141A20);
            if (FotosCliente.noHay(p.foto())) Ui.centrado(g, I18n.get("movil.nova3.minegram.ya_no_esta"), W / 2, fy + fh / 2 - 4, Ui.TEXTO2);
            else Ui.glifo(g, MinegramUi.G_FOTO, W / 2 - 4, fy + fh / 2 - 4, 0xFF2C3641);
        }
        if (p.video() && video == null && im != null) com.nova3.client.movil.fotos.VideosCliente.insignia(g, 0, fy, W, fh, p.duracion());
        MinegramUi.corazonAnimado(g, W / 2F, fy + fh / 2F, segundos(grandes, p.n()));
        // el corazón y el bocadillo
        int ay = fy + fh + 4;
        MinegramUi.corazonPequeno(g, MARGEN, ay, p.meGusta(), segundos(saltos, p.n()));
        Ui.glifo(g, MinegramUi.G_COMENTAR, MARGEN + 15, ay, Ui.TEXTO);
        if (p.comentarios() > 0 && entera) Ui.mini(g, MinegramUi.numero(p.comentarios()), MARGEN + 27, ay + 2, Ui.TEXTO2);
        int ty = fy + fh + ACCIONES;
        if (p.megusta() > 0) {
            String t = p.megusta() == 1 ? I18n.get("movil.nova3.minegram.un_megusta") : I18n.get("movil.nova3.minegram.megustas", MinegramUi.numero(p.megusta()));
            Ui.texto(g, Ui.cortar(t, ANCHO_TEXTO), MARGEN, ty, Ui.TEXTO);
            ty += 11;
        }
        List<FormattedCharSequence> ls = lineas(p);
        int n = lineasVisibles(p, entera);
        for (int i = 0; i < n; i++) {
            g.drawString(Ui.fuente(), ls.get(i), MARGEN, ty, Ui.TEXTO, false);
            ty += LINEA;
        }
        if (cortado(p, entera)) {
            Ui.texto(g, I18n.get("movil.nova3.minegram.mas"), MARGEN, ty, Ui.TEXTO2);
            ty += LINEA;
        }
        if (!entera && p.comentarios() > 0) {
            String t = p.comentarios() == 1 ? I18n.get("movil.nova3.minegram.ver_comentario")
                    : I18n.get("movil.nova3.minegram.ver_comentarios", MinegramUi.numero(p.comentarios()));
            Ui.texto(g, Ui.cortar(t, ANCHO_TEXTO), MARGEN, ty + 2, Ui.TEXTO2);
        }
    }

    /** Qué parte de la tarjeta (dibujada en {@code y}) hay en ese punto. */
    public static Parte parte(Info.Publicacion p, int y, boolean entera, double mx, double my) {
        if (my < y || my >= y + alto(p, entera)) return Parte.NADA;
        int fy = y + CABEZA, fh = altoFoto(p, entera);
        if (my < fy) return Parte.AUTOR;
        if (my < fy + fh) return Parte.FOTO;
        if (my < fy + fh + ACCIONES) {
            if (mx < MARGEN + 12) return Parte.CORAZON;
            if (mx < MARGEN + 28) return Parte.COMENTAR;
            return Parte.NADA;
        }
        return Parte.TEXTO;
    }

    /** Da o quita el me gusta con el botón del corazón (con su saltito). */
    public void corazon(Info.Publicacion p) {
        Ui.clic();
        if (!p.meGusta()) saltos.put(p.n(), Util.getMillis());
        MinegramCliente.meGusta(p.n(), !p.meGusta());
    }

    /**
     * Un clic en la foto. Si es el segundo de un doble clic, me gusta (si no lo tenía: el doble clic nunca lo quita)
     * con el corazón grande. @return si ha sido doble clic
     */
    public boolean clicFoto(Info.Publicacion p) {
        long ahora = Util.getMillis();
        if (ultimoN == p.n() && ahora - ultimoClic < DOBLE_MS) {
            ultimoN = -1;
            grandes.put(p.n(), ahora);
            if (!p.meGusta()) {
                saltos.put(p.n(), ahora);
                MinegramCliente.meGusta(p.n(), true);
            }
            return true;
        }
        ultimoN = p.n();
        ultimoClic = ahora;
        return false;
    }

    /** Si hay un primer clic en esa foto esperando al segundo (y cuánto lleva). */
    public long esperandoSegundo(long n) {
        return ultimoN == n ? Util.getMillis() - ultimoClic : -1;
    }

    /** Ya no se espera el segundo clic. */
    public void olvidarClic() {
        ultimoN = -1;
    }
}
