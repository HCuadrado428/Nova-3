package com.nova3.client.prueba;

import com.nova3.admin.reportes.DatosReportes;
import com.nova3.admin.reportes.Reporte;
import com.nova3.admin.reportes.Reportes;
import com.nova3.client.admin.PanelScreen;
import com.nova3.client.admin.reportes.ReportesCliente;
import com.nova3.client.admin.reportes.VistaReportes;
import com.nova3.client.movil.AppCliente;
import com.nova3.client.movil.AppsCliente;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.MovilScreen;
import com.nova3.client.movil.ayuda.AyudaCliente;
import com.nova3.client.movil.ayuda.VistaNuevoReporte;
import com.nova3.config.Config;
import com.nova3.movil.Movil;
import com.nova3.movil.MovilItem;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.fotos.DatosFotos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

import static com.nova3.client.prueba.PruebaCI.enServidor;
import static com.nova3.client.prueba.PruebaCI.paso;
import static com.nova3.client.prueba.PruebaCI.sin;

/**
 * Los pasos de Admins 4 (reportes), capturas 400 a 429. Van en su propia clase y se llaman desde {@link Pasos#definir()}.
 * El jugador de la prueba manda un reporte desde la app Ayuda (con una foto suya); Ana (de mentira) manda otro con foto
 * contra Beto, y al jugador, que es op, le llega el aviso en el chat. Un clic en el aviso abre el panel en ese reporte;
 * desde ahí se atiende y se responde el del jugador, y la respuesta le llega al móvil.
 */
final class PasosReportes {

    private PasosReportes() {}

    private static UUID persona(String nombre) {
        return UUID.nameUUIDFromBytes(("prueba:" + nombre).getBytes());
    }

    private static ServerPlayer deMentira(ServerPlayer sp, String nombre, double dx) {
        ServerPlayer j = net.fabricmc.fabric.api.entity.FakePlayer.get(sp.serverLevel(), new com.mojang.authlib.GameProfile(persona(nombre), nombre));
        if (!Movil.tieneMovil(j)) j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        j.setPos(sp.getX() + dx, sp.getY(), sp.getZ() + 2);
        Agenda.revisar(j);
        return j;
    }

    private static void pulsar(String clave) {
        String texto = Component.translatable(clave).getString();
        for (net.minecraft.client.gui.components.events.GuiEventListener l : Minecraft.getInstance().screen.children())
            if (l instanceof net.minecraft.client.gui.components.AbstractButton b && b.active && b.getMessage().getString().equals(texto)) {
                b.onPress();
                return;
            }
        PruebaCI.comprobar("no hay un botón «" + texto + "» que se pueda pulsar", false);
    }

    private static VistaReportes reportes() {
        if (!(Minecraft.getInstance().screen instanceof PanelScreen p) || !(p.vista() instanceof VistaReportes v))
            throw new IllegalStateException("no está abierta la sección Reportes");
        return v;
    }

    private static MovilScreen movil() {
        if (!(Minecraft.getInstance().screen instanceof MovilScreen m)) throw new IllegalStateException("el móvil no está abierto");
        return m;
    }

    private static void abrirAyuda() {
        MovilCliente.abrir(MovilItem.COLOR_BASE);
        AppCliente app = AppsCliente.activas().stream().filter(a -> a.app().id().equals(Reportes.APP.id())).findFirst()
                .orElseThrow(() -> new IllegalStateException("la app Ayuda no está entre las activas"));
        movil().abrir(app.abrir().get());
    }

    private static volatile String miFoto = "";
    private static volatile long deAna = -1;
    private static long mio = -1;
    private static String esperaAntes = "60";
    private static int escalaAntes;

