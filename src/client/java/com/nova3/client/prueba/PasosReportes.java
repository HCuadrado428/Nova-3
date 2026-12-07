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
import com.nova3.movil.fotos.Fotos;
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
 * Los pasos de Admins 4 (reportes), capturas 400 a 429. Al final, reportes de 300 letras (y respuestas de 300) a escala 3
 * y 2, la foto que su autor borró y «Atender» uno que atiende otro admin. Van en su propia clase y se llaman desde {@link Pasos#definir()}.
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
    private static volatile long largoCerrado = -1, largoAbierto = -1;
    /** Un texto y una respuesta de 300 letras justas (lo más largo que se deja). */
    private static final String TEXTO_LARGO = "Beto lleva toda la tarde siguiéndome por el pueblo: me rompe los cultivos, me quita las "
            + "zanahorias del cofre de la granja, se ríe en el chat y cuando le digo que pare me encierra en una caja de cristal al lado "
            + "del spawn. Ya van tres veces hoy y no sé qué hacer, venid a verlo cuando podáis. Gracias.";
    private static final String RESPUESTA_LARGA = "Hemos mirado lo que ha pasado: Beto estuvo rompiendo tus cultivos y quitándote cosas de "
            + "la granja. Le hemos congelado un rato, te hemos devuelto las zanahorias al cofre y le hemos avisado de que si vuelve a "
            + "encerrarte se queda sin móvil una semana. Si vuelve a pasar, manda otro reporte con una foto.";

    /** Ese texto, con 300 letras justas (lo más largo que se deja). */
    private static String largo(String t) {
        StringBuilder b = new StringBuilder(t);
        while (b.length() < Reportes.MAX_TEXTO) b.append(" Más.");
        return b.substring(0, Reportes.MAX_TEXTO).strip();
    }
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

        // textos largos (300 letras de texto y 300 de respuesta) a escala 3 y 2: se leen enteros desplazando la zona
        sin("reportes_largos", 20, () -> enServidor(sp -> {
            ServerPlayer ana = deMentira(sp, "Ana", 3);
            List<DatosFotos.Foto> suyas = DatosFotos.de(sp.server).pagina(ana.getUUID(), Long.MAX_VALUE, 1);
            PruebaCI.comprobar("Ana no tiene fotos", !suyas.isEmpty());
            DatosFotos.Foto c1, c2;
            try {
                // copias de una foto suya, para poder borrar una sin tocar las de los otros pasos
                byte[] jpeg = java.nio.file.Files.readAllBytes(DatosFotos.carpeta(sp.server).resolve(suyas.get(0).id + ".jpg"));
                c1 = Fotos.guardarYa(sp.server, ana.getUUID(), jpeg);
                c2 = Fotos.guardarYa(sp.server, ana.getUUID(), jpeg);
            } catch (Exception e) {
                throw new IllegalStateException("no se puede copiar la foto de Ana: " + e);
            }
            Reportes.Resultado r1 = Reportes.crear(ana, Reporte.JUGADOR, "beto", largo(TEXTO_LARGO), c1.id);
            PruebaCI.comprobar("no se crea el reporte largo: " + r1.error(), r1.reporte() != null);
            largoCerrado = r1.reporte().n;
            PruebaCI.comprobar("no se cierra el reporte largo", Reportes.cerrar(sp, largoCerrado, largo(RESPUESTA_LARGA)));
            Reportes.Resultado r2 = Reportes.crear(ana, Reporte.BUG, "", largo(TEXTO_LARGO), c2.id);
            PruebaCI.comprobar("no se crea el segundo reporte largo: " + r2.error(), r2.reporte() != null);
            largoAbierto = r2.reporte().n;
            // Ana borra de su galería la foto del abierto: se conserva para los admins
            PruebaCI.comprobar("Ana no puede borrar su foto", Fotos.borrar(ana, c2.id));
            PruebaCI.comprobar("el reporte no sabe que la foto se ha borrado", r2.reporte().fotoBorrada);
        }));
        paso("415_escala3_largo_arriba", 40, () -> {
            mc.setScreen(null);
            mc.options.guiScale().set(3);
            mc.resizeDisplay();
            PruebaCI.comprobar("no se abre el panel en el reporte largo", ReportesCliente.abrir(largoCerrado));
            reportes().filtro(Reportes.CERRADOS);
        });
        paso("416_escala3_largo_medio", 5, () -> {
            PruebaCI.comprobar("no ha llegado el reporte largo", ReportesCliente.detalle != null && ReportesCliente.detalle.n() == largoCerrado
                    && ReportesCliente.detalle.texto().length() >= 290 && ReportesCliente.detalle.respuesta().length() >= 290);
            reportes().desplazarTexto(0.5);
        });
        paso("417_escala3_largo_abajo", 5, () -> reportes().desplazarTexto(1));
        paso("418_escala2_largo_arriba", 30, () -> {
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
            reportes().desplazarTexto(0);
        });
        paso("419_escala2_largo_abajo", 5, () -> reportes().desplazarTexto(1));
        // el abierto, a escala 3: la foto que el autor borró sigue ahí, y la caja de la respuesta
        paso("420_escala3_foto_borrada", 40, () -> {
            mc.options.guiScale().set(3);
            mc.resizeDisplay();
            reportes().filtro(Reportes.ABIERTOS);
            reportes().abrirReporte(largoAbierto);
        });
        // lo atiende otro admin: «Atender» pregunta antes de quitárselo
        sin("lo_atiende_otro", 20, () -> enServidor(sp -> {
            Reporte r = DatosReportes.de(sp.server).reporte(largoAbierto);
            r.estado = Reporte.ATENDIENDO;
            r.atiende = persona("Carla");
            r.atiendeNombre = "Carla";
            DatosReportes.de(sp.server).cambiado();
        }));
        sin("pedir_otra_vez", 20, () -> ReportesCliente.pedirReporte(largoAbierto));
        paso("421_atender_seguro", 10, () -> {
            PruebaCI.comprobar("no sale que lo atiende Carla", ReportesCliente.detalle != null && ReportesCliente.detalle.atiende().equals("Carla"));
            pulsar("panel.nova3.reportes.atender");
        });
        paso("422_atender_quitado", 20, () -> pulsar("panel.nova3.reportes.atender_seguro"));
        sin("quitado_comprobar", 5, () -> PruebaCI.comprobar("no se lo ha quitado a Carla",
                ReportesCliente.detalle != null && ReportesCliente.detalle.atiende().equals(mc.player.getGameProfile().getName())));
        sin("reportes_largos_fin", 5, () -> enServidor(sp -> Reportes.cerrar(sp, largoAbierto, "Visto, gracias")));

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
