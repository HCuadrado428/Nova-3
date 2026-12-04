package com.nova3.client.movil.chats;

import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.CampoTexto;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.chats.Contacto;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Crear un grupo: se le pone nombre y se elige gente de la agenda. */
public class VistaNuevoGrupo extends Vista {

    private static final int CAMPO_Y = ARRIBA + 5, LISTA_Y = ARRIBA + 39, BOTON_Y = H - ABAJO - 20;

    private final CampoTexto nombre = new CampoTexto(Chats.MAX_NOMBRE_GRUPO, I18n.get("movil.nova3.chats.nombre_grupo"));
    private final Lista lista = new Lista();
    private final Set<UUID> elegidos = new LinkedHashSet<>();
    private List<Contacto> gente = List.of();
    private boolean esperando;
    private int esperaTics;
    private int tics;

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.chats.nuevo_grupo");
    }

    @Override
    public void alAbrir() {
        nombre.foco = true;
        ChatsCliente.porAbrir = -1;
        ChatsCliente.pedirAgenda();
    }

    @Override
    public void tic() {
        nombre.tic();
        if (++tics % 40 == 0) ChatsCliente.pedirAgenda();
        // si el servidor no crea el grupo (no se puede con nadie de los elegidos, o ya tienes demasiados), se deja volver a intentarlo
        if (esperando && ++esperaTics > 40) esperando = false;
        if (esperando && ChatsCliente.porAbrir >= 0) {
            int id = ChatsCliente.porAbrir;
            ChatsCliente.porAbrir = -1;
            movil.reemplazar(new VistaChat(id));
        }
    }

    /** A cuánta gente se puede elegir: en el grupo cabe también quien lo crea. */
    private static int cupo() {
        return Math.max(1, ChatsCliente.maxGente - 1);
    }

    private boolean listo() {
        return !nombre.texto().isBlank() && !elegidos.isEmpty();
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        gente = new ArrayList<>(ChatsCliente.agenda);
        // quien ya no está en la agenda deja de estar elegido
        elegidos.removeIf(id -> gente.stream().noneMatch(c -> c.id().equals(id)));

        nombre.dibujar(g, 6, CAMPO_Y, W - 12, 16);
        Ui.texto(g, I18n.get("movil.nova3.chats.gente", elegidos.size(), cupo()), 8, CAMPO_Y + 22, Ui.TEXTO2);
        Ui.rect(g, 0, LISTA_Y - 1, W, 1, Ui.LINEA);

        int alto = BOTON_Y - 4 - LISTA_Y;
        if (gente.isEmpty() && ChatsCliente.agendaRecibida)
            Gente.parrafo(g, Component.translatable("movil.nova3.agenda.vacia"), W / 2, LISTA_Y + 30, W - 24, Ui.TEXTO2);
        lista.colocar(0, LISTA_Y, W, alto, gente.size() * Gente.FILA);
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            for (Contacto c : gente) {
                if (y + Gente.FILA >= LISTA_Y && y <= LISTA_Y + alto) {
                    Gente.fila(g, c.nombre(), false, VistaAgenda.estado(c), VistaAgenda.colorEstado(c), y, W - 52, dentro && my >= y && my < y + Gente.FILA);
                    if (elegidos.contains(c.id())) Ui.boton(g, W - 16, y + Gente.FILA / 2, 7, Ui.ACENTO, Ui.G_OK, Ui.BLANCO);
                    else {
                        Ui.circulo(g, W - 16, y + Gente.FILA / 2, 7, 0xFF3A444F);
                        Ui.circulo(g, W - 16, y + Gente.FILA / 2, 6, Ui.FONDO);
                    }
                }
                y += Gente.FILA;
            }
        });

        boolean encima = listo() && Ui.dentro(mx, my, 10, BOTON_Y, W - 20, 16);
        Ui.redondo(g, 10, BOTON_Y, W - 20, 16, 6, !listo() ? Ui.LINEA : encima ? 0xFF4BE093 : Ui.ACENTO);
        Ui.centrado(g, I18n.get("movil.nova3.chats.crear"), W / 2, BOTON_Y + 4, listo() ? 0xFF0B2A1A : Gente.GRIS);
    }

    private void crear() {
        if (!listo() || esperando) return;
        String como = nombre.texto().trim();
        List<UUID> quienes = new ArrayList<>(elegidos);
        ChatsCliente.porAbrir = -1;
        esperando = true;
        esperaTics = 0;
        MovilCliente.accion(Chats.APP.id(), "grupo", b -> {
            b.writeUtf(como);
            b.writeVarInt(quienes.size());
            for (UUID id : quienes) b.writeUUID(id);
        });
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (Ui.dentro(mx, my, 0, CAMPO_Y - 2, W, 20)) {
            nombre.foco = true;
            return true;
        }
        if (Ui.dentro(mx, my, 10, BOTON_Y, W - 20, 16)) {
            if (listo()) Ui.clic();
            crear();
            return true;
        }
        if (!lista.dentro(mx, my)) return false;
        nombre.foco = false;
        int i = (int) Math.floor((my - lista.origenY()) / Gente.FILA);
        if (i < 0 || i >= gente.size()) return true;
        UUID id = gente.get(i).id();
        Ui.clic();
        if (!elegidos.remove(id) && elegidos.size() < cupo()) elegidos.add(id);
        return true;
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
        if (!nombre.foco) return false;
        if (codigo == GLFW.GLFW_KEY_ENTER || codigo == GLFW.GLFW_KEY_KP_ENTER) {
            crear();
            return true;
        }
        return nombre.tecla(codigo);
    }

    @Override
    public boolean letra(char letra, int modificadores) {
        return nombre.letra(letra);
    }

    @Override
    public boolean escribiendo() {
        return nombre.foco;
    }
}