    static void definir() {
        Minecraft mc = Minecraft.getInstance();
        sin("reportes_preparar", 20, () -> {
            mc.setScreen(null);
            esperaAntes = String.valueOf(Config.SERVIDOR.entero(Reportes.SEGUNDOS_ENTRE));
            // en la prueba no hay que esperar un minuto entre reporte y reporte
            Config.SERVIDOR.fijar(Reportes.SEGUNDOS_ENTRE, "0");
            enServidor(sp -> {
                if (!Movil.tieneMovil(sp)) sp.getInventory().add(new ItemStack(Movil.MOVIL));
                List<DatosFotos.Foto> mias = DatosFotos.de(sp.server).pagina(sp.getUUID(), Long.MAX_VALUE, 1);
                miFoto = mias.isEmpty() ? "" : mias.get(0).id;
                ServerPlayer ana = deMentira(sp, "Ana", 3), beto = deMentira(sp, "Beto", -3);
                // lo que ya había: una pregunta de Beto, ya respondida, y un fallo de Ana sin atender
                Reportes.Resultado r1 = Reportes.crear(beto, Reporte.PREGUNTA, "", "¿Dónde se compra el móvil? No encuentro la tienda", "");
                PruebaCI.comprobar("no se crea la pregunta de Beto: " + r1.error(), r1.reporte() != null);
                PruebaCI.comprobar("no se responde la pregunta de Beto",
                        Reportes.cerrar(sp, r1.reporte().n, "Se hace en la mesa de crafteo: mira la receta en el creativo"));
                Reportes.Resultado r2 = Reportes.crear(ana, Reporte.BUG, "", "El cajero del pueblo no me deja retirar nada", "");
                PruebaCI.comprobar("no se crea el fallo de Ana: " + r2.error(), r2.reporte() != null);
            });
        });

        // la app: vacía, el reporte nuevo relleno y mis reportes
        paso("400_ayuda_vacia", 15, () -> {
            PruebaCI.comprobar("el servidor no ha mandado la app Ayuda", MovilCliente.APPS_ACTIVAS.contains(Reportes.APP.id()));
            abrirAyuda();
        });
        paso("401_ayuda_nuevo", 40, () -> {
            VistaNuevoReporte v = new VistaNuevoReporte();
            movil().abrir(v);
            v.tipo(Reporte.JUGADOR);
            v.quien("Beto");
            v.escribir("Beto me ha encerrado en una caja de cristal al lado del spawn y no puedo salir. Llevo así diez minutos.");
            if (!miFoto.isEmpty()) v.foto(miFoto);
        });
        paso("402_ayuda_mis_reportes", 30, () -> {
            if (!(movil().vista() instanceof VistaNuevoReporte v)) throw new IllegalStateException("no está abierto el reporte nuevo");
            v.enviar();
        });
        sin("reporte_mio", 5, () -> {
            PruebaCI.comprobar("el reporte no ha vuelto a la lista: " + AyudaCliente.error,
                    AyudaCliente.error.isEmpty() && !AyudaCliente.MIS.isEmpty() && AyudaCliente.MIS.get(0).contra().equals("Beto"));
            mio = AyudaCliente.MIS.get(0).n();
            mc.setScreen(null);
        });

        // Ana reporta a Beto con una foto: el aviso en el chat del admin
        paso("403_aviso_en_el_chat", 20, () -> enServidor(sp -> {
            ServerPlayer ana = deMentira(sp, "Ana", 3);
            List<DatosFotos.Foto> suyas = DatosFotos.de(sp.server).pagina(ana.getUUID(), Long.MAX_VALUE, 1);
            PruebaCI.comprobar("Ana no tiene fotos", !suyas.isEmpty());
            Reportes.Resultado r = Reportes.crear(ana, Reporte.JUGADOR, "beto", "Beto me está quemando la casa con mecheros, mira la foto", suyas.get(0).id);
            PruebaCI.comprobar("no se crea el reporte de Ana: " + r.error(), r.reporte() != null);
            deAna = r.reporte().n;
        }));
        paso("404_aviso_chat_abierto", 10, () -> mc.setScreen(new ChatScreen("")));
        // el clic en el aviso: el mismo camino que un clic de verdad (/reportes <n>, que mira el permiso otra vez)
        paso("405_panel_detalle_foto", 60, () -> {
            PruebaCI.comprobar("no se sabe el número del reporte de Ana", deAna > 0);
            mc.screen.handleComponentClicked(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/reportes " + deAna)));
        });
        paso("406_panel_foto_grande", 40, () -> {
            PruebaCI.comprobar("el clic no ha abierto el reporte de Ana", ReportesCliente.detalle != null && ReportesCliente.detalle.n() == deAna);
            PruebaCI.comprobar("la lista no tiene los abiertos", ReportesCliente.LISTA.size() >= 3);
            reportes().fotoGrande(true);
        });
        paso("407_panel_atendido", 15, () -> {
            reportes().fotoGrande(false);
            pulsar("panel.nova3.reportes.atender");
        });

        // el mío: responderlo desde el panel
        paso("408_panel_respuesta_escrita", 15, () -> reportes().abrirReporte(mio));
        sin("escribir_respuesta", 5, () -> reportes().escribir("Ya te hemos sacado. A Beto le hemos congelado un rato; si vuelve a pasar, avisa."));
        paso("409_panel_cerrado", 15, () -> pulsar("panel.nova3.reportes.cerrar"));
        paso("410_panel_filtro_cerrados", 15, () -> {
            PruebaCI.comprobar("no se ha cerrado", ReportesCliente.detalle != null && ReportesCliente.detalle.estado() == Reporte.CERRADO);
            reportes().filtro(Reportes.CERRADOS);
        });

        // la respuesta en el móvil: el cartel y la app
        sin("cerrar_panel", 2, () -> mc.setScreen(null));
        paso("411_respuesta_aviso", 2, () -> enServidor(sp -> {
            // otra respuesta, ahora que no está el panel delante, para ver el cartel
            Reporte r = DatosReportes.de(sp.server).reporte(mio);
            PruebaCI.comprobar("mi reporte no está cerrado", r != null && r.cerrado());
            Reportes.reabrir(sp, mio);
            Reportes.cerrar(sp, mio, "Ya te hemos sacado. A Beto le hemos congelado un rato; si vuelve a pasar, avisa.");
        }));
        paso("412_ayuda_respuesta", 20, () -> {
            PruebaCI.comprobar("no hay número sobre el icono", AyudaCliente.avisos > 0);
            abrirAyuda();
        });
        sin("respuesta_vista", 20, () -> PruebaCI.comprobar("la respuesta no sale en el móvil",
                AyudaCliente.MIS.stream().anyMatch(m -> m.n() == mio && m.estado() == Reporte.CERRADO && m.respuesta().startsWith("Ya te hemos"))));

        // sin móvil: /ayuda
        paso("413_ayuda_comando", 20, () -> {
            mc.setScreen(null);
            mc.player.connection.sendCommand("ayuda Se me ha caído el móvil a la lava, ¿me echáis una mano?");
            mc.setScreen(new ChatScreen(""));
        });
        // con más sitio (escala 2): el mío, cerrado, con la foto y la respuesta
        paso("414_escala2_cerrado", 30, () -> {
            escalaAntes = mc.options.guiScale().get();
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
            PruebaCI.comprobar("no se abre el panel en mi reporte", ReportesCliente.abrir(mio));
            reportes().filtro(Reportes.CERRADOS);
        });
        sin("reportes_fin", 10, () -> {
            mc.setScreen(null);
            mc.options.guiScale().set(escalaAntes);
            mc.resizeDisplay();
            Config.SERVIDOR.fijar(Reportes.SEGUNDOS_ENTRE, esperaAntes);
            enServidor(sp -> PruebaCI.comprobar("/ayuda no ha creado el reporte", DatosReportes.de(sp.server)
                    .cuantos(r -> r.autor.equals(sp.getUUID()) && r.texto.startsWith("Se me ha caído")) == 1));
        });
    }
}
