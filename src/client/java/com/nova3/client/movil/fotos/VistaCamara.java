package com.nova3.client.movil.fotos;

import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.fotos.Fotos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import org.lwjgl.glfw.GLFW;

/**
 * La app Cámara: arriba y abajo, franjas negras con los controles; en medio, el visor, que es un hueco por el que se
 * ve el mundo (no se copia nada). Se maneja como una mira: el ratón mueve la cabeza (sin puntero), clic izquierdo (o
 * Espacio) dispara, la rueda hace zoom, A/D (o las flechas) cambian el filtro, R pasa al selfie, G abre la galería y
 * el clic derecho (o Esc) sale. En el selfie la rueda acerca o aleja el móvil y P salta entre la mano y el palo (la
 * pastilla de arriba a la derecha dice cuál; sin palo selfie encima, P avisa de que hace falta). Mientras se mantiene Alt, el puntero queda suelto y los botones dibujados (disparar,
 * selfie, galería, flechas del filtro) se pueden pulsar con el ratón. El primer clic después de volver a la ventana
 * no dispara (es el que la devuelve al juego).
 */
public class VistaCamara extends Vista {

    /** El visor: 3:4 en vertical. */
    public static final int VISOR_Y = 12, VISOR_H = 176, BARRA_Y = VISOR_Y + VISOR_H;
    private static final int NEGRO = 0xFF000000, AYUDA_TICS = 20 * 6;
    private static final int OBTURADOR_X = W / 2, OBTURADOR_Y = BARRA_Y + 15, GIRAR_X = W - 24, MINI_X = 12;

    private int ayuda = AYUDA_TICS, cambioFiltro;

    @Override
    public int[] hueco() {
        return new int[]{0, VISOR_Y, W, VISOR_H};
    }

    /** Si la ventana acaba de recuperar el foco: el siguiente clic no dispara (es el que la devuelve al juego). */
    private boolean sinFoco, activaAntes = true;

    @Override
    public boolean mira() {
        return !Screen.hasAltDown();
    }

    @Override
    public void alAbrir() {
        ayuda = AYUDA_TICS;
        CamaraCliente.abrir();
    }

    @Override
    public void alCerrar() {
        CamaraCliente.restaurar();
    }

    @Override
    public void tic() {
        boolean activa = Minecraft.getInstance().isWindowActive();
        if (activa && !activaAntes) sinFoco = true;
        activaAntes = activa;
        if (ayuda > 0) ayuda--;
        if (cambioFiltro > 0) cambioFiltro--;
    }

    @Override
    public void mirar(double dx, double dy) {
        CamaraCliente.girar(dx, dy);
    }

    private void disparar() {
        if (CamaraCliente.video) {
            grabarOParar();
            return;
        }
        if (CamaraCliente.disparar(movil.enVentana(0, VISOR_Y, W, VISOR_H))) return;
        if (CamaraCliente.enUso()) CamaraCliente.avisar("movil.nova3.camara.espera", false);
    }

    /** En modo vídeo, el disparador empieza a grabar o para. */
    private void grabarOParar() {
        long ahora = net.minecraft.Util.getMillis();
        if (GrabadoraCliente.grabando()) {
            // una tecla mantenida se repite: lo que llega justo después de empezar no para
            if (ahora - GrabadoraCliente.pulsadoEn >= 300) GrabadoraCliente.parar();
            return;
        }
        if (GrabadoraCliente.empezar(movil.enVentana(0, VISOR_Y, W, VISOR_H))) {
            GrabadoraCliente.pulsadoEn = ahora;
            Ui.clic();
        } else if (CamaraCliente.enUso() && !(CamaraCliente.avisoTics > 0 && CamaraCliente.avisoMalo))
            CamaraCliente.avisar("movil.nova3.camara.espera", false);
    }

