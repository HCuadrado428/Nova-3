package com.nova3.client.movil.ayuda;

import com.nova3.admin.reportes.Reportes;
import com.nova3.client.movil.AppCliente;
import com.nova3.client.movil.AppsCliente;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.chats.AvisoChat;
import com.nova3.client.movil.ui.Ui;
import com.nova3.registro.Sonidos;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;

import java.util.ArrayList;
import java.util.List;

/**
 * La app Ayuda en el cliente: mis reportes (solo los míos: el servidor no manda otros), cuántas respuestas tengo sin
 * ver y lo que contestó el servidor al último envío. Las pantallas son {@link VistaAyuda} y {@link VistaNuevoReporte}.
 */
public final class AyudaCliente {

    private AyudaCliente() {}

    /** Uno de mis reportes. {@code por}: quién lo atiende o lo atendió ("" si nadie o si fue «el staff»). */
    public record Mio(long n, int tipo, int estado, String contra, String texto, boolean foto, long cuando, String por, String respuesta, boolean visto) {}

    public static final List<Mio> MIS = new ArrayList<>();
    public static boolean misRecibidos;
    /** Cuántas respuestas tengo sin ver (el número sobre el icono). */
    public static int avisos;
    /** Lo que contestó el servidor al último «crear»: la clave del error ("" si fue bien); {@code respuestas} cuenta respuestas. */
    public static String error = "";
    public static long creado;
    public static int respuestas;

    public static void registrar() {
        AppsCliente.registrar(new AppCliente(Reportes.APP, Ui.APP_AYUDA, VistaAyuda::new, () -> avisos));
        String a = Reportes.APP.id();
        MovilCliente.alRecibir(a, "mis", b -> {
            MIS.clear();
            int n = b.readVarInt();
            for (int i = 0; i < n; i++)
                MIS.add(new Mio(b.readVarLong(), b.readVarInt(), b.readVarInt(), b.readUtf(), b.readUtf(), b.readBoolean(), b.readLong(),
                        b.readUtf(), b.readUtf(), b.readBoolean()));
            misRecibidos = true;
        });
        MovilCliente.alRecibir(a, "avisos", b -> avisos = b.readVarInt());
        MovilCliente.alRecibir(a, "resultado", b -> {
            error = b.readUtf();
            creado = b.readVarLong();
            respuestas++;
        });
        // un admin ha respondido: el cartel de arriba y el sonido de mensaje
        MovilCliente.alRecibir(a, "respuesta", b -> {
            long n = b.readVarLong();
            String por = b.readUtf(), texto = b.readUtf();
            String titulo = por.isEmpty() ? I18n.get("movil.nova3.ayuda.respondido_staff") : I18n.get("movil.nova3.ayuda.respondido", por);
            AvisoChat.mostrar(Ui.APP_AYUDA, titulo, "#" + n + " · " + texto);
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(Sonidos.MOVIL_MENSAJE, 1.0F));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(() -> {
            MIS.clear();
            misRecibidos = false;
            avisos = 0;
            error = "";
        }));
    }

    public static void pedir() {
        MovilCliente.accion(Reportes.APP.id(), "pedir", b -> {});
    }

    /** Ya he mirado mis reportes: las respuestas, vistas. */
    public static void visto() {
        MovilCliente.accion(Reportes.APP.id(), "visto", b -> {});
    }
}
