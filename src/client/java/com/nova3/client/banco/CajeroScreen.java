package com.nova3.client.banco;

import com.nova3.banco.Banco;
import com.nova3.banco.Cajero;
import com.nova3.banco.CajeroBlock;
import com.nova3.banco.Dinero;
import com.nova3.banco.Resultado;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/**
 * La pantalla del cajero. A la izquierda, el saldo y lo que se lleva encima; a la derecha, el importe, un teclado
 * numérico y los botones de ingresar y retirar. Solo pide: el servidor comprueba cada operación (que se sigue delante
 * del cajero, lo que hay de verdad en el inventario) y contesta con lo que ha hecho y el saldo que queda.
 */
public class CajeroScreen extends Screen {

    private static final int ANCHO = 300, ALTO = 190, CABECERA = 22, IZQ_W = 140, DER_X = 160, DER_W = 130,
            TECLA_W = 42, TECLA_H = 18, HUECO = 2, TECLAS_Y = 60, BOTONES_Y = 142, TODO_Y = 164;
    private static final String TECLAS = "123456789C0<";
    private static final int MAX_CIFRAS = 12;

    private final BlockPos pos;
    private long saldo, importe;
    private int x0, y0;
    /** Lo último que ha dicho el cajero, y de qué color. */
    private String mensaje = "";
    private int colorMensaje = Ui.TEXTO2;
    /** Si se espera la respuesta del servidor (no se manda otra cosa mientras), y cuántos tics se le dan. */
    private int esperando;
    /** Si lo último que se pidió fue ingresar (y no retirar). */
    private boolean ingresando;

    public CajeroScreen(BlockPos pos, long saldo) {
        super(Component.translatable("block.nova3.cajero"));
        this.pos = pos;
        this.saldo = saldo;
    }

    @Override
    protected void init() {
        x0 = (width - ANCHO) / 2;
        y0 = (height - ALTO) / 2;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (esperando > 0) esperando--;
        // lejos del cajero, o sin cajero, no hay pantalla (el servidor tampoco haría nada)
        if (minecraft == null || minecraft.player == null || minecraft.level == null
                || !(minecraft.level.getBlockState(pos).getBlock() instanceof CajeroBlock)
                || minecraft.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > Cajero.ALCANCE * Cajero.ALCANCE) onClose();
    }

    /** El saldo ha cambiado por otro lado (ha llegado un Bizum mientras se miraba el cajero). */
    public void saldo(long nuevo) {
        saldo = nuevo;
    }

    private long encima() {
        return minecraft == null || minecraft.player == null ? 0 : Dinero.enInventario(minecraft.player);
    }

    /** El cajero se abre avisando de por qué no va a dejar mover nada (en creativo, o con el banco cerrado). */
    public void aviso(Resultado r) {
        mensaje = I18n.get("banco.nova3.resultado." + r.name().toLowerCase(Locale.ROOT));
        colorMensaje = Ui.ROJO;
    }

    /** El servidor dice cómo ha acabado lo último que se pidió. */
    public void resultado(Resultado r, long pedido, long hecho, long nuevoSaldo) {
        saldo = nuevoSaldo;
        esperando = 0;
        if (r == Resultado.LEJOS) {
            onClose();
            return;
        }
        if (r == Resultado.HECHO) {
            mensaje = I18n.get(ingresando ? "banco.nova3.cajero.ingresado" : "banco.nova3.cajero.retirado", BancoUi.importe(hecho));
            colorMensaje = Ui.ACENTO;
            importe = 0;
        } else if (r == Resultado.PARCIAL) {
            mensaje = I18n.get("banco.nova3.cajero.parcial", BancoUi.importe(hecho), BancoUi.importe(pedido));
            colorMensaje = Ui.AMARILLO;
            importe = 0;
        } else {
            mensaje = I18n.get("banco.nova3.resultado." + r.name().toLowerCase(Locale.ROOT));
            colorMensaje = Ui.ROJO;
        }
    }

    private void pedir(String accion, Long cuanto) {
        if (esperando > 0) return;
        esperando = 40;
        ingresando = accion.startsWith("ingresar");
        BancoCliente.cajero(accion, pos, cuanto);
    }

    private void pulsar(char tecla) {
        if (tecla == 'C') importe = 0;
        else if (tecla == '<') importe /= 10;
        else if (tecla >= '0' && tecla <= '9' && (importe == 0 || Long.toString(importe).length() < MAX_CIFRAS)) importe = importe * 10 + (tecla - '0');
        importe = Math.min(importe, Banco.SALDO_MAXIMO);
    }