    /** Cambia entre foto y vídeo (no mientras se graba). */
    private void cambiarModo(boolean video) {
        if (GrabadoraCliente.grabando() || CamaraCliente.video == video) return;
        Ui.clic();
        CamaraCliente.video = video;
        ayuda = AYUDA_TICS;
    }

    /** Al soltar el disparador después de mantenerlo, se para de grabar. */
    @Override
    public boolean soltar(double mx, double my, int boton) {
        if (boton == GLFW.GLFW_MOUSE_BUTTON_LEFT && CamaraCliente.video && GrabadoraCliente.grabando()
                && net.minecraft.Util.getMillis() - GrabadoraCliente.pulsadoEn >= GrabadoraCliente.MS_MANTENER) {
            GrabadoraCliente.parar();
            return true;
        }
        return false;
    }

    @Override
    public boolean clicMira(int boton) {
        if (sinFoco) {
            sinFoco = false;
            return true;
        }
        if (boton == GLFW.GLFW_MOUSE_BUTTON_LEFT) disparar();
        return true;
    }

    /** Con el puntero suelto (Alt): los botones dibujados. */
    @Override
    public boolean clic(double mx, double my, int boton) {
        sinFoco = false;
        if (Ui.enCirculo(mx, my, OBTURADOR_X, OBTURADOR_Y, 12)) {
            disparar();
            return true;
        }
        if (Ui.enCirculo(mx, my, GIRAR_X, OBTURADOR_Y, 10)) {
            girar();
            return true;
        }
        if (CamaraCliente.selfie && Ui.dentro(mx, my, W - 2 - anchoModo(), yModo(), anchoModo(), 9)) {
            Ui.clic();
            CamaraCliente.alternarPalo();
            return true;
        }
        if (Ui.dentro(mx, my, MINI_X - 1, OBTURADOR_Y - 12, 24, 24) && MovilCliente.APPS_ACTIVAS.contains(Fotos.APP.id())) {
            Ui.clic();
            movil.abrir(new VistaGaleria());
            return true;
        }
        if (!GrabadoraCliente.grabando() && Ui.dentro(mx, my, W / 2 - anchoModos() / 2, yModos(), anchoModos(), 11)) {
            cambiarModo(mx >= W / 2.0);
            return true;
        }
        if (my >= BARRA_Y - 22 && my < BARRA_Y) {
            if (mx < W / 2.0 - 10) filtro(-1);
            else if (mx > W / 2.0 + 10) filtro(1);
            return true;
        }
        return false;
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        if (CamaraCliente.selfie) CamaraCliente.cambiarDistancia(cuanto);
        else CamaraCliente.cambiarZoom(cuanto);
        return true;
    }

