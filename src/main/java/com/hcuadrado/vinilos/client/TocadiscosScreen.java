package com.hcuadrado.vinilos.client;

import com.hcuadrado.vinilos.Accion;
import com.hcuadrado.vinilos.Album;
import com.hcuadrado.vinilos.Cancion;
import com.hcuadrado.vinilos.TocadiscosBlockEntity;
import com.hcuadrado.vinilos.Vinilos;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

import java.util.Optional;

/** Portada, lista de canciones y mandos. Lee el estado del bloque en cada fotograma. */
public class TocadiscosScreen extends Screen {
    private static final int ANCHO = 248, ALTO = 202;
    private static final int FILA = 12, VISIBLES = 8;
    private static final int LISTA_Y = 72;
    private static final int TEXTO = 0x404040, TENUE = 0x707070;

    private final BlockPos pos;
    private int x0, y0, scroll, sinDisco;
    private ButtonWidget enteroBtn, anteriorBtn, pararBtn, siguienteBtn, sacarBtn;

    public TocadiscosScreen(BlockPos pos) {
        super(Text.translatable("block.vinilos.tocadiscos"));
        this.pos = pos;
    }

    private TocadiscosBlockEntity bloque() {
        return client != null && client.world != null
                && client.world.getBlockEntity(pos) instanceof TocadiscosBlockEntity t ? t : null;
    }

    private Album album() {
        TocadiscosBlockEntity t = bloque();
        return t == null ? null : t.album();
    }

    private void enviar(Accion a, int n) {
        PacketByteBuf b = PacketByteBufs.create();
        b.writeBlockPos(pos);
        b.writeEnumConstant(a);
        b.writeVarInt(n);
        ClientPlayNetworking.send(Vinilos.PAQUETE_ACCION, b);
    }

    private ButtonWidget boton(String clave, Accion a, int x, int y, int ancho) {
        return addDrawableChild(ButtonWidget.builder(Text.translatable(clave), b -> enviar(a, 0))
                .dimensions(x0 + x, y0 + y, ancho, 20).build());
    }

    @Override
    protected void init() {
        x0 = (width - ANCHO) / 2;
        y0 = (height - ALTO) / 2;
        enteroBtn = boton("vinilos.disco_entero", Accion.DISCO_ENTERO, 70, 44, 100);
        sacarBtn = boton("vinilos.sacar", Accion.SACAR, 174, 44, 66);
        anteriorBtn = boton("vinilos.anterior", Accion.ANTERIOR, 8, 174, 74);
        pararBtn = boton("vinilos.parar", Accion.PARAR, 87, 174, 74);
        siguienteBtn = boton("vinilos.siguiente", Accion.SIGUIENTE, 166, 174, 74);
        actualizar();
    }

    private void actualizar() {
        TocadiscosBlockEntity t = bloque();
        Album a = album();
        boolean suena = t != null && t.sonando();
        enteroBtn.active = a != null && a.conAudio() > 0;
        sacarBtn.active = t != null && !t.disco().isEmpty();
        anteriorBtn.active = pararBtn.active = siguienteBtn.active = suena;
    }

    @Override
    public void tick() {
        TocadiscosBlockEntity t = bloque();
        // El disco recién puesto puede tardar un instante en llegar del servidor
        sinDisco = t == null || t.disco().isEmpty() ? sinDisco + 1 : 0;
        if (t == null || sinDisco > 10 || client.player == null
                || client.player.squaredDistanceTo(pos.toCenterPos()) > 64) {
            close();
        }
    }

    private int maxScroll(Album a) {
        return Math.max(0, a.canciones().size() - VISIBLES);
    }

