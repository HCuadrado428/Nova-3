package com.nova3.client.movil.minegram;

import com.nova3.client.banco.BancoUi;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.fotos.FotosCliente;
import com.nova3.client.movil.ui.CampoTexto;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.minegram.Info;
import com.nova3.movil.minegram.Minegram;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * La app Minegram. Arriba la marca (o el nombre de la sección) y abajo la barra con las cinco cosas de siempre:
 * inicio, buscar, publicar, avisos y mi perfil. El inicio tiene dos pestañas, «Siguiendo» y «Todo», y se va cargando
 * por páginas al bajar. Cambiar de sección no apila vistas: es todo esta.
 */
public class VistaMinegram extends Vista {

    public enum Seccion { INICIO, BUSCAR, AVISOS, PERFIL }

    private static final int BARRA = 19, BARRA_Y = H - ABAJO - BARRA, PESTANAS = 13, FILA_AVISO = 34, FILA_PERSONA = 24;

    private Seccion seccion = Seccion.INICIO;
    private int pestana = Minegram.SIGUIENDO;
    /** Si ya se ha pasado sola a «Todo» por estar «Siguiendo» vacío (solo una vez). */
    private boolean saltoATodo;
    private final Tarjetas tarjetas = new Tarjetas();
    private final Lista lista = new Lista();
    private List<Long> orden = List.of();
    private final CampoTexto buscar = new CampoTexto(Minegram.MAX_BUSCAR, I18n.get("movil.nova3.minegram.buscar_pista"));
    private String ultimoBuscado = "";
    private int esperaBuscar;
    private PanelPerfil perfil;

    @Override
    public void alAbrir() {
        MinegramCliente.hola();
        MinegramCliente.pedirInicio(Minegram.SIGUIENDO, true);
        MinegramCliente.pedirInicio(Minegram.TODO, true);
    }

    public Seccion seccion() {
        return seccion;
    }

    public boolean enAvisos() {
        return seccion == Seccion.AVISOS;
    }

    /** Cambia de sección (como al tocar la barra de abajo). */
    public void ir(Seccion s) {
        seccion = s;
        lista.irAlPrincipio();
        buscar.foco = s == Seccion.BUSCAR;
        switch (s) {
            case INICIO -> MinegramCliente.pedirInicio(pestana, true);
            case AVISOS -> {
                MinegramCliente.pedirAvisos(true);
                MinegramCliente.vistos();
            }
            case PERFIL -> {
                perfil = new PanelPerfil(MinegramCliente.yo(), MinegramCliente.miNombre());
                perfil.alAbrir();
            }
            default -> {
            }
        }
    }

    /** Cambia de pestaña del inicio. */
    public void pestana(int p) {
        pestana = p;
        lista.irAlPrincipio();
        MinegramCliente.pedirInicio(p, true);
    }

    /** Acabo de publicar: al inicio, en «Todo», arriba del todo. */
    void recienPublicada() {
        seccion = Seccion.INICIO;
        saltoATodo = true;
        pestana(Minegram.TODO);
        MinegramCliente.pedirInicio(Minegram.SIGUIENDO, true);
    }

    @Override
    public void tic() {
        buscar.tic();
        switch (seccion) {
            case INICIO -> {
                MinegramCliente.Paginas p = MinegramCliente.INICIO[pestana];
                if (pestana == Minegram.SIGUIENDO && p.recibida && p.numeros.isEmpty() && !saltoATodo) {
                    saltoATodo = true;
                    pestana(Minegram.TODO);
                } else if (p.recibida && p.hayMas && lista.alFinal()) MinegramCliente.pedirInicio(pestana, false);
            }
            case BUSCAR -> {
                String q = buscar.texto().strip();
                if (!q.equals(ultimoBuscado)) {
                    ultimoBuscado = q;
                    esperaBuscar = 6;
                }
                if (esperaBuscar > 0 && --esperaBuscar == 0 && !q.isEmpty()) {
                    lista.irAlPrincipio();
                    MinegramCliente.buscar(q, 0);
                }
                if (!q.isEmpty() && MinegramCliente.hayMasBusqueda && !MinegramCliente.buscando && lista.alFinal() && !lista.alPrincipio())
                    MinegramCliente.buscar(q, MinegramCliente.ENCONTRADOS.size());
            }
            case AVISOS -> {
                if (MinegramCliente.AVISOS_PAGINAS.recibida && MinegramCliente.AVISOS_PAGINAS.hayMas && lista.alFinal() && !lista.alPrincipio())
                    MinegramCliente.pedirAvisos(false);
            }
            case PERFIL -> perfil.tic();
        }
    }

