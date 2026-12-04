package com.nova3.client.movil.mapa;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.mapa.Mapa;
import com.nova3.movil.mapa.Punto;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * El mapa: lo que has explorado visto desde arriba, con el norte arriba. Se mueve arrastrando y se acerca o aleja con
 * la rueda; el botón de la mira vuelve a tu posición (y el mapa te sigue). Tu flecha, tus puntos y la gente que te
 * comparte su ubicación salen encima. Al tocar un sitio, un punto o a alguien, abajo sale una tarjeta con sus
 * coordenadas y lo que se puede hacer (llevar el GPS hasta ahí, guardarlo, borrarlo).
 */
public class VistaMapa extends Vista {

    /** Píxeles del móvil por bloque, de cerca a lejos. */
    private static final float[] ESCALAS = {4F, 2F, 1F, 0.5F, 0.25F, 0.125F};
    private static final int FONDO_MAPA = 0xFF141A20, ALTO_TARJETA = 44;

    private enum Tipo { NADA, SITIO, PUNTO, AMIGO }

    private double cx, cz;
    private boolean siguiendo = true;
    private int zoom = 2;
    private Tipo tipo = Tipo.NADA;
    private int sitioX, sitioY, sitioZ;
    private long punto;
    private UUID amigo;
    private boolean confirmarBorrar;
    /** El dedo: si se ha pulsado dentro del mapa y cuánto se ha arrastrado desde entonces. */
    private boolean pulsado;
    private double arrastrado;

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.app.mapa");
    }

    @Override
    public int glifoCabecera() {
        return Ui.G_PERSONA;
    }

    @Override
    public void clicCabecera() {
        movil.abrir(new VistaUbicacion(this));
    }

    @Override
    public void alAbrir() {
        MapaCliente.pedir();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            cx = mc.player.getX();
            cz = mc.player.getZ();
        }
    }

    private static int mapaY() {
        return ARRIBA;
    }

    private static int mapaAlto() {
        return H - ABAJO - ARRIBA;
    }

    private float escala() {
        return ESCALAS[zoom];
    }

    private static String dim() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? "" : mc.level.dimension().location().toString();
    }

    /** Dónde sale en la vista un bloque del mundo. */
    private float pantallaX(double x) {
        return (float) (W / 2.0 + (x - cx) * escala());
    }

    private float pantallaY(double z) {
        return (float) (mapaY() + mapaAlto() / 2.0 + (z - cz) * escala());
    }

    // ------------------------------------------------------------------ lo que se ha tocado

    /** Centra el mapa en uno de mis puntos y lo deja elegido. */
    public void enfocar(Punto p) {
        siguiendo = false;
        cx = p.x() + 0.5;
        cz = p.z() + 0.5;
        elegirPunto(p.n());
    }

    /** Centra el mapa en alguien que me comparte su ubicación y lo deja elegido. */
    public void enfocar(MapaCliente.Recibida r) {
        if (r.hay() && r.dim().equals(dim())) {
            siguiendo = false;
            cx = r.x() + 0.5;
            cz = r.z() + 0.5;
        }
        tipo = Tipo.AMIGO;
        amigo = r.de();
        confirmarBorrar = false;
    }

    private void elegirPunto(long n) {
        tipo = Tipo.PUNTO;
        punto = n;
        confirmarBorrar = false;
    }

    /** Un sitio cualquiera del mapa: queda marcado con su chincheta. */
    public void elegirSitio(int x, int z) {
        tipo = Tipo.SITIO;
        sitioX = x;
        sitioZ = z;
        Integer y = Explorado.alturaCargada(x, z);
        Minecraft mc = Minecraft.getInstance();
        sitioY = y != null ? y : mc.player == null ? 64 : mc.player.getBlockY();
        confirmarBorrar = false;
    }

    private Punto puntoElegido() {
        return tipo == Tipo.PUNTO ? MapaCliente.PUNTOS.get(punto) : null;
    }

    private MapaCliente.Recibida amigoElegido() {
        return tipo == Tipo.AMIGO ? MapaCliente.RECIBIDAS.get(amigo) : null;
    }

    /** Toca el mapa en ese sitio: un amigo, un punto o, si no hay nada cerca, el propio sitio. */
    private void tocar(double mx, double my) {
        String d = dim();
        for (MapaCliente.Recibida r : MapaCliente.RECIBIDAS.values()) {
            if (!r.hay() || !r.dim().equals(d)) continue;
            if (cerca(mx, my, r.x(), r.z(), 7)) {
                enfocar(r);
                return;
            }
        }
        for (Punto p : MapaCliente.PUNTOS.values()) {
            if (!p.dim().equals(d)) continue;
            if (cerca(mx, my, p.x(), p.z(), 6)) {
                elegirPunto(p.n());
                return;
            }
        }
        elegirSitio((int) Math.floor(cx + (mx - W / 2.0) / escala()), (int) Math.floor(cz + (my - mapaY() - mapaAlto() / 2.0) / escala()));
    }

    private boolean cerca(double mx, double my, int x, int z, int radio) {
        double dx = mx - pantallaX(x + 0.5), dy = my - pantallaY(z + 0.5);
        return dx * dx + dy * dy <= radio * radio;
    }

    // ------------------------------------------------------------------ tics y dibujo

    @Override
    public void tic() {
        // si el sitio tocado se acaba de guardar como punto, queda elegido el punto
        if (tipo == Tipo.SITIO)
            for (Punto p : MapaCliente.PUNTOS.values())
                if (p.x() == sitioX && p.z() == sitioZ && p.y() == sitioY && p.dim().equals(dim())) {
                    elegirPunto(p.n());
                    break;
                }
        if (tipo == Tipo.PUNTO && puntoElegido() == null) tipo = Tipo.NADA;
        if (tipo == Tipo.AMIGO && amigoElegido() == null) tipo = Tipo.NADA;
    }

    private boolean conTarjeta() {
        return tipo != Tipo.NADA;
    }

    private int yTarjeta() {
        return H - ABAJO - ALTO_TARJETA - 4;
    }

    /** El centro de los botones redondos de la derecha: 0 = volver a mi sitio, 1 = guardar aquí, 2 = mis puntos. */
    private int yBoton(int i) {
        return (conTarjeta() ? yTarjeta() : H - ABAJO) - 13 - i * 21;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        Minecraft mc = Minecraft.getInstance();
        Explorado.nuevoFotograma();
        Vec3 yo = mc.player == null ? Vec3.ZERO : mc.player.getPosition(parcial);
        if (siguiendo) {
            cx = yo.x;
            cz = yo.z;
        }
        String d = dim();
        movil.recortar(g, 0, mapaY(), W, mapaAlto(), () -> {
            Ui.rect(g, 0, mapaY(), W, mapaAlto(), FONDO_MAPA);
            Explorado.dibujar(g, cx, cz, escala(), 0, mapaY(), W, mapaAlto());
            // mis puntos
            for (Punto p : MapaCliente.PUNTOS.values()) {
                if (!p.dim().equals(d)) continue;
                int px = Math.round(pantallaX(p.x() + 0.5)), py = Math.round(pantallaY(p.z() + 0.5));
                boolean elegido = tipo == Tipo.PUNTO && punto == p.n();
                Ui.circulo(g, px, py, elegido ? 5 : 4, Ui.BLANCO);
                Ui.circulo(g, px, py, elegido ? 4 : 3, 0xFF000000 | Mapa.COLORES[Math.floorMod(p.color(), Mapa.COLORES.length)]);
                if (escala() >= 1F || elegido) etiqueta(g, p.nombre(), px, py + 6);
            }
            // la gente que me comparte su ubicación
            for (MapaCliente.Recibida r : MapaCliente.RECIBIDAS.values()) {
                if (!r.hay() || !r.dim().equals(d)) continue;
                int px = Math.round(pantallaX(r.x() + 0.5)), py = Math.round(pantallaY(r.z() + 0.5));
                Ui.circulo(g, px, py, 7, r.directo() ? Ui.ACENTO : Ui.TEXTO2);
                Gente.avatar(g, r.nombre(), false, px, py, 6, !r.directo());
                etiqueta(g, r.nombre(), px, py + 9);
            }
            // el sitio tocado
            if (tipo == Tipo.SITIO) {
                int px = Math.round(pantallaX(sitioX + 0.5)), py = Math.round(pantallaY(sitioZ + 0.5));
                Ui.circulo(g, px, py - 6, 4, Ui.ROJO);
                Ui.rect(g, px, py - 3, 1, 4, Ui.ROJO);
                Ui.circulo(g, px, py - 6, 1, Ui.BLANCO);
            }
            // yo, con hacia dónde miro
            if (mc.player != null)
                Flecha.dibujar(g, pantallaX(yo.x), pantallaY(yo.z), mc.player.getViewYRot(parcial) + 180F, 5, Ui.AZUL, Ui.BLANCO);
        });

        // arriba: mis coordenadas (o las del sitio que miro, si me he movido del mío)
        String coords = mc.player == null ? "" : "X " + mc.player.getBlockX() + "  Y " + mc.player.getBlockY() + "  Z " + mc.player.getBlockZ();
        int ancho = Ui.anchoMini(coords) + 8;
        Ui.redondo(g, 4, mapaY() + 4, ancho, 11, 4, 0xC0151B22);
        Ui.mini(g, coords, 8, mapaY() + 7, Ui.TEXTO);
        if (mc.player != null && Explorado.explorados(mc.player.getBlockX(), mc.player.getBlockZ(), 6) == 0)
            Gente.parrafo(g, Component.translatable("movil.nova3.mapa.sin_explorar"), W / 2, mapaY() + mapaAlto() / 2 + 14, W - 30, Ui.TEXTO2);

        // los botones de la derecha
        boton(g, mx, my, 0, MapaCliente.G_CENTRO, siguiendo ? Ui.AZUL : 0xFF2B3540);
        boton(g, mx, my, 1, Ui.G_MAS, 0xFF2B3540);
        boton(g, mx, my, 2, MapaCliente.G_LISTA, 0xFF2B3540);

        if (conTarjeta()) tarjeta(g, mx, my);
    }

    private void boton(GuiGraphics g, int mx, int my, int i, int glifo, int fondo) {
        boolean encima = Ui.enCirculo(mx, my, W - 13, yBoton(i), 8);
        Ui.circulo(g, W - 13, yBoton(i), 9, 0x80000000);
        Ui.boton(g, W - 13, yBoton(i), 8, encima ? 0xFF3A4652 : fondo, glifo, Ui.BLANCO);
    }

    /** Un nombre pequeño debajo de una marca, con sombra para que se lea sobre cualquier color. */
    private void etiqueta(GuiGraphics g, String nombre, int cx, int y) {
        String s = Ui.cortarMini(nombre, 60);
        int w = Ui.anchoMini(s);
        // que no se meta debajo de los botones redondos de la derecha ni se salga por los lados
        int derecha = W - 3;
        for (int i = 0; i < 3; i++)
            if (Math.abs(y + 3 - yBoton(i)) <= 12) derecha = W - 25;
        int x = Math.max(3, Math.min(cx - w / 2, derecha - w));
        Ui.rect(g, x - 2, y - 1, w + 4, 7, 0xA0000000);
        Ui.mini(g, s, x, y, Ui.BLANCO);
    }

    // ------------------------------------------------------------------ la tarjeta de abajo

    private record Contenido(String titulo, String detalle, String boton1, String boton2, int color2) {}

    private Contenido contenido() {
        boolean gpsAqui;
        switch (tipo) {
            case SITIO -> {
                MapaCliente.Destino dest = MapaCliente.destino;
                gpsAqui = dest != null && dest.punto() < 0 && dest.amigo() == null && dest.x() == sitioX && dest.z() == sitioZ;
                return new Contenido(I18n.get("movil.nova3.mapa.sitio"), "X " + sitioX + "  Y " + sitioY + "  Z " + sitioZ,
                        I18n.get(gpsAqui ? "movil.nova3.mapa.quitar_gps" : "movil.nova3.mapa.gps"), I18n.get("movil.nova3.mapa.guardar"), Ui.ACENTO);
            }
            case PUNTO -> {
                Punto p = puntoElegido();
                if (p == null) return null;
                gpsAqui = MapaCliente.destino != null && MapaCliente.destino.punto() == p.n();
                String detalle = "X " + p.x() + "  Y " + p.y() + "  Z " + p.z();
                if (!p.dim().equals(dim())) detalle = MapaCliente.nombreDimension(p.dim());
                return new Contenido(p.nombre(), detalle, I18n.get(gpsAqui ? "movil.nova3.mapa.quitar_gps" : "movil.nova3.mapa.gps"),
                        I18n.get(confirmarBorrar ? "movil.nova3.mapa.seguro" : "movil.nova3.mapa.borrar"), Ui.ROJO);
            }
            case AMIGO -> {
                MapaCliente.Recibida r = amigoElegido();
                if (r == null) return null;
                gpsAqui = MapaCliente.destino != null && r.de().equals(MapaCliente.destino.amigo());
                return new Contenido(r.nombre(), estado(r), r.hay() ? I18n.get(gpsAqui ? "movil.nova3.mapa.quitar_gps" : "movil.nova3.mapa.gps") : null,
                        null, 0);
            }
            default -> {
                return null;
            }
        }
    }

    /** Cómo está la ubicación de alguien: en directo, desde cuándo no se sabe nada, o en otra dimensión. */
    static String estado(MapaCliente.Recibida r) {
        if (!r.hay()) return I18n.get("movil.nova3.mapa.sin_posicion");
        String s = r.directo() ? I18n.get("movil.nova3.mapa.directo") : I18n.get("movil.nova3.mapa.ultima", Gente.hora(r.cuando()));
        if (!r.dim().equals(dim())) s += " · " + MapaCliente.nombreDimension(r.dim());
        return s;
    }

    private void tarjeta(GuiGraphics g, int mx, int my) {
        Contenido c = contenido();
        if (c == null) return;
        int x = 4, y = yTarjeta(), w = W - 8;
        Ui.redondo(g, x - 1, y - 1, w + 2, ALTO_TARJETA + 2, 7, 0xFF2E3944);
        Ui.redondo(g, x, y, w, ALTO_TARJETA, 6, Ui.TARJETA);
        Ui.texto(g, Ui.cortar(c.titulo(), w - 12), x + 6, y + 5, Ui.TEXTO);
        Ui.mini(g, Ui.cortarMini(c.detalle(), w - 12), x + 6, y + 16, Ui.TEXTO2);
        int[][] b = botones();
        if (c.boton1() != null) pastilla(g, b[0], c.boton1(), Ui.AZUL, mx, my);
        if (c.boton2() != null) pastilla(g, b[1], c.boton2(), c.color2(), mx, my);
    }

    /** Dónde van los dos botones de la tarjeta: {x, y, ancho, alto}. Si solo hay uno, ocupa todo el ancho. */
    private int[][] botones() {
        Contenido c = contenido();
        int y = yTarjeta() + 26, x = 10, w = W - 20;
        if (c == null || c.boton2() == null) return new int[][]{{x, y, w, 13}, {0, 0, 0, 0}};
        int mitad = (w - 4) / 2;
        return new int[][]{{x, y, mitad, 13}, {x + mitad + 4, y, w - mitad - 4, 13}};
    }

    private static void pastilla(GuiGraphics g, int[] r, String texto, int color, int mx, int my) {
        boolean encima = Ui.dentro(mx, my, r[0], r[1], r[2], r[3]);
        Ui.redondo(g, r[0], r[1], r[2], r[3], 5, encima ? 0xFF3A4652 : 0xFF2B3540);
        Ui.centrado(g, Ui.cortar(texto, r[2] - 6), r[0] + r[2] / 2, r[1] + 3, color);
    }

    private void tocarBoton(int cual) {
        Contenido c = contenido();
        if (c == null) return;
        switch (tipo) {
            case SITIO -> {
                if (cual == 0) {
                    MapaCliente.Destino dest = MapaCliente.destino;
                    if (dest != null && dest.punto() < 0 && dest.amigo() == null && dest.x() == sitioX && dest.z() == sitioZ) MapaCliente.destino = null;
                    else MapaCliente.irA(I18n.get("movil.nova3.mapa.sitio"), sitioX, sitioY, sitioZ, dim());
                } else movil.abrir(new VistaPunto(sitioX, sitioY, sitioZ, dim()));
            }
            case PUNTO -> {
                Punto p = puntoElegido();
                if (p == null) return;
                if (cual == 0) {
                    if (MapaCliente.destino != null && MapaCliente.destino.punto() == p.n()) MapaCliente.destino = null;
                    else MapaCliente.irA(p);
                } else if (!confirmarBorrar) confirmarBorrar = true;
                else {
                    MapaCliente.borrar(p.n());
                    tipo = Tipo.NADA;
                }
            }
            case AMIGO -> {
                MapaCliente.Recibida r = amigoElegido();
                if (r == null || cual != 0) return;
                if (MapaCliente.destino != null && r.de().equals(MapaCliente.destino.amigo())) MapaCliente.destino = null;
                else MapaCliente.irA(r);
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------ ratón

    /** Guarda en un punto lo que hay en el centro de mi posición. */
    private void guardarAqui() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        movil.abrir(new VistaPunto(mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ(), dim()));
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (conTarjeta() && contenido() != null) {
            int[][] b = botones();
            Contenido c = contenido();
            for (int i = 0; i < 2; i++) {
                if ((i == 0 ? c.boton1() : c.boton2()) == null || !Ui.dentro(mx, my, b[i][0], b[i][1], b[i][2], b[i][3])) continue;
                Ui.clic();
                tocarBoton(i);
                return true;
            }
            if (Ui.dentro(mx, my, 4, yTarjeta(), W - 8, ALTO_TARJETA)) return true;
        }
        for (int i = 0; i < 3; i++) {
            if (!Ui.enCirculo(mx, my, W - 13, yBoton(i), 8)) continue;
            Ui.clic();
            if (i == 0) {
                siguiendo = true;
                tipo = Tipo.NADA;
            } else if (i == 1) guardarAqui();
            else movil.abrir(new VistaPuntos(this));
            return true;
        }
        if (!Ui.dentro(mx, my, 0, mapaY(), W, mapaAlto())) return false;
        pulsado = true;
        arrastrado = 0;
        return true;
    }

    @Override
    public boolean arrastre(double mx, double my, int boton, double dx, double dy) {
        if (!pulsado) return false;
        arrastrado += Math.abs(dx) + Math.abs(dy);
        if (arrastrado > 2) {
            siguiendo = false;
            cx -= dx / escala();
            cz -= dy / escala();
        }
        return true;
    }

    @Override
    public boolean soltar(double mx, double my, int boton) {
        if (!pulsado) return false;
        pulsado = false;
        if (arrastrado <= 2) tocar(mx, my);
        return true;
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        int nuevo = Math.max(0, Math.min(ESCALAS.length - 1, zoom - (int) Math.signum(cuanto)));
        if (nuevo == zoom) return true;
        if (!siguiendo && Ui.dentro(mx, my, 0, mapaY(), W, mapaAlto())) {
            // lo que hay bajo el ratón se queda bajo el ratón
            double wx = cx + (mx - W / 2.0) / escala(), wz = cz + (my - mapaY() - mapaAlto() / 2.0) / escala();
            zoom = nuevo;
            cx = wx - (mx - W / 2.0) / escala();
            cz = wz - (my - mapaY() - mapaAlto() / 2.0) / escala();
        } else zoom = nuevo;
        return true;
    }

    /** Para las pruebas: cuántos píxeles del móvil por bloque. */
    public float escalaActual() {
        return escala();
    }

    /** Para las pruebas: si hay algo elegido y qué. */
    public String elegido() {
        return tipo.name();
    }
}
