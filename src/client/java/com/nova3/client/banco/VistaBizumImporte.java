package com.nova3.client.banco;

import com.nova3.banco.Resultado;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.CampoTexto;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Contacto;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Bizum, segundo paso: cuánto y con qué concepto. El importe se teclea en la pantalla o con el teclado; enviar pide
 * confirmación (hay que tocar dos veces) y lo que pasa lo dice el servidor.
 */
public class VistaBizumImporte extends Vista {

    private enum Paso { ESCRIBIENDO, CONFIRMANDO, ENVIANDO, HECHO }

    private static final int PERSONA_Y = ARRIBA + 2, IMPORTE_Y = ARRIBA + 32, PISTA_Y = ARRIBA + 53, CONCEPTO_Y = ARRIBA + 65,
            TECLAS_Y = ARRIBA + 84, TECLA_W = 38, TECLA_H = 16, HUECO = 3, ENVIAR_Y = ARRIBA + 162, ENVIAR_H = 18;
    /** Las teclas, por filas; «C» lo borra todo y «<» borra una cifra. */
    private static final String TECLAS = "123456789C0<";
    private static final int MAX_CIFRAS = 9;

    private final Contacto aQuien;
    private final CampoTexto concepto;
    private long importe;
    private Paso paso = Paso.ESCRIBIENDO;
    /** Lo que dijo el servidor del último intento, si salió mal. */
    private Resultado error;
    private int resultadosVistos, espera;

    public VistaBizumImporte(Contacto aQuien) {
        this.aQuien = aQuien;
        this.concepto = new CampoTexto(BancoCliente.maxConcepto, I18n.get("banco.nova3.bizum.concepto"));
    }

    @Override
    public Component titulo() {
        return Component.translatable("banco.nova3.bizum");
    }

    @Override
    public void tic() {
        concepto.tic();
        if (paso != Paso.ENVIANDO) return;
        if (BancoCliente.resultados != resultadosVistos) {
            Resultado r = BancoCliente.ultimoResultado;
            paso = r.bien() ? Paso.HECHO : Paso.ESCRIBIENDO;
            error = r.bien() ? null : r;
        } else if (--espera <= 0) {
            // el servidor no contesta (no debería pasar): se puede volver a intentar
            paso = Paso.ESCRIBIENDO;
        }
    }

    /** Por qué no se puede enviar ahora mismo lo que hay escrito, o null si se puede. */
    private Resultado pega() {
        if (importe <= 0) return Resultado.IMPORTE;
        if (importe > BancoCliente.maxBizum) return Resultado.TOPE;
        if (importe > BancoCliente.saldo) return Resultado.SIN_SALDO;
        if (importe > BancoCliente.quedaHoy) return Resultado.TOPE_DIARIO;
        return null;
    }

    private static String texto(Resultado r) {
        return switch (r) {
            case TOPE -> I18n.get("banco.nova3.resultado.tope", BancoUi.importe(BancoCliente.maxBizum));
            case TOPE_DIARIO -> I18n.get("banco.nova3.resultado.tope_diario", BancoUi.importe(BancoCliente.quedaHoy));
            default -> I18n.get("banco.nova3.resultado." + r.name().toLowerCase(java.util.Locale.ROOT));
        };
    }

    private static int teclaX(int i) {
        return (W - 3 * TECLA_W - 2 * HUECO) / 2 + (i % 3) * (TECLA_W + HUECO);
    }

    private static int teclaY(int i) {
        return TECLAS_Y + (i / 3) * (TECLA_H + HUECO);
    }

    private void pulsar(char tecla) {
        if (paso != Paso.ESCRIBIENDO && paso != Paso.CONFIRMANDO) return;
        paso = Paso.ESCRIBIENDO;
        error = null;
        if (tecla == 'C') importe = 0;
        else if (tecla == '<') importe /= 10;
        else if (tecla >= '0' && tecla <= '9' && Long.toString(importe).length() < MAX_CIFRAS) importe = importe * 10 + (tecla - '0');
    }

