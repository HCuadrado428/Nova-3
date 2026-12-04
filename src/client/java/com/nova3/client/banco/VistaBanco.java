package com.nova3.client.banco;

import com.nova3.banco.Movimiento;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * La app Banco: el saldo en grande, el botón de Bizum y debajo los movimientos, que se van pidiendo por páginas al
 * bajar. Aquí no se toca efectivo: eso es cosa del cajero.
 */
public class VistaBanco extends Vista {

    private static final int TARJETA_Y = ARRIBA + 5, TARJETA_H = 50, BIZUM_Y = TARJETA_Y + TARJETA_H + 5, BIZUM_H = 18,
            ROTULO_Y = BIZUM_Y + BIZUM_H + 8, LISTA_Y = ROTULO_Y + 9, FILA = 26;

    private final Lista lista = new Lista();
    private List<Movimiento> orden = List.of();

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.app.banco");
    }

    @Override
    public void alAbrir() {
        MovilCliente.accion(BancoCliente.app(), "estado", b -> {});
        MovilCliente.accion(BancoCliente.app(), "visto", b -> {});
        BancoCliente.pedirHistorial();
    }

    @Override
    public void tic() {
        // el saldo ha cambiado (un Bizum, el cajero): el historial que se tenía ya no vale
        if (BancoCliente.historialViejo && !BancoCliente.pidiendo()) {
            BancoCliente.pedirHistorial();
            if (BancoCliente.sinVer > 0) MovilCliente.accion(BancoCliente.app(), "visto", b -> {});
        }
        // al llegar abajo se pide la página siguiente (arriba del todo no: la lista aún puede estar sin colocar)
        if (BancoCliente.hayMas && lista.alFinal() && !lista.alPrincipio()) BancoCliente.pedirMas();
    }

    private static void fila(GuiGraphics g, Movimiento m, int y) {
        boolean entra = m.cantidad() >= 0, persona = m.tipo().equals(Movimiento.ENVIADO) || m.tipo().equals(Movimiento.RECIBIDO);
        int cy = y + FILA / 2;
        if (persona) Gente.avatar(g, m.nombre(), false, 15, cy, 9, false);
        else Ui.boton(g, 15, cy, 9, Ui.TARJETA, m.tipo().equals(Movimiento.AJUSTE) ? BancoUi.G_CAMBIO : entra ? BancoUi.G_ENTRA : BancoUi.G_SALE,
                entra ? Ui.ACENTO : Ui.TEXTO2);
        String importe = (entra ? "+" : "-") + BancoUi.importe(Math.abs(m.cantidad()));
        int anchoImporte = BancoUi.anchoImporte(importe, 1);
        BancoUi.importeADerecha(g, importe, W - 7, y + 5, 1, entra ? Ui.ACENTO : Ui.TEXTO);
        Ui.texto(g, Ui.cortar(BancoUi.titulo(m), W - 30 - 7 - anchoImporte - 4), 30, y + 5, Ui.TEXTO);
        String hora = BancoUi.cuando(m.cuando());
        Ui.mini(g, hora, W - 7 - Ui.anchoMini(hora), y + 17, Ui.TEXTO2);
        String debajo = !m.concepto().isEmpty() ? m.concepto()
                : I18n.get(persona ? (entra ? "banco.nova3.mov.recibido" : "banco.nova3.mov.enviado") : "banco.nova3.mov.cajero");
        if (m.tipo().equals(Movimiento.AJUSTE) && m.concepto().isEmpty()) debajo = "";
        Ui.texto(g, Ui.cortar(debajo, W - 30 - 7 - Ui.anchoMini(hora) - 4), 30, y + 15, Ui.TEXTO2);
        Ui.rect(g, 30, y + FILA - 1, W - 30, 1, Ui.LINEA);
    }

    private boolean encimaBizum(double mx, double my) {
        return Ui.dentro(mx, my, 6, BIZUM_Y, W - 12, BIZUM_H);
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        // el saldo, lo más grande que quepa
        Ui.redondo(g, 6, TARJETA_Y, W - 12, TARJETA_H, 6, Ui.TARJETA);
        Ui.miniCentrado(g, I18n.get("banco.nova3.saldo"), W / 2, TARJETA_Y + 7, Ui.TEXTO2);
        String saldo = BancoUi.importe(BancoCliente.saldo);
        int escala = BancoUi.escalaQueCabe(saldo, W - 24, 2);
        BancoUi.importeCentrado(g, saldo, W / 2, TARJETA_Y + (escala == 2 ? 17 : 21), escala, Ui.TEXTO);
        Ui.miniCentrado(g, Ui.cortarMini(I18n.get("banco.nova3.queda_hoy", BancoUi.importe(BancoCliente.quedaHoy)), W - 20), W / 2, TARJETA_Y + 39, Ui.TEXTO2);

        boolean encima = encimaBizum(mx, my);
        Ui.redondo(g, 6, BIZUM_Y, W - 12, BIZUM_H, 6, encima ? BancoUi.aclarar(Ui.ACENTO) : Ui.ACENTO);
        String bizum = I18n.get("banco.nova3.bizum.hacer");
        int ancho = Ui.ancho(bizum) + 13;
        Ui.glifo(g, Ui.G_ENVIAR, W / 2 - ancho / 2, BIZUM_Y + 5, BancoUi.OSCURO);
        Ui.texto(g, bizum, W / 2 - ancho / 2 + 13, BIZUM_Y + 5, BancoUi.OSCURO);

        Ui.mini(g, I18n.get("banco.nova3.movimientos"), 8, ROTULO_Y, Ui.TEXTO2);
        orden = new ArrayList<>(BancoCliente.MOVIMIENTOS.values());
        int alto = H - ABAJO - LISTA_Y;
        if (orden.isEmpty()) {
            if (BancoCliente.historialRecibido)
                Gente.parrafo(g, Component.translatable("banco.nova3.sin_movimientos"), W / 2, LISTA_Y + 22, W - 24, Ui.TEXTO2);
            return;
        }
        lista.colocar(0, LISTA_Y, W, alto, orden.size() * FILA + (BancoCliente.hayMas ? 12 : 0));
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            for (Movimiento m : orden) {
                if (y + FILA >= LISTA_Y && y <= LISTA_Y + alto) fila(g, m, y);
                y += FILA;
            }
            if (BancoCliente.hayMas) Ui.miniCentrado(g, "...", W / 2, y + 3, Ui.TEXTO2);
        });
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (encimaBizum(mx, my)) {
            Ui.clic();
            movil.abrir(new VistaBizum());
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
}