    // ------------------------------------------------------------------ dibujo

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        Ui.rect(g, 0, 0, W, H, Ui.FONDO);
        int arriba = ARRIBA, abajo = BARRA_Y;
        switch (seccion) {
            case INICIO -> inicio(g, mx, my, arriba, abajo);
            case BUSCAR -> busqueda(g, mx, my, arriba, abajo);
            case AVISOS -> avisos(g, mx, my, arriba, abajo);
            case PERFIL -> perfil.dibujar(g, movil, arriba, abajo, mx, my);
        }
        cabecera(g);
        barra(g, mx, my);
    }

    private void cabecera(GuiGraphics g) {
        Ui.rect(g, 0, 0, W, ARRIBA, Ui.CABECERA);
        Ui.rect(g, 0, ARRIBA - 1, W, 1, Ui.LINEA);
        Ui.glifo(g, Ui.G_ATRAS, 5, ESTADO + 4, Ui.TEXTO);
        switch (seccion) {
            case INICIO -> MinegramUi.marca(g, "Minegram", 19, ESTADO + 5);
            case BUSCAR -> Ui.texto(g, I18n.get("movil.nova3.minegram.buscar"), 19, ESTADO + 5, Ui.TEXTO);
            case AVISOS -> Ui.texto(g, I18n.get("movil.nova3.minegram.avisos"), 19, ESTADO + 5, Ui.TEXTO);
            case PERFIL -> Ui.texto(g, Ui.cortar(perfil.nombre(), W - 26), 19, ESTADO + 5, Ui.TEXTO);
        }
    }

    private static int centroBoton(int i) {
        return W * (2 * i + 1) / 10;
    }

    private void barra(GuiGraphics g, int mx, int my) {
        Ui.rect(g, 0, BARRA_Y, W, H - BARRA_Y, Ui.CABECERA);
        Ui.rect(g, 0, BARRA_Y, W, 1, Ui.LINEA);
        int cy = BARRA_Y + 1 + (BARRA - 1) / 2;
        Seccion[] s = {Seccion.INICIO, Seccion.BUSCAR, null, Seccion.AVISOS, Seccion.PERFIL};
        int[] glifos = {MinegramUi.G_CASA, MinegramUi.G_LUPA, Ui.G_MAS, MinegramUi.G_CORAZON_VACIO, -1};
        for (int i = 0; i < 5; i++) {
            int cx = centroBoton(i);
            boolean activa = s[i] == seccion, encima = Ui.dentro(mx, my, cx - 13, BARRA_Y, 26, BARRA);
            int tinta = activa ? Ui.BLANCO : encima ? 0xFFB8C2CC : Ui.TEXTO2;
            if (i == 2) {
                // publicar: un cuadradito con el degradado de la marca
                Ui.redondo(g, cx - 8, cy - 6, 16, 13, 4, encima ? MinegramUi.NARANJA : MinegramUi.ROSA);
                Ui.glifo(g, Ui.G_MAS, cx - 4, cy - 4, Ui.BLANCO);
            } else if (i == 4) {
                if (activa) Ui.circulo(g, cx, cy, 7, Ui.BLANCO);
                Gente.avatar(g, MinegramCliente.miNombre(), false, cx, cy, 6, false);
            } else {
                int glifo = i == 3 && activa ? MinegramUi.G_CORAZON : glifos[i];
                Ui.glifo(g, glifo, cx - 4, cy - 4, tinta);
                if (i == 3 && MinegramCliente.sinVer > 0 && !activa) Ui.circulo(g, cx, cy + 7, 1, MinegramUi.CORAZON);
            }
        }
    }

    // ---- inicio

    private void inicio(GuiGraphics g, int mx, int my, int arriba, int abajo) {
        // las dos pestañas
        String[] nombres = {I18n.get("movil.nova3.minegram.siguiendo"), I18n.get("movil.nova3.minegram.todo")};
        for (int i = 0; i < 2; i++) {
            int cx = W * (2 * i + 1) / 4;
            boolean activa = i == pestana;
            Ui.miniCentrado(g, nombres[i], cx, arriba + 4, activa ? Ui.TEXTO : Ui.TEXTO2);
            if (activa) MinegramUi.raya(g, cx - Ui.anchoMini(nombres[i]) / 2 - 3, arriba + PESTANAS - 3, Ui.anchoMini(nombres[i]) + 6, 2);
        }
        Ui.rect(g, 0, arriba + PESTANAS - 1, W, 1, Ui.LINEA);
        int y0 = arriba + PESTANAS, alto = abajo - y0;
        MinegramCliente.Paginas p = MinegramCliente.INICIO[pestana];
        orden = new ArrayList<>(p.numeros.keySet());
        orden.removeIf(n -> MinegramCliente.pub(n) == null);
        if (orden.isEmpty()) {
            if (!p.recibida) Ui.miniCentrado(g, "...", W / 2, y0 + 60, Ui.TEXTO2);
            else vacio(g, mx, my, y0);
            return;
        }
        int total = 0;
        for (long n : orden) total += Tarjetas.alto(MinegramCliente.pub(n), false);
        total += p.hayMas ? 14 : 4;
        lista.colocar(0, y0, W, alto, total);
        boolean dentro = lista.dentro(mx, my);
        int fin = total;
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            for (long n : orden) {
                Info.Publicacion pub = MinegramCliente.pub(n);
                int h = Tarjetas.alto(pub, false);
                if (y + h >= y0 && y <= y0 + alto) tarjetas.dibujar(g, pub, y, false, mx, my, dentro);
                y += h;
            }
            if (p.hayMas) Ui.miniCentrado(g, "...", W / 2, lista.origenY() + fin - 10, Ui.TEXTO2);
        });
    }

    private static final int VACIO_BOTON_Y = 120;

    private void vacio(GuiGraphics g, int mx, int my, int y0) {
        boolean siguiendo = pestana == Minegram.SIGUIENDO;
        Ui.glifo(g, siguiendo ? MinegramUi.G_SEGUIR : MinegramUi.G_CAMARA, W / 2 - 4, y0 + 28, Ui.TEXTO2);
        Gente.parrafo(g, Component.translatable(siguiendo ? "movil.nova3.minegram.vacio_siguiendo" : "movil.nova3.minegram.vacio_todo"),
                W / 2, y0 + 44, W - 24, Ui.TEXTO2);
        boolean encima = Ui.dentro(mx, my, 20, y0 + VACIO_BOTON_Y - 30, W - 40, 16);
        BancoUi.boton(g, 20, y0 + VACIO_BOTON_Y - 30, W - 40, 16, I18n.get(siguiendo ? "movil.nova3.minegram.ver_todo" : "movil.nova3.minegram.publicar"),
                encima ? BancoUi.aclarar(MinegramUi.ROSA) : MinegramUi.ROSA, Ui.BLANCO);
    }

    // ---- buscar

    private void busqueda(GuiGraphics g, int mx, int my, int arriba, int abajo) {
        buscar.dibujar(g, 5, arriba + 5, W - 10, 16);
        int y0 = arriba + 26, alto = abajo - y0;
        String q = buscar.texto().strip();
        List<Info.Persona> l = MinegramCliente.ENCONTRADOS;
        if (q.isEmpty()) {
            Ui.glifo(g, MinegramUi.G_LUPA, W / 2 - 4, y0 + 30, Ui.TEXTO2);
            Gente.parrafo(g, Component.translatable("movil.nova3.minegram.buscar_ayuda"), W / 2, y0 + 46, W - 24, Ui.TEXTO2);
            return;
        }
        if (l.isEmpty() || !MinegramCliente.buscado.equalsIgnoreCase(q)) {
            if (!MinegramCliente.buscando && MinegramCliente.buscado.equalsIgnoreCase(q))
                Gente.parrafo(g, Component.translatable("movil.nova3.minegram.nadie"), W / 2, y0 + 30, W - 24, Ui.TEXTO2);
            else Ui.miniCentrado(g, "...", W / 2, y0 + 30, Ui.TEXTO2);
            return;
        }
        lista.colocar(0, y0, W, alto, l.size() * FILA_PERSONA + (MinegramCliente.hayMasBusqueda ? 12 : 0));
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            for (int i = 0; i < l.size(); i++) {
                int y = lista.origenY() + i * FILA_PERSONA;
                if (y + FILA_PERSONA < y0 || y > y0 + alto) continue;
                Info.Persona p = l.get(i);
                boolean encima = dentro && my >= y && my < y + FILA_PERSONA;
                if (encima) Ui.rect(g, 0, y, W, FILA_PERSONA, 0xFF171E26);
                MinegramUi.avatar(g, p.nombre(), 15, y + FILA_PERSONA / 2, 8);
                Ui.texto(g, Ui.cortar(p.nombre(), W - 34), 28, y + 4, Ui.TEXTO);
                String t = p.publicaciones() == 1 ? I18n.get("movil.nova3.minegram.una_publicacion")
                        : I18n.get("movil.nova3.minegram.n_publicaciones", MinegramUi.numero(p.publicaciones()));
                Ui.mini(g, Ui.cortarMini(t, W - 34), 28, y + 15, Ui.TEXTO2);
            }
        });
    }

    // ---- avisos

    /** Las líneas de cada aviso (los nombres en negrita y lo que ha pasado), ya partidas. */
    private final java.util.Map<Long, List<net.minecraft.util.FormattedCharSequence>> lineasAviso = new java.util.HashMap<>();

    private List<net.minecraft.util.FormattedCharSequence> lineas(Info.Aviso a) {
        return lineasAviso.computeIfAbsent(a.n() * 31 + a.total(), k -> {
            String que = MinegramCliente.que(a.tipo(), a.total());
            if (a.tipo() == Minegram.AVISO_COMENTARIO && !a.texto().isEmpty()) que = que + ": " + a.texto();
            int ancho = W - 29 - (a.foto().isEmpty() ? 6 : 31);
            List<net.minecraft.util.FormattedCharSequence> l = Ui.fuente().split(
                    Component.literal(MinegramCliente.quienes(a.nombre(), a.otro(), a.total())).withStyle(net.minecraft.network.chat.Style.EMPTY.withBold(true))
                            .append(Component.literal(" " + que).withStyle(net.minecraft.network.chat.Style.EMPTY.withBold(false))), ancho);
            return l.size() > 3 ? new ArrayList<>(l.subList(0, 3)) : l;
        });
    }

    private int altoAviso(Info.Aviso a) {
        return Math.max(FILA_AVISO, 6 + lineas(a).size() * 9 + 10);
    }

    private void avisos(GuiGraphics g, int mx, int my, int arriba, int abajo) {
        int y0 = arriba, alto = abajo - y0;
        MinegramCliente.Paginas pag = MinegramCliente.AVISOS_PAGINAS;
        orden = new ArrayList<>(pag.numeros.keySet());
        orden.removeIf(n -> !MinegramCliente.AVISOS.containsKey(n));
        if (orden.isEmpty()) {
            if (!pag.recibida) Ui.miniCentrado(g, "...", W / 2, y0 + 60, Ui.TEXTO2);
            else {
                Ui.glifo(g, MinegramUi.G_CORAZON_VACIO, W / 2 - 4, y0 + 40, Ui.TEXTO2);
                Gente.parrafo(g, Component.translatable("movil.nova3.minegram.sin_avisos"), W / 2, y0 + 56, W - 24, Ui.TEXTO2);
            }
            return;
        }
        int total = 0;
        for (long n : orden) total += altoAviso(MinegramCliente.AVISOS.get(n));
        lista.colocar(0, y0, W, alto, total + (pag.hayMas ? 12 : 0));
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            for (long n : orden) {
                Info.Aviso a = MinegramCliente.AVISOS.get(n);
                int h = altoAviso(a);
                if (y + h >= y0 && y <= y0 + alto) aviso(g, a, y, h, dentro && my >= y && my < y + h);
                y += h;
            }
        });
    }

    private void aviso(GuiGraphics g, Info.Aviso a, int y, int h, boolean encima) {
        if (a.nuevo()) Ui.rect(g, 0, y, W, h, MinegramUi.NUEVO);
        if (encima) Ui.rect(g, 0, y, W, h, 0x18FFFFFF);
        if (a.nuevo()) Ui.circulo(g, 3, y + h / 2, 1, MinegramUi.ROSA);
        MinegramUi.avatar(g, a.nombre(), 15, y + h / 2, 9);
        // un circulito con lo que ha pasado: corazón (me gusta), azul (seguir) o rosa (comentario)
        int marca = a.tipo() == Minegram.AVISO_MEGUSTA ? MinegramUi.CORAZON : a.tipo() == Minegram.AVISO_SEGUIR ? MinegramUi.AZUL : MinegramUi.NARANJA;
        Ui.circulo(g, 22, y + h / 2 + 7, 4, a.nuevo() ? MinegramUi.NUEVO : Ui.FONDO);
        Ui.circulo(g, 22, y + h / 2 + 7, 3, marca);
        int ty = y + 5;
        for (net.minecraft.util.FormattedCharSequence l : lineas(a)) {
            g.drawString(Ui.fuente(), l, 29, ty, Ui.TEXTO, false);
            ty += 9;
        }
        Ui.mini(g, MinegramUi.hace(a.cuando()), 29, ty + 2, 0xFF5E6873);
        if (!a.foto().isEmpty()) {
            FotosCliente.Imagen im = FotosCliente.imagen(a.foto(), FotosCliente.Forma.CUADRADO);
            int fy = y + (h - 24) / 2;
            if (im != null) im.llenar(g, W - 28, fy, 24, 24);
            else Ui.rect(g, W - 28, fy, 24, 24, Ui.TARJETA);
        }
        Ui.rect(g, 29, y + h - 1, W - 29, 1, Ui.LINEA);
    }

    // ------------------------------------------------------------------ clics

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (my < ARRIBA) {
            if (mx < 20 && my >= ESTADO) {
                Ui.clic();
                movil.atras();
            }
            return true;
        }
        if (my >= BARRA_Y) {
            for (int i = 0; i < 5; i++) {
                if (Math.abs(mx - centroBoton(i)) > 13) continue;
                Ui.clic();
                switch (i) {
                    case 0 -> {
                        if (seccion == Seccion.INICIO) {
                            lista.irAlPrincipio();
                            MinegramCliente.pedirInicio(pestana, true);
                        } else ir(Seccion.INICIO);
                    }
                    case 1 -> ir(Seccion.BUSCAR);
                    case 2 -> movil.abrir(new VistaPublicar());
                    case 3 -> ir(Seccion.AVISOS);
                    default -> ir(Seccion.PERFIL);
                }
                return true;
            }
            return true;
        }
        return switch (seccion) {
            case INICIO -> clicInicio(mx, my);
            case BUSCAR -> clicBuscar(mx, my);
            case AVISOS -> clicAvisos(mx, my);
            case PERFIL -> perfil.clic(movil, mx, my);
        };
    }

    private boolean clicInicio(double mx, double my) {
        if (my < ARRIBA + PESTANAS) {
            int p = mx < W / 2.0 ? Minegram.SIGUIENDO : Minegram.TODO;
            if (p != pestana) {
                Ui.clic();
                pestana(p);
            }
            return true;
        }
        if (orden.isEmpty() && MinegramCliente.INICIO[pestana].recibida) {
            if (Ui.dentro(mx, my, 20, ARRIBA + PESTANAS + VACIO_BOTON_Y - 30, W - 40, 16)) {
                Ui.clic();
                if (pestana == Minegram.SIGUIENDO) pestana(Minegram.TODO);
                else movil.abrir(new VistaPublicar());
            }
            return true;
        }
        if (!lista.dentro(mx, my)) return false;
        int y = lista.origenY();
        for (long n : orden) {
            Info.Publicacion p = MinegramCliente.pub(n);
            int h = Tarjetas.alto(p, false);
            if (my >= y && my < y + h) {
                switch (Tarjetas.parte(p, y, false, mx, my)) {
                    case AUTOR -> {
                        Ui.clic();
                        movil.abrir(new VistaPerfil(p.autor(), p.nombre()));
                    }
                    case FOTO -> tarjetas.clicFoto(p);
                    case CORAZON -> tarjetas.corazon(p);
                    case COMENTAR -> {
                        Ui.clic();
                        movil.abrir(new VistaPublicacion(n).comentando());
                    }
                    case TEXTO -> {
                        Ui.clic();
                        movil.abrir(new VistaPublicacion(n));
                    }
                    default -> {
                    }
                }
                return true;
            }
            y += h;
        }
        return true;
    }

    private boolean clicBuscar(double mx, double my) {
        if (my < ARRIBA + 24) {
            buscar.foco = true;
            return true;
        }
        buscar.foco = false;
        if (!lista.dentro(mx, my) || buscar.texto().isBlank()) return true;
        int i = (int) Math.floor((my - lista.origenY()) / FILA_PERSONA);
        if (i >= 0 && i < MinegramCliente.ENCONTRADOS.size()) {
            Ui.clic();
            Info.Persona p = MinegramCliente.ENCONTRADOS.get(i);
            movil.abrir(new VistaPerfil(p.id(), p.nombre()));
        }
        return true;
    }

    private boolean clicAvisos(double mx, double my) {
        if (!lista.dentro(mx, my)) return false;
        Info.Aviso a = null;
        int y = lista.origenY();
        for (long n : orden) {
            Info.Aviso x = MinegramCliente.AVISOS.get(n);
            if (x == null) continue;
            int h = altoAviso(x);
            if (my >= y && my < y + h) a = x;
            y += h;
        }
        if (a == null) return true;
        Ui.clic();
        if (a.tipo() == Minegram.AVISO_SEGUIR || a.pub() == 0) movil.abrir(new VistaPerfil(a.quien(), a.nombre()));
        else movil.abrir(new VistaPublicacion(a.pub()));
        return true;
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        if (seccion == Seccion.PERFIL) return perfil.rueda(mx, my, cuanto);
        return lista.rueda(mx, my, cuanto);
    }

    @Override
    public boolean arrastre(double mx, double my, int boton, double dx, double dy) {
        if (seccion == Seccion.PERFIL) return perfil.arrastre(mx, my, dy);
        return lista.arrastre(mx, my, dy);
    }

    @Override
    public boolean tecla(int codigo, int escaneo, int modificadores) {
        if (!escribiendo()) return false;
        if (codigo == GLFW.GLFW_KEY_ENTER || codigo == GLFW.GLFW_KEY_KP_ENTER) {
            esperaBuscar = 1;
            return true;
        }
        return buscar.tecla(codigo);
    }

    @Override
    public boolean letra(char letra, int modificadores) {
        return escribiendo() && buscar.letra(letra);
    }

    @Override
    public boolean escribiendo() {
        return seccion == Seccion.BUSCAR && buscar.foco;
    }
}