    private void enviar() {
        if (paso == Paso.ESCRIBIENDO) {
            if (pega() != null) return;
            paso = Paso.CONFIRMANDO;
            concepto.foco = false;
        } else if (paso == Paso.CONFIRMANDO) {
            paso = Paso.ENVIANDO;
            resultadosVistos = BancoCliente.resultados;
            espera = 100;
            BancoCliente.bizum(aQuien.id(), importe, concepto.texto().trim());
        }
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        if (paso == Paso.HECHO) {
            dibujarHecho(g, mx, my);
            return;
        }
        Gente.fila(g, aQuien.nombre(), false, VistaBizum.estado(aQuien), aQuien.conectado() ? Ui.ACENTO : Ui.TEXTO2, PERSONA_Y, W - 34, false);

        String cifras = BancoUi.importe(importe);
        int escala = BancoUi.escalaQueCabe(cifras, W - 16, 2);
        BancoUi.importeCentrado(g, cifras, W / 2, IMPORTE_Y + (escala == 2 ? 0 : 4), escala, importe > 0 ? Ui.TEXTO : BancoUi.APAGADO);
        Resultado pega = error != null ? error : importe > 0 ? pega() : null;
        if (pega != null) Ui.centrado(g, Ui.cortar(texto(pega), W - 8), W / 2, PISTA_Y, Ui.ROJO);
        else Ui.miniCentrado(g, Ui.cortarMini(I18n.get("banco.nova3.bizum.tienes", BancoUi.importe(BancoCliente.saldo)), W - 12), W / 2, PISTA_Y + 2, Ui.TEXTO2);

        concepto.dibujar(g, 6, CONCEPTO_Y, W - 12, 15);

        for (int i = 0; i < TECLAS.length(); i++) {
            int x = teclaX(i), y = teclaY(i);
            boolean encima = Ui.dentro(mx, my, x, y, TECLA_W, TECLA_H);
            Ui.redondo(g, x, y, TECLA_W, TECLA_H, 4, encima ? BancoUi.TECLA_ENCIMA : BancoUi.TECLA);
            char t = TECLAS.charAt(i);
            if (t == '<') Ui.glifo(g, BancoUi.G_BORRAR, x + TECLA_W / 2 - 4, y + 4, Ui.TEXTO);
            else Ui.centrado(g, String.valueOf(t), x + TECLA_W / 2, y + 4, t == 'C' ? Ui.AMARILLO : Ui.TEXTO);
        }

        boolean sePuede = pega() == null, encima = Ui.dentro(mx, my, 6, ENVIAR_Y, W - 12, ENVIAR_H);
        int fondo = !sePuede ? Ui.LINEA : paso == Paso.ESCRIBIENDO ? Ui.ACENTO : Ui.AMARILLO;
        String rotulo = switch (paso) {
            case CONFIRMANDO -> I18n.get("banco.nova3.bizum.confirmar");
            case ENVIANDO -> "...";
            default -> I18n.get("banco.nova3.bizum.enviar");
        };
        BancoUi.boton(g, 6, ENVIAR_Y, W - 12, ENVIAR_H, rotulo, encima && sePuede ? BancoUi.aclarar(fondo) : fondo, sePuede ? BancoUi.OSCURO : BancoUi.APAGADO);
    }

    private void dibujarHecho(GuiGraphics g, int mx, int my) {
        Ui.circulo(g, W / 2, ARRIBA + 40, 16, Ui.ACENTO);
        Ui.glifo(g, Ui.G_OK, W / 2 - 4, ARRIBA + 36, BancoUi.OSCURO);
        Ui.centrado(g, I18n.get("banco.nova3.bizum.enviado"), W / 2, ARRIBA + 66, Ui.TEXTO);
        String cifras = BancoUi.importe(importe);
        BancoUi.importeCentrado(g, cifras, W / 2, ARRIBA + 84, BancoUi.escalaQueCabe(cifras, W - 16, 2), Ui.TEXTO);
        Ui.centrado(g, Ui.cortar(I18n.get("banco.nova3.bizum.para", aQuien.nombre()), W - 12), W / 2, ARRIBA + 108, Ui.TEXTO2);
        if (!concepto.texto().isBlank()) Ui.centrado(g, Ui.cortar("«" + concepto.texto().trim() + "»", W - 12), W / 2, ARRIBA + 120, Ui.TEXTO2);
        boolean encima = Ui.dentro(mx, my, 6, ENVIAR_Y, W - 12, ENVIAR_H);
        BancoUi.boton(g, 6, ENVIAR_Y, W - 12, ENVIAR_H, I18n.get("banco.nova3.bizum.listo"), encima ? BancoUi.TECLA_ENCIMA : BancoUi.TECLA, Ui.TEXTO);
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (paso == Paso.HECHO) {
            if (!Ui.dentro(mx, my, 6, ENVIAR_Y, W - 12, ENVIAR_H)) return false;
            Ui.clic();
            movil.atras();
            return true;
        }
        if (paso == Paso.ENVIANDO) return true;
        if (Ui.dentro(mx, my, 6, ENVIAR_Y, W - 12, ENVIAR_H)) {
            if (pega() == null) Ui.clic();
            enviar();
            return true;
        }
        // cualquier otro toque deshace la confirmación
        if (paso == Paso.CONFIRMANDO) paso = Paso.ESCRIBIENDO;
        concepto.foco = Ui.dentro(mx, my, 6, CONCEPTO_Y, W - 12, 15);
        if (concepto.foco) return true;
        for (int i = 0; i < TECLAS.length(); i++)
            if (Ui.dentro(mx, my, teclaX(i), teclaY(i), TECLA_W, TECLA_H)) {
                Ui.clic();
                pulsar(TECLAS.charAt(i));
                return true;
            }
        return false;
    }

    @Override
    public boolean tecla(int codigo, int escaneo, int modificadores) {
        if (paso == Paso.HECHO || paso == Paso.ENVIANDO) return false;
        if (codigo == GLFW.GLFW_KEY_ENTER || codigo == GLFW.GLFW_KEY_KP_ENTER) {
            enviar();
            return true;
        }
        if (concepto.foco) return concepto.tecla(codigo);
        if (codigo == GLFW.GLFW_KEY_BACKSPACE) {
            pulsar('<');
            return true;
        }
        return false;
    }

    @Override
    public boolean letra(char letra, int modificadores) {
        if (paso == Paso.HECHO || paso == Paso.ENVIANDO) return false;
        if (concepto.foco) {
            if (paso == Paso.CONFIRMANDO) paso = Paso.ESCRIBIENDO;
            return concepto.letra(letra);
        }
        if (letra >= '0' && letra <= '9') {
            pulsar(letra);
            return true;
        }
        return false;
    }

    @Override
    public boolean escribiendo() {
        return concepto.foco && (paso == Paso.ESCRIBIENDO || paso == Paso.CONFIRMANDO);
    }
}
