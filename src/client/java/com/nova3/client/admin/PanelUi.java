package com.nova3.client.admin;

import com.nova3.admin.Etiquetas;
import com.nova3.admin.Rango;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Piezas que comparten las vistas del panel, con el aspecto de las pantallas del juego: la tierra de fondo de las
 * listas y las bandas, la letra del juego con sombra y sus colores, las listas de vanilla y las caras de los jugadores.
 */
public final class PanelUi {

    private PanelUi() {}

    /** Los colores de texto de vanilla. */
    public static final int BLANCO = 0xFFFFFF, GRIS = 0xA0A0A0, APAGADO = 0x808080, AMARILLO = 0xFFFF55, VERDE = 0x55FF55,
            ROJO = 0xFF5555, DORADO = 0xFFAA00;

    /** La tierra de las pantallas de opciones y de las listas. */
    private static final ResourceLocation TIERRA = new ResourceLocation("textures/gui/options_background.png");
    /** Las barras de los jefes (la de la piñata en el mundo es la rosa). */
    private static final ResourceLocation BARRAS = new ResourceLocation("textures/gui/bars.png");
    /** El cuadro de marcar de vanilla: 20×20, sin marcar y marcado; debajo, lo mismo con el ratón encima. */
    private static final ResourceLocation CASILLA = new ResourceLocation("textures/gui/checkbox.png");
    /** Colores de las barras de los jefes, en el orden de su textura. */
    public static final int BARRA_ROSA = 0, BARRA_BLANCA = 6;

    public static Font letra() {
        return Minecraft.getInstance().font;
    }