    private int teclaX(int i) {
        return x0 + DER_X + (i % 3) * (TECLA_W + HUECO);
    }

    private int teclaY(int i) {
        return y0 + TECLAS_Y + (i / 3) * (TECLA_H + HUECO);
    }

    private boolean puedeIngresar() {
        return importe > 0 && importe <= encima();
    }

    private boolean puedeRetirar() {
        return importe > 0 && importe <= saldo;
    }

    private void tarjeta(GuiGraphics g, int y, int h, String rotulo) {
        Ui.redondo(g, x0 + 10, y, IZQ_W, h, 5, Ui.TARJETA);
        Ui.mini(g, rotulo, x0 + 18, y + 7, Ui.TEXTO2);
    }

    private void boton(GuiGraphics g, int x, int y, int w, int h, String texto, int fondo, int tinta, boolean activo, int mx, int my) {
        boolean encima = activo && Ui.dentro(mx, my, x, y, w, h);
        BancoUi.boton(g, x, y, w, h, texto, !activo ? Ui.LINEA : encima ? BancoUi.aclarar(fondo) : fondo, activo ? tinta : BancoUi.APAGADO);
    }

    /** Un botón más discreto, con el rótulo en letra pequeña. */
    private void botonMini(GuiGraphics g, int x, int y, int w, int h, String texto, int tinta, boolean activo, int mx, int my) {
        boolean encima = activo && Ui.dentro(mx, my, x, y, w, h);
        Ui.redondo(g, x, y, w, h, 5, !activo ? Ui.LINEA : encima ? BancoUi.TECLA_ENCIMA : BancoUi.TECLA);
        Ui.miniCentrado(g, Ui.cortarMini(texto, w - 4), x + w / 2, y + (h - 5) / 2, activo ? tinta : BancoUi.APAGADO);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float parcial) {
        renderBackground(g);
        // el marco: borde, fondo y cabecera, como el panel
        Ui.redondo(g, x0 - 1, y0 - 1, ANCHO + 2, ALTO + 2, 6, Ui.LINEA);
        Ui.redondo(g, x0, y0, ANCHO, ALTO, 5, Ui.FONDO);
        Ui.redondo(g, x0, y0, ANCHO, CABECERA, 5, Ui.CABECERA);
        Ui.rect(g, x0, y0 + CABECERA - 6, ANCHO, 6, Ui.CABECERA);
        Ui.rect(g, x0, y0 + CABECERA, ANCHO, 1, Ui.LINEA);
        BancoUi.gema(g, x0 + 9, y0 + 7, 1);
        Ui.texto(g, title, x0 + 21, y0 + 7, Ui.TEXTO);
        String marca = I18n.get("banco.nova3.cajero.marca");
        Ui.mini(g, marca, x0 + ANCHO - 10 - Ui.anchoMini(marca), y0 + 9, BancoUi.APAGADO);

        // izquierda: lo que hay en el banco y lo que se lleva encima
        tarjeta(g, y0 + 30, 48, I18n.get("banco.nova3.saldo"));
        String suSaldo = BancoUi.importe(saldo);
        int escala = BancoUi.escalaQueCabe(suSaldo, IZQ_W - 16, 2);
        BancoUi.importe(g, suSaldo, x0 + 18, y0 + (escala == 2 ? 49 : 53), escala, Ui.TEXTO);

        tarjeta(g, y0 + 83, 44, I18n.get("banco.nova3.cajero.encima"));
        long sueltas = minecraft.player == null ? 0 : Dinero.sueltas(minecraft.player), bloques = minecraft.player == null ? 0 : Dinero.bloques(minecraft.player);
        BancoUi.importe(g, BancoUi.importe(encima()), x0 + 18, y0 + 100, 1, Ui.TEXTO);
        Ui.mini(g, Ui.cortarMini(I18n.get("banco.nova3.cajero.desglose", bloques, sueltas), IZQ_W - 16), x0 + 18, y0 + 114, Ui.TEXTO2);

        int ym = y0 + 134;
        String texto = mensaje.isEmpty() ? I18n.get("banco.nova3.cajero.ayuda") : mensaje;
        int lineas = 0;
        for (FormattedCharSequence linea : font.split(Component.literal(texto), IZQ_W - 4)) {
            if (++lineas > 4) break;
            g.drawString(font, linea, x0 + 12, ym, mensaje.isEmpty() ? BancoUi.APAGADO : colorMensaje, false);
            ym += 10;
        }

        // derecha: el importe, las teclas y los botones
        Ui.redondo(g, x0 + DER_X, y0 + 30, DER_W, 26, 4, BancoUi.OSCURO);
        String cifras = BancoUi.importe(importe);
        int e = BancoUi.escalaQueCabe(cifras, DER_W - 12, 2);
        BancoUi.importeADerecha(g, cifras, x0 + DER_X + DER_W - 6, y0 + (e == 2 ? 35 : 39), e, importe > 0 ? Ui.TEXTO : BancoUi.APAGADO);
        for (int i = 0; i < TECLAS.length(); i++) {
            int x = teclaX(i), y = teclaY(i);
            Ui.redondo(g, x, y, TECLA_W, TECLA_H, 4, Ui.dentro(mx, my, x, y, TECLA_W, TECLA_H) ? BancoUi.TECLA_ENCIMA : BancoUi.TECLA);
            char t = TECLAS.charAt(i);
            if (t == '<') Ui.glifo(g, BancoUi.G_BORRAR, x + TECLA_W / 2 - 4, y + 5, Ui.TEXTO);
            else Ui.centrado(g, String.valueOf(t), x + TECLA_W / 2, y + 5, t == 'C' ? Ui.AMARILLO : Ui.TEXTO);
        }
        int medio = (DER_W - HUECO) / 2, bx = x0 + DER_X, bx2 = bx + medio + HUECO;
        boton(g, bx, y0 + BOTONES_Y, medio, 20, I18n.get("banco.nova3.cajero.ingresar"), Ui.ACENTO, BancoUi.OSCURO, puedeIngresar(), mx, my);
        boton(g, bx2, y0 + BOTONES_Y, medio, 20, I18n.get("banco.nova3.cajero.retirar"), Ui.AZUL, BancoUi.OSCURO, puedeRetirar(), mx, my);
        botonMini(g, bx, y0 + TODO_Y, medio, 16, I18n.get("banco.nova3.cajero.ingresar_todo"), Ui.ACENTO, encima() > 0, mx, my);
        botonMini(g, bx2, y0 + TODO_Y, medio, 16, I18n.get("banco.nova3.cajero.retirar_todo"), Ui.AZUL, saldo > 0, mx, my);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int boton) {
        for (int i = 0; i < TECLAS.length(); i++)
            if (Ui.dentro(mx, my, teclaX(i), teclaY(i), TECLA_W, TECLA_H)) {
                Ui.clic();
                pulsar(TECLAS.charAt(i));
                return true;
            }
        int medio = (DER_W - HUECO) / 2, bx = x0 + DER_X, bx2 = bx + medio + HUECO;
        if (Ui.dentro(mx, my, bx, y0 + BOTONES_Y, medio, 20) && puedeIngresar()) return hacer("ingresar", importe);
        if (Ui.dentro(mx, my, bx2, y0 + BOTONES_Y, medio, 20) && puedeRetirar()) return hacer("retirar", importe);
        if (Ui.dentro(mx, my, bx, y0 + TODO_Y, medio, 16) && encima() > 0) return hacer("ingresar_todo", null);
        if (Ui.dentro(mx, my, bx2, y0 + TODO_Y, medio, 16) && saldo > 0) return hacer("retirar_todo", null);
        return super.mouseClicked(mx, my, boton);
    }

    private boolean hacer(String accion, Long cuanto) {
        Ui.clic();
        pedir(accion, cuanto);
        return true;
    }

    @Override
    public boolean keyPressed(int codigo, int escaneo, int modificadores) {
        if (codigo == GLFW.GLFW_KEY_BACKSPACE) {
            pulsar('<');
            return true;
        }
        if (codigo == GLFW.GLFW_KEY_DELETE) {
            pulsar('C');
            return true;
        }
        // la tecla del inventario cierra, como en un cofre
        if (minecraft != null && minecraft.options.keyInventory.matches(codigo, escaneo)) {
            onClose();
            return true;
        }
        return super.keyPressed(codigo, escaneo, modificadores);
    }

    @Override
    public boolean charTyped(char letra, int modificadores) {
        if (letra >= '0' && letra <= '9') {
            pulsar(letra);
            return true;
        }
        return false;
    }
}