    private int filaEn(double mx, double my) {
        if (mx < x0 + 8 || mx >= x0 + ANCHO - 8 || my < y0 + LISTA_Y || my >= y0 + LISTA_Y + FILA * VISIBLES) return -1;
        return scroll + (int) ((my - y0 - LISTA_Y) / FILA);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        actualizar();
        renderBackground(c);
        panel(c, x0, y0, ANCHO, ALTO);
        super.render(c, mx, my, delta);
        TocadiscosBlockEntity t = bloque();
        if (t == null || t.disco().isEmpty()) return;
        Album a = t.album();
        if (a == null) {
            c.drawText(textRenderer, t.disco().getName(), x0 + 70, y0 + 10, TEXTO, false);
            return;
        }

        hueco(c, x0 + 7, y0 + 7, 58, 58);
        Optional<Identifier> portada = Portadas.de(a);
        if (portada.isPresent()) {
            c.drawTexture(portada.get(), x0 + 8, y0 + 8, 56, 56, 0, 0, 128, 128, 128, 128);
        } else {
            c.fill(x0 + 8, y0 + 8, x0 + 64, y0 + 64, 0xFF000000 | a.color());
            c.fill(x0 + 8, y0 + 8, x0 + 11, y0 + 64, 0x40000000);
            c.getMatrices().push();
            c.getMatrices().translate(x0 + 12, y0 + 12, 0);
            c.getMatrices().scale(3, 3, 1);
            c.drawItem(t.disco(), 0, 0);
            c.getMatrices().pop();
        }
        c.drawText(textRenderer, recortar(a.titulo(), ANCHO - 80), x0 + 71, y0 + 9, TEXTO, false);
        c.drawText(textRenderer, recortar(a.artista(), ANCHO - 80), x0 + 71, y0 + 20, TENUE, false);
        Cancion actual = a.cancion(t.cancion());
        Text estado = actual == null
                ? a.conAudio() == 0 ? Text.translatable("vinilos.falta_audio") : Text.translatable("vinilos.parado")
                : Text.translatable("vinilos.sonando", actual.titulo());
        c.drawText(textRenderer, recortar(estado.getString(), ANCHO - 80), x0 + 71, y0 + 31,
                actual != null ? 0x2E7D32 : a.conAudio() == 0 ? 0xA02020 : TENUE, false);

        scroll = MathHelper.clamp(scroll, 0, maxScroll(a));
        hueco(c, x0 + 7, y0 + LISTA_Y - 1, ANCHO - 14, FILA * VISIBLES + 2);
        int sobre = filaEn(mx, my);
        for (int i = scroll; i < Math.min(a.canciones().size(), scroll + VISIBLES); i++) {
            Cancion s = a.cancion(i);
            int y = y0 + LISTA_Y + (i - scroll) * FILA;
            boolean suena = i == t.cancion();
            if (suena) c.fill(x0 + 8, y, x0 + ANCHO - 8, y + FILA, 0xFF3C6E3F);
            else if (i == sobre && s.tieneAudio()) c.fill(x0 + 8, y, x0 + ANCHO - 8, y + FILA, 0xFF7A7A7A);
            int color = s.tieneAudio() ? 0xFFFFFF : 0x9A9A9A;
            c.drawText(textRenderer, (i + 1) + ".", x0 + 12, y + 2, color, false);
            String der = s.tieneAudio() ? tiempo(s.segundos()) : Text.translatable("vinilos.falta").getString();
            c.drawText(textRenderer, der, x0 + ANCHO - 16 - textRenderer.getWidth(der), y + 2, color, false);
            c.drawText(textRenderer, recortar(s.titulo(), ANCHO - 16 - 27 - 5 - textRenderer.getWidth(der)), x0 + 27, y + 2, color, false);
        }
        int max = maxScroll(a);
        if (max > 0) {
            int alto = FILA * VISIBLES, barra = Math.max(12, alto * VISIBLES / a.canciones().size());
            int by = y0 + LISTA_Y + (alto - barra) * scroll / max;
            c.fill(x0 + ANCHO - 11, by, x0 + ANCHO - 8, by + barra, 0xFFC6C6C6);
        }
        if (actual != null) {
            double seg = Math.min(actual.segundos(), t.transcurrido() / 20.0);
            hueco(c, x0 + 7, y0 + 169, ANCHO - 14, 4);
            c.fill(x0 + 8, y0 + 170, x0 + 8 + (int) ((ANCHO - 16) * seg / actual.segundos()), y0 + 172, 0xFF5FBF63);
        }
    }

    private String recortar(String s, int ancho) {
        if (textRenderer.getWidth(s) <= ancho) return s;
        return textRenderer.trimToWidth(s, ancho - textRenderer.getWidth("...")) + "...";
    }

    private static String tiempo(double seg) {
        int s = (int) Math.round(seg);
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }

    /** Panel gris con borde, como los inventarios del juego. */
    private static void panel(DrawContext c, int x, int y, int w, int h) {
        c.fill(x + 1, y, x + w - 1, y + h, 0xFF000000);
        c.fill(x, y + 1, x + w, y + h - 1, 0xFF000000);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF555555);
        c.fill(x + 1, y + 1, x + w - 3, y + h - 3, 0xFFFFFFFF);
        c.fill(x + 3, y + 3, x + w - 3, y + h - 3, 0xFFC6C6C6);
    }

    private static void hueco(DrawContext c, int x, int y, int w, int h) {
        c.fill(x, y, x + w, y + h, 0xFFFFFFFF);
        c.fill(x, y, x + w - 1, y + h - 1, 0xFF373737);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF4A4A4A);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int boton) {
        if (super.mouseClicked(mx, my, boton)) return true;
        Album a = album();
        int i = filaEn(mx, my);
        Cancion s = a == null || i < 0 ? null : a.cancion(i);
        if (boton != 0 || s == null || !s.tieneAudio()) return false;
        client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1));
        enviar(Accion.CANCION, i);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double cantidad) {
        Album a = album();
        if (a == null) return false;
        scroll = MathHelper.clamp(scroll - (int) Math.signum(cantidad), 0, maxScroll(a));
        return true;
    }

    @Override
    public boolean keyPressed(int tecla, int scan, int mods) {
        if (client.options.inventoryKey.matchesKey(tecla, scan)) {
            close();
            return true;
        }
        return super.keyPressed(tecla, scan, mods);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