    /** Un trozo de tierra con ese brillo (0,25 en las bandas, 0,125 en el hueco de las listas), como las de vanilla. */
    public static void tierra(GuiGraphics g, int x0, int y0, int x1, int y1, float brillo) {
        if (x1 <= x0 || y1 <= y0) return;
        g.setColor(brillo, brillo, brillo, 1.0F);
        g.blit(TIERRA, x0, y0, (float) x0, (float) y0, x1 - x0, y1 - y0, 32, 32);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * El fondo de una pantalla con lista de vanilla («Seleccionar mundo», «Controles»): bandas de tierra arriba y abajo
     * y, entre ellas, el hueco más oscuro con la sombra de las bandas.
     */
    public static void marco(GuiGraphics g, int ancho, int alto, int cabecera, int pie) {
        tierra(g, 0, cabecera, ancho, alto - pie, 0.125F);
        tierra(g, 0, 0, ancho, cabecera, 0.25F);
        tierra(g, 0, alto - pie, ancho, alto, 0.25F);
        g.fillGradient(0, cabecera, ancho, cabecera + 4, 0xFF000000, 0x00000000);
        g.fillGradient(0, alto - pie - 4, ancho, alto - pie, 0x00000000, 0xFF000000);
    }

    /** Una barra como la de los jefes (182 de ancho como mucho), llena hasta {@code parte} (de 0 a 1). */
    public static void barra(GuiGraphics g, int x, int y, int ancho, float parte, int color) {
        ancho = Math.min(182, ancho);
        int lleno = Math.round(ancho * Math.max(0.0F, Math.min(1.0F, parte)));
        // el fondo, con su remate de la derecha
        g.blit(BARRAS, x, y, 0, color * 10, ancho - 1, 5);
        g.blit(BARRAS, x + ancho - 1, y, 181, color * 10, 1, 5);
        if (lleno > 0) g.blit(BARRAS, x, y, 0, color * 10 + 5, lleno, 5);
    }

    /** El cuadro de marcar de vanilla, de 20×20. */
    public static void casilla(GuiGraphics g, int x, int y, boolean marcada, boolean encima) {
        g.blit(CASILLA, x, y, marcada ? 20.0F : 0.0F, encima ? 20.0F : 0.0F, 20, 20, 64, 64);
    }

    /** El color (sin transparencia) de la etiqueta número {@code color} de la paleta de rangos. */
    public static int color(int color) {
        Integer rgb = Etiquetas.color(color).getColor();
        return rgb == null ? 0xFFFFFF : rgb;
    }

    /** El color con el fondo opaco, para rellenos. */
    public static int colorOpaco(int color) {
        return 0xFF000000 | color(color);
    }

    /** El texto recortado a ese ancho, con «...» si no cabe. */
    public static String cortar(String s, int ancho) {
        Font f = letra();
        if (f.width(s) <= ancho) return s;
        if (ancho <= f.width("...")) return "";
        return f.plainSubstrByWidth(s, ancho - f.width("...")) + "...";
    }

    /** Un texto con sombra, recortado a ese ancho. */
    public static void texto(GuiGraphics g, String s, int x, int y, int ancho, int color) {
        g.drawString(letra(), cortar(s, ancho), x, y, color);
    }

    /** Un texto con sombra pegado a la derecha (acaba en {@code derecha}). @return su x */
    public static int derecha(GuiGraphics g, String s, int derecha, int y, int color) {
        int x = derecha - letra().width(s);
        g.drawString(letra(), s, x, y, color);
        return x;
    }

    /** Un texto con sombra centrado y recortado a ese ancho. */
    public static void centrado(GuiGraphics g, String s, int cx, int y, int ancho, int color) {
        g.drawCenteredString(letra(), cortar(s, ancho), cx, y, color);
    }

    /** Un rótulo de apartado con un objeto del juego delante. */
    public static void rotulo(GuiGraphics g, ItemStack icono, String s, int x, int y, int ancho) {
        g.renderItem(icono, x, y - 4);
        texto(g, s, x + 20, y, ancho - 20, BLANCO);
    }

    /** Un rótulo centrado con un objeto del juego delante (el conjunto, centrado). */
    public static void rotuloCentrado(GuiGraphics g, ItemStack icono, String s, int cx, int y) {
        int ancho = 20 + letra().width(s), x = cx - ancho / 2;
        g.renderItem(icono, x, y - 4);
        g.drawString(letra(), s, x + 20, y, BLANCO);
    }

    /** La cara de un jugador, con su piel si este cliente la tiene y, si no, la de por defecto. */
    public static void cara(GuiGraphics g, UUID jugador, int x, int y, int lado) {
        ClientPacketListener c = Minecraft.getInstance().getConnection();
        PlayerInfo info = c == null || jugador == null ? null : c.getPlayerInfo(jugador);
        ResourceLocation piel = info != null ? info.getSkinLocation() : jugador != null ? DefaultPlayerSkin.getDefaultSkin(jugador) : DefaultPlayerSkin.getDefaultSkin();
        PlayerFaceRenderer.draw(g, piel, x, y, lado);
    }

    /** Lo que se escribe de un rango junto al nombre: su etiqueta, o su nombre si no tiene; «Sin rango» si no hay. */
    public static String textoEtiqueta(Rango r) {
        return r == null ? I18n.get("panel.nova3.sin_rango") : r.etiqueta().isEmpty() ? r.nombre() : r.etiqueta();
    }

    /** El color con que se escribe eso: el del chat si tiene etiqueta. */
    public static int colorEtiqueta(Rango r) {
        return r == null ? APAGADO : r.etiqueta().isEmpty() ? GRIS : color(r.color());
    }

    /**
     * Una lista de vanilla (la de «Seleccionar mundo») colocada en un hueco: filas con el recuadro del elegido y la
     * barra de desplazar a la derecha. La tierra de detrás la pone el panel.
     */
    public static class Lista extends ObjectSelectionList<Fila> {

        public Lista(int x, int y, int ancho, int alto, int altoFila) {
            super(Minecraft.getInstance(), ancho, y + alto, y, y + alto, altoFila);
            setLeftPos(x);
            setRenderBackground(false);
            setRenderTopAndBottom(false);
        }

        /** Cambia las filas, dejando elegida la que tenga esa clave (o ninguna) y el desplazamiento como estaba. */
        public void poner(List<Fila> filas, Object elegida) {
            double antes = getScrollAmount();
            replaceEntries(filas);
            elegir(elegida);
            setScrollAmount(antes);
        }

        /** Se queda desplazada como estaba la lista a la que sustituye (al rehacer la vista). */
        public void seguir(Lista anterior) {
            if (anterior != null) setScrollAmount(anterior.getScrollAmount());
        }

        /** Deja elegida la fila con esa clave (null: ninguna). */
        public void elegir(Object clave) {
            Fila suya = null;
            for (Fila f : children())
                if (clave != null && Objects.equals(f.clave, clave)) suya = f;
            setSelected(suya);
        }

        /** Mueve la lista lo justo para que se vea la fila elegida. */
        public void verElegida() {
            if (getSelected() != null) ensureVisible(getSelected());
        }

        @Override
        public int getRowWidth() {
            return width - 14;
        }

        @Override
        protected int getScrollbarPosition() {
            return x1 - 6;
        }

        public int izquierda() {
            return x0;
        }

        public int arriba() {
            return y0;
        }

        public int abajo() {
            return y1;
        }
    }

    /** Una fila de una {@link Lista}: cómo se dibuja y qué hace al pulsarla. */
    public static class Fila extends ObjectSelectionList.Entry<Fila> {

        public interface Pintar {
            /** Dibuja la fila en su hueco ({@code x}, {@code y}, {@code ancho}, {@code alto}). */
            void pintar(GuiGraphics g, int x, int y, int ancho, int alto, int mx, int my, boolean encima);
        }

        public interface Pulsar {
            /** Se ha pulsado la fila en ({@code mx}, {@code my}); {@code x}, {@code y} y {@code ancho} son su hueco. */
            void pulsar(double mx, double my, int x, int y, int ancho);
        }

        final Object clave;
        private final Component narracion;
        private final Pintar pintar;
        private final Pulsar pulsar;
        private int x, y, ancho;

        /**
         * @param clave  con qué se reconoce (para dejarla elegida)
         * @param texto  lo que lee el narrador
         * @param pulsar qué hace al pulsarla, o null si no se puede pulsar
         */
        public Fila(Object clave, Component texto, Pintar pintar, Pulsar pulsar) {
            this.clave = clave;
            this.narracion = texto;
            this.pintar = pintar;
            this.pulsar = pulsar;
        }

        @Override
        public void render(GuiGraphics g, int indice, int arriba, int izquierda, int ancho, int alto, int mx, int my, boolean encima, float parcial) {
            this.x = izquierda;
            this.y = arriba;
            this.ancho = ancho;
            pintar.pintar(g, izquierda, arriba, ancho, alto, mx, my, encima);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int boton) {
            if (boton != 0 || pulsar == null) return false;
            pulsar.pulsar(mx, my, x, y, ancho);
            return true;
        }

        @Override
        public Component getNarration() {
            return Component.translatable("narrator.select", narracion);
        }
    }
}