    @Override
    public boolean tecla(int codigo, int escaneo, int modificadores) {
        switch (codigo) {
            case GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT -> filtro(-1);
            case GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_RIGHT -> filtro(1);
            case GLFW.GLFW_KEY_R -> girar();
            case GLFW.GLFW_KEY_V -> cambiarModo(!CamaraCliente.video);
            case GLFW.GLFW_KEY_P -> {
                if (!CamaraCliente.selfie) return false;
                Ui.clic();
                CamaraCliente.alternarPalo();
            }
            case GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> disparar();
            case GLFW.GLFW_KEY_G -> {
                if (!MovilCliente.APPS_ACTIVAS.contains(Fotos.APP.id())) return false;
                Ui.clic();
                movil.abrir(new VistaGaleria());
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Cambia de cámara (la de atrás o el selfie) y vuelve a enseñar la ayuda, que cambia con ella. */
    private void girar() {
        Ui.clic();
        CamaraCliente.alternarSelfie();
        ayuda = AYUDA_TICS;
    }

    /** Las líneas de la ayuda: en el selfie, con sus controles. */
    private static String[] lineasAyuda() {
        String v = CamaraCliente.video ? ".video" : "";
        return CamaraCliente.selfie
                ? new String[]{"movil.nova3.camara.ayuda1.selfie" + v, "movil.nova3.camara.ayuda2.selfie",
                CamaraCliente.tienePalo() ? "movil.nova3.camara.ayuda3.selfie" : "movil.nova3.camara.ayuda3.selfie.sin_palo",
                "movil.nova3.camara.ayuda3", "movil.nova3.camara.ayuda4" + v}
                : new String[]{"movil.nova3.camara.ayuda1" + v, "movil.nova3.camara.ayuda2", "movil.nova3.camara.ayuda3", "movil.nova3.camara.ayuda4" + v};
    }

    /** Si se está enseñando la ayuda (arriba del visor). */
    private boolean conAyuda() {
        return (ayuda > 0 || !mira()) && !GrabadoraCliente.grabando() && !(CamaraCliente.avisoTics > 0 && !CamaraCliente.aviso.isEmpty());
    }

    /** El selector de foto o vídeo, encima del filtro. */
    private static final String MODO_FOTO = "movil.nova3.camara.modo.foto", MODO_VIDEO = "movil.nova3.camara.modo.video";

    private static int yModos() {
        return BARRA_Y - 33;
    }

    private static int anchoModos() {
        return Math.max(Ui.anchoMini(I18n.get(MODO_FOTO)), Ui.anchoMini(I18n.get(MODO_VIDEO))) * 2 + 18;
    }

    /** Dónde va la pastilla de arriba a la derecha (zoom o mano/palo): debajo de la ayuda, si se ve. */
    private int yModo() {
        return VISOR_Y + 5 + (conAyuda() ? lineasAyuda().length * 11 : 11);
    }

    /** El texto de la pastilla del selfie: «Mano» o «Palo», con la tecla. */
    private static String textoModo() {
        return I18n.get(CamaraCliente.palo() ? "movil.nova3.camara.palo" : "movil.nova3.camara.mano");
    }

    private static int anchoModo() {
        return Ui.anchoMini(textoModo()) + 8;
    }

    private void filtro(int cuanto) {
        Ui.clic();
        CamaraCliente.filtro = CamaraCliente.filtro.mover(cuanto);
        cambioFiltro = 30;
    }

    /** El fotograma de la foto: se lee la imagen (sin el móvil) y se tapa con el destello. */
    @Override
    public boolean fotogramaPropio(GuiGraphics g) {
        // grabando: se toma la imagen de este fotograma (si le toca) y el móvil se dibuja como siempre
        if (GrabadoraCliente.grabando()) {
            GrabadoraCliente.fotograma(movil.enVentana(0, VISOR_Y, W, VISOR_H));
            return false;
        }
        if (!CamaraCliente.disparando()) return false;
        CamaraCliente.fotogramaDeFoto();
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0xFFFFFFFF);
        return true;
    }

    /** Una pastilla oscura y translúcida con un texto en letra mini, centrada en cx. */
    private static void pastilla(GuiGraphics g, String s, int cx, int y, int color) {
        int w = Ui.anchoMini(s) + 8;
        Ui.redondo(g, cx - w / 2, y, w, 9, 4, 0x99000000);
        Ui.miniCentrado(g, s, cx, y + 2, color);
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        CamaraCliente.mantener(movil.enVentana(0, VISOR_Y, W, VISOR_H));
        // las franjas de arriba y abajo; el visor se queda sin pintar
        Ui.rect(g, 0, 0, W, VISOR_Y, NEGRO);
        Ui.rect(g, 0, BARRA_Y, W, H - BARRA_Y, NEGRO);

        // el destello, sobre el visor
        if (CamaraCliente.flash > 0) {
            float a = Math.max(0F, (CamaraCliente.flash - parcial) / CamaraCliente.FLASH);
            Ui.rect(g, 0, VISOR_Y, W, VISOR_H, ((int) (a * 230) << 24) | 0xFFFFFF);
        }

        // las esquinas del encuadre
        int c = 0xB0FFFFFF, m = 6, l = 9;
        int x0 = m, y0 = VISOR_Y + m, x1 = W - m, y1 = BARRA_Y - m;
        Ui.rect(g, x0, y0, l, 1, c);
        Ui.rect(g, x0, y0, 1, l, c);
        Ui.rect(g, x1 - l, y0, l, 1, c);
        Ui.rect(g, x1 - 1, y0, 1, l, c);
        Ui.rect(g, x0, y1 - 1, l, 1, c);
        Ui.rect(g, x0, y1 - l, 1, l, c);
        Ui.rect(g, x1 - l, y1 - 1, l, 1, c);
        Ui.rect(g, x1 - 1, y1 - l, 1, l, c);

        // arriba del visor: grabando, el punto rojo y el tiempo; si no, el aviso (guardando, guardada...) o, al abrir, cómo se usa
        if (GrabadoraCliente.grabando()) {
            String t = VideosCliente.tiempo(GrabadoraCliente.llevado()) + " / " + VideosCliente.tiempo(GrabadoraCliente.maximo());
            int ancho = Ui.anchoMini(t) + 17, x = W / 2 - ancho / 2;
            Ui.redondo(g, x, VISOR_Y + 5, ancho, 11, 5, 0xB0000000);
            // el punto rojo late (se apaga un poco cada medio segundo, sin desaparecer)
            Ui.circulo(g, x + 7, VISOR_Y + 10, 3, (net.minecraft.Util.getMillis() / 500) % 2 == 0 ? Ui.ROJO : 0xFF8A2A2A);
            Ui.mini(g, t, x + 13, VISOR_Y + 8, Ui.BLANCO);
        } else if (CamaraCliente.avisoTics > 0 && !CamaraCliente.aviso.isEmpty()) {
            String clave = CamaraCliente.aviso;
            String texto = I18n.exists(clave) ? I18n.get(clave) : I18n.get("movil.nova3.camara.error");
            pastilla(g, Ui.cortarMini(texto, W - 24), W / 2, VISOR_Y + 5, CamaraCliente.avisoMalo ? 0xFFFF8080 : Ui.BLANCO);
        } else if (conAyuda()) {
            String[] lineas = lineasAyuda();
            for (int i = 0; i < lineas.length; i++)
                pastilla(g, Ui.cortarMini(I18n.get(lineas[i]), W - 20), W / 2, VISOR_Y + 5 + i * 11, Ui.BLANCO);
        }
        if (CamaraCliente.selfie) {
            // con la mano o con el palo (se toca con Alt para cambiar), y lo lejos que está el móvil
            String t = textoModo();
            int ancho = anchoModo(), x = W - 2 - ancho, y = yModo();
            Ui.redondo(g, x, y, ancho, 9, 4, 0x99000000);
            // sin palo selfie encima, «Mano» en gris: no se puede cambiar
            Ui.miniCentrado(g, t, x + ancho / 2, y + 2, CamaraCliente.palo() || CamaraCliente.tienePalo() ? Ui.AMARILLO : Ui.TEXTO2);
            double fr = (CamaraCliente.distancia - CamaraCliente.DIST_MIN) / (CamaraCliente.DIST_MAX - CamaraCliente.DIST_MIN);
            Ui.rect(g, x + 2, y + 10, ancho - 4, 1, 0x80FFFFFF);
            Ui.rect(g, x + 2 + (int) Math.round(fr * (ancho - 6)), y + 9, 2, 3, Ui.AMARILLO);
        } else if (CamaraCliente.zoom > 1F) {
            String z = String.format("%.1fx", CamaraCliente.zoom).replace(',', '.');
            pastilla(g, z, W - 18, yModo(), Ui.AMARILLO);
        }

        // abajo del visor: el filtro elegido, con las flechas y sus bolitas
        Filtro f = CamaraCliente.filtro;
        String nombre = I18n.get(f.clave());
        int yF = BARRA_Y - 19;
        int anchoF = Ui.anchoMini(nombre) + 22;
        Ui.redondo(g, W / 2 - anchoF / 2, yF, anchoF, 11, 5, cambioFiltro > 0 ? 0xCC000000 : 0x99000000);
        Ui.mini(g, "<", W / 2 - anchoF / 2 + 4, yF + 3, Ui.TEXTO2);
        Ui.mini(g, ">", W / 2 + anchoF / 2 - 7, yF + 3, Ui.TEXTO2);
        Ui.miniCentrado(g, nombre, W / 2, yF + 3, Ui.BLANCO);
        int n = Filtro.values().length, paso = 6, xB = W / 2 - (n - 1) * paso / 2;
        for (Filtro o : Filtro.values()) {
            int cx = xB + o.ordinal() * paso;
            if (o == f) Ui.circulo(g, cx, yF + 15, 2, Ui.BLANCO);
            Ui.circulo(g, cx, yF + 15, o == f ? 1 : 1, o == f ? o.muestra : 0x80FFFFFF);
        }

        // encima del filtro: foto o vídeo (mientras se graba, no se cambia)
        if (!GrabadoraCliente.grabando()) {
            int am = anchoModos(), xm = W / 2 - am / 2, ym = yModos();
            Ui.redondo(g, xm, ym, am, 11, 5, 0x99000000);
            Ui.miniCentrado(g, I18n.get(MODO_FOTO), W / 2 - am / 4, ym + 3, CamaraCliente.video ? Ui.TEXTO2 : Ui.AMARILLO);
            Ui.miniCentrado(g, I18n.get(MODO_VIDEO), W / 2 + am / 4, ym + 3, CamaraCliente.video ? Ui.AMARILLO : Ui.TEXTO2);
        }

        // la barra de abajo: la última foto, el disparador y el selfie
        Ui.circulo(g, OBTURADOR_X, OBTURADOR_Y, 12, Ui.BLANCO);
        Ui.circulo(g, OBTURADOR_X, OBTURADOR_Y, 10, NEGRO);
        if (!CamaraCliente.video) Ui.circulo(g, OBTURADOR_X, OBTURADOR_Y, 9, CamaraCliente.listo() ? Ui.BLANCO : 0xFF8A8A8A);
        else if (GrabadoraCliente.grabando()) Ui.redondo(g, OBTURADOR_X - 5, OBTURADOR_Y - 5, 10, 10, 2, Ui.ROJO);
        else Ui.circulo(g, OBTURADOR_X, OBTURADOR_Y, 9, GrabadoraCliente.listo() ? Ui.ROJO : 0xFF8A5050);

        Ui.boton(g, GIRAR_X, OBTURADOR_Y, 10, CamaraCliente.selfie ? Ui.AZUL : 0xFF2A2F35, G_GIRAR, Ui.BLANCO);
        Ui.miniCentrado(g, "R", GIRAR_X, OBTURADOR_Y + 12, Ui.TEXTO2);

        Ui.redondo(g, MINI_X - 1, OBTURADOR_Y - 12, 24, 24, 4, 0xFF3A424B);
        FotosCliente.Imagen ultima = CamaraCliente.ultimaMiniatura == null ? null : FotosCliente.local(CamaraCliente.ultimaMiniatura);
        if (ultima != null) ultima.llenar(g, MINI_X, OBTURADOR_Y - 11, 22, 22);
        else Ui.rect(g, MINI_X, OBTURADOR_Y - 11, 22, 22, 0xFF1C2228);
        if (MovilCliente.APPS_ACTIVAS.contains(Fotos.APP.id())) Ui.miniCentrado(g, "G", MINI_X + 11, OBTURADOR_Y + 12, Ui.TEXTO2);
    }

    /** El glifo de las dos flechas (cambiar de cámara). */
    private static final int G_GIRAR = 33;
}
