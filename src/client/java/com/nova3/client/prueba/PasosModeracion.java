package com.nova3.client.prueba;

import com.nova3.admin.moderar.DatosModeracion;
import com.nova3.admin.moderar.Moderacion;
import com.nova3.admin.moderar.Moderar;
import com.nova3.client.admin.PanelCliente;
import com.nova3.admin.Seccion;
import com.nova3.client.admin.PanelScreen;
import com.nova3.client.admin.SeccionCliente;
import com.nova3.client.admin.SeccionesCliente;
import com.nova3.client.admin.VistaPanel;
import com.nova3.client.admin.moderar.ModeracionCliente;
import com.nova3.client.admin.moderar.VistaModerar;
import com.nova3.client.admin.moderar.VistaMoviles;
import com.nova3.client.movil.MovilCliente;
import com.nova3.movil.Movil;
import com.nova3.movil.MovilItem;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.Chat;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.fotos.DatosFotos;
import com.nova3.movil.fotos.Fotos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

import static com.nova3.client.prueba.PruebaCI.enServidor;
import static com.nova3.client.prueba.PruebaCI.paso;
import static com.nova3.client.prueba.PruebaCI.sin;

/**
 * Los pasos de Admins 3 (moderación desde el panel), capturas 240 a 269. Van en su propia clase y se llaman desde
 * {@link Pasos#definir()}. Se modera a la gente de mentira de los pasos anteriores (Ana y Beto, que «están conectados»
 * para el servidor): a Beto se le congela y silencia, a Ana se le mira todo.
 */
final class PasosModeracion {

    private PasosModeracion() {}

    private static UUID persona(String nombre) {
        return UUID.nameUUIDFromBytes(("prueba:" + nombre).getBytes());
    }

    private static final UUID ANA = persona("Ana"), BETO = persona("Beto");

    private static ServerPlayer deMentira(ServerPlayer sp, String nombre) {
        ServerPlayer j = net.fabricmc.fabric.api.entity.FakePlayer.get(sp.serverLevel(), new com.mojang.authlib.GameProfile(persona(nombre), nombre));
        if (!Movil.tieneMovil(j)) j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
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

    private static void escala(int cual) {
        Minecraft mc = Minecraft.getInstance();
        mc.options.guiScale().set(cual);
        mc.resizeDisplay();
    }

    private static VistaModerar moderar() {
        if (!(Minecraft.getInstance().screen instanceof PanelScreen p) || !(p.vista() instanceof VistaModerar v))
            throw new IllegalStateException("no está abierta la sección Moderar");
        return v;
    }

    private static VistaMoviles moviles() {
        if (!(Minecraft.getInstance().screen instanceof PanelScreen p) || !(p.vista() instanceof VistaMoviles v))
            throw new IllegalStateException("no está abierta la sección Móvil");
        return v;
    }

    /** Una sección de mentira, solo de este cliente, para ver cómo caben ocho pestañas (sin traducción: un nombre largo). */
    private static final String OCTAVA = "prueba_octava_seccion";
    private static boolean octavaRegistrada;

    private static String fotoDelChat;
    private static int escalaAntes;

    static void definir() {
        Minecraft mc = Minecraft.getInstance();
        sin("moderacion_preparar", 40, () -> {
            mc.setScreen(null);
            enServidor(sp -> {
                ServerPlayer ana = deMentira(sp, "Ana"), beto = deMentira(sp, "Beto");
                ana.getInventory().setItem(1, new ItemStack(Items.DIAMOND_SWORD));
                ana.getInventory().setItem(2, new ItemStack(Items.TNT, 32));
                ana.getInventory().setItem(9, new ItemStack(Items.GOLDEN_APPLE, 5));
                ana.getInventory().setItem(20, new ItemStack(Items.OAK_LOG, 48));
                ana.getInventory().setItem(39, new ItemStack(Items.IRON_HELMET));
                ana.getInventory().setItem(40, new ItemStack(Items.SHIELD));
                ana.getEnderChestInventory().setItem(0, new ItemStack(Items.EMERALD_BLOCK, 12));
                com.nova3.banco.Banco.mover(sp.server, ana.getUUID(), 2500, "Premio del concurso");
                // un chat entre Ana y Beto, con una foto de Ana
                Chat c = Chats.abrirPrivado(ana, beto.getUUID());
                String[][] dicen = {{"a", "¿Has visto lo que han hecho en la plaza?"}, {"b", "Sí, alguien ha llenado todo de TNT"},
                        {"a", "Pues no fui yo, eh"}, {"b", "Ya, ya..."}, {"a", "Mira, te paso la foto"}};
                for (String[] d : dicen) {
                    Chats.reiniciarTopes();
                    Chats.enviar(d[0].equals("a") ? ana : beto, c.id, d[1]);
                }
                DatosFotos.Foto f = DatosFotos.de(sp.server).pagina(ana.getUUID(), Long.MAX_VALUE, 1).get(0);
                Chats.reiniciarTopes();
                PruebaCI.comprobar("Ana no puede mandar su foto", Fotos.mandar(ana, f.id, c.id));
                fotoDelChat = f.id;
                // los castigos, después de escribir (un silenciado no escribe)
                PruebaCI.comprobar("no se congela a Beto", Moderar.congelar(sp, beto.getUUID(), true));
                PruebaCI.comprobar("no se silencia a Beto", Moderar.silenciar(sp, beto.getUUID(), 2));
            });
        });

        // Moderar: Ana (sin castigos), Beto (congelado y silenciado), el historial de Beto y el inventario de Ana
        paso("240_moderar_ana", 20, () -> {
            PruebaCI.comprobar("no se abre la sección Moderar", PanelCliente.abrir(Moderacion.MODERAR));
            moderar().elegir(ANA);
        });
        paso("241_moderar_beto_castigado", 15, () -> {
            PruebaCI.comprobar("Beto no sale en la lista", ModeracionCliente.JUGADORES.stream().anyMatch(j -> j.id().equals(BETO)));
            moderar().elegir(BETO);
        });
        paso("242_moderar_historial", 15, () -> {
            ModeracionCliente.Estado e = ModeracionCliente.estado;
            PruebaCI.comprobar("Beto no sale congelado y silenciado", e != null && e.id().equals(BETO) && e.congelado() && e.silencioHasta() != 0);
            moderar().modo(VistaModerar.HISTORIAL);
        });
        paso("243_moderar_inventario", 15, () -> {
            PruebaCI.comprobar("el historial de Beto no tiene su congelado",
                    ModeracionCliente.HISTORIAL.stream().anyMatch(l -> l.tipo().equals("congelar")));
            moderar().elegir(ANA);
            moderar().modo(VistaModerar.INVENTARIO);
        });
        paso("244_moderar_inventario_elegido", 10, () -> {
            PruebaCI.comprobar("no llega el inventario de Ana", ModeracionCliente.OBJETOS.size() >= 8);
            moderar().elegirObjeto(Moderar.INVENTARIO, 2);
        });
        // el cofre de solo lectura: se abre desde el panel, y un clic en la espada no la saca
        paso("245_inventario_solo_lectura", 20, () -> pulsar("panel.nova3.moderar.ver_inventario"));
        sin("inventario_clic", 10, () -> {
            PruebaCI.comprobar("no se abre el inventario de Ana", mc.screen instanceof ContainerScreen);
            ContainerScreen pantalla = (ContainerScreen) mc.screen;
            // la espada está en el hueco 1 de la barra: la cuarta fila del cofre
            mc.gameMode.handleInventoryMouseClick(pantalla.getMenu().containerId, 28, 0, ClickType.PICKUP, mc.player);
            mc.gameMode.handleInventoryMouseClick(pantalla.getMenu().containerId, 29, 0, ClickType.QUICK_MOVE, mc.player);
        });
        paso("246_inventario_tras_clic", 10, () -> enServidor(sp -> {
            ServerPlayer ana = deMentira(sp, "Ana");
            PruebaCI.comprobar("el clic le ha sacado la espada a Ana", ana.getInventory().getItem(1).is(Items.DIAMOND_SWORD));
            PruebaCI.comprobar("mayúsculas le ha sacado la TNT a Ana", ana.getInventory().getItem(2).getCount() == 32);
            PruebaCI.comprobar("el admin lleva algo en el ratón", sp.containerMenu.getCarried().isEmpty());
        }));
        sin("inventario_cerrar", 5, () -> mc.setScreen(null));

        // Móvil: los chats de Ana, uno leído, la foto, el banco, sus fotos y publicaciones
        paso("247_moviles_chats", 20, () -> {
            PruebaCI.comprobar("no se abre la sección Móvil", PanelCliente.abrir(Moderacion.MOVILES));
            moviles().elegir(ANA);
            moviles().modo(VistaMoviles.CHATS);
        });
        paso("248_moviles_chat_leido", 40, () -> {
            ModeracionCliente.ChatDe c = ModeracionCliente.CHATS.stream().filter(x -> x.nombre().equals("Beto")).findFirst()
                    .orElseThrow(() -> new IllegalStateException("no sale el chat de Ana con Beto"));
            moviles().leer(c.id(), Long.MAX_VALUE);
        });
        paso("249_moviles_foto_del_chat", 40, () -> {
            PruebaCI.comprobar("no llegan los mensajes", ModeracionCliente.MENSAJES.size() >= 6);
            moviles().verFoto(fotoDelChat);
        });
        sin("lectura_apuntada", 5, () -> enServidor(sp -> PruebaCI.comprobar("leer el chat no ha quedado apuntado",
                !DatosModeracion.de(sp.server).pagina(e -> e.tipo().equals("leer_chat") && ANA.equals(e.objetivo()), Long.MAX_VALUE, 1).isEmpty())));
        paso("250_moviles_banco", 20, () -> moviles().modo(VistaMoviles.BANCO));
        paso("251_moviles_banco_ajustado", 20, () -> ModeracionCliente.accion(Moderacion.MOVILES, "ajustar", b -> {
            b.writeUUID(ANA);
            b.writeLong(-300);
            b.writeUtf("Multa por la TNT de la plaza");
        }));
        paso("252_moviles_fotos", 40, () -> {
            PruebaCI.comprobar("el ajuste no sale en el historial", ModeracionCliente.MOVIMIENTOS.stream().anyMatch(m -> m.concepto().startsWith("Multa")));
            moviles().modo(VistaMoviles.FOTOS);
        });
        paso("253_moviles_publicaciones", 30, () -> moviles().modo(VistaMoviles.PUBLICACIONES));
        paso("254_moviles_comentarios_beto", 20, () -> {
            moviles().elegir(BETO);
            moviles().modo(VistaMoviles.COMENTARIOS);
        });
        paso("255_moviles_quitar_movil", 15, () -> moviles().modo(VistaMoviles.MOVIL));
        paso("256_moviles_sin_movil", 15, () -> pulsar("panel.nova3.moviles.quitar_movil"));
        paso("257_moviles_lecturas", 15, () -> moviles().modo(VistaMoviles.LECTURAS));

        // lo que ve el castigado: el móvil retenido y el aviso de congelado
        sin("castigarme", 10, () -> {
            mc.setScreen(null);
            enServidor(sp -> {
                DatosModeracion.de(sp.server).castigoDe(sp.getUUID()).sinMovilHasta = Moderacion.ahora.getAsLong() + 30 * 60_000L;
                Moderacion.enviarCastigoMovil(sp);
            });
        });
        paso("258_movil_retenido", 10, () -> {
            PruebaCI.comprobar("el móvil no sabe que está retenido", MovilCliente.castigado());
            MovilCliente.abrir(MovilItem.COLOR_BASE);
        });
        paso("259_congelado", 30, () -> {
            mc.setScreen(null);
            enServidor(sp -> {
                DatosModeracion.Castigo c = DatosModeracion.de(sp.server).castigoDe(sp.getUUID());
                c.sinMovilHasta = 0;
                c.congelado = true;
                Moderacion.enviarCastigoMovil(sp);
            });
        });
        sin("descongelarme", 10, () -> enServidor(sp -> DatosModeracion.de(sp.server).castigoDe(sp.getUUID()).congelado = false));

        // con más sitio (escala 2)
        sin("moderacion_escala_2", 10, () -> {
            escalaAntes = mc.options.guiScale().get();
            escala(2);
        });
        paso("260_escala2_moderar", 15, () -> {
            PruebaCI.comprobar("no se abre la sección Moderar", PanelCliente.abrir(Moderacion.MODERAR));
            moderar().elegir(BETO);
        });
        paso("261_escala2_moviles_chat", 30, () -> {
            PruebaCI.comprobar("no se abre la sección Móvil", PanelCliente.abrir(Moderacion.MOVILES));
            moviles().elegir(ANA);
            moviles().modo(VistaMoviles.CHATS);
        });
        sin("moderacion_escala2_leer", 20, () -> {
            ModeracionCliente.ChatDe c = ModeracionCliente.CHATS.stream().filter(x -> x.nombre().equals("Beto")).findFirst().orElseThrow();
            moviles().leer(c.id(), Long.MAX_VALUE);
        });
        paso("262_escala2_moviles_fotos", 40, () -> moviles().modo(VistaMoviles.FOTOS));

        // la fila de pestañas: con 7 secciones en escala 4, y con una octava de nombre larguísimo en escala 4 y en la de siempre
        paso("263_pestanas_escala4", 20, () -> {
            escala(4);
            PruebaCI.comprobar("no se abre la sección Moderar", PanelCliente.abrir(Moderacion.MODERAR));
            moderar().elegir(BETO);
        });
        paso("264_pestanas_ocho_escala4", 20, () -> {
            if (!octavaRegistrada) {
                octavaRegistrada = true;
                SeccionesCliente.registrar(new SeccionCliente(new Seccion(OCTAVA, 999, true), () -> new VistaPanel() {
                    @Override
                    protected void iniciar() {}
                }));
            }
            PanelCliente.SECCIONES.add(OCTAVA);
            PruebaCI.comprobar("no se abre la sección Moderar", PanelCliente.abrir(Moderacion.MODERAR));
        });
        paso("265_pestanas_ocho", 20, () -> escala(escalaAntes));
        // por qué no se puede: a uno mismo no se le castiga (los botones, apagados y con su motivo)
        paso("266_moderar_a_si_mismo", 20, () -> {
            PanelCliente.SECCIONES.remove(OCTAVA);
            PruebaCI.comprobar("no se abre la sección Moderar", PanelCliente.abrir(Moderacion.MODERAR));
            moderar().elegir(mc.player.getUUID());
        });
        sin("moderacion_fin", 10, () -> {
            PanelCliente.SECCIONES.remove(OCTAVA);
            mc.setScreen(null);
            escala(escalaAntes);
            enServidor(sp -> {
                Moderar.congelar(sp, BETO, false);
                Moderar.silenciar(sp, BETO, -1);
                com.nova3.admin.moderar.Moviles.quitarMovil(sp, BETO, -1);
                PruebaCI.comprobar("quedan castigos", !Moderacion.congelado(deMentira(sp, "Beto")) && !Moderacion.silenciado(deMentira(sp, "Beto")));
            });
        });
    }
    // ------------------------------------------------------------------ moderación y vídeos (capturas 267 a 269)

    private static String videoDeAna = "";
    private static int grabadosAntes;

    /** Abre el móvil directamente en esa app. */
    private static void abrirApp(String id) {
        MovilCliente.abrir(MovilItem.COLOR_BASE);
        com.nova3.client.movil.MovilScreen movil = (com.nova3.client.movil.MovilScreen) Minecraft.getInstance().screen;
        com.nova3.client.movil.AppCliente app = com.nova3.client.movil.AppsCliente.activas().stream()
                .filter(a -> a.app().id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalStateException("la app " + id + " no está entre las activas"));
        movil.abrir(app.abrir().get());
    }

    /**
     * Después de los pasos de los vídeos (hace falta el vídeo grabado): Ana tiene una copia y se la manda a Beto; el admin
     * la ve en su galería y en el chat desde la sección Móvil y la reproduce. Luego, quitarle el móvil a quien está
     * grabando tira la grabación (no se guarda ni se sube).
     */
    static void videos() {
        Minecraft mc = Minecraft.getInstance();
        sin("modvideo_preparar", 40, () -> {
            mc.setScreen(null);
            enServidor(sp -> {
                ServerPlayer ana = deMentira(sp, "Ana"), beto = deMentira(sp, "Beto");
                DatosFotos.Foto mio = DatosFotos.de(sp.server).pagina(sp.getUUID(), Long.MAX_VALUE, 50).stream()
                        .filter(DatosFotos.Foto::video).findFirst().orElseThrow(() -> new IllegalStateException("no está el vídeo grabado"));
                try {
                    byte[] datos = java.nio.file.Files.readAllBytes(Fotos.archivoVideo(sp.server, mio.id));
                    videoDeAna = com.nova3.movil.fotos.Videos.guardarYa(sp.server, ana.getUUID(), datos).id;
                } catch (Exception e) {
                    throw new IllegalStateException("no se puede copiar el vídeo a Ana", e);
                }
                Chat c = Chats.abrirPrivado(ana, beto.getUUID());
                Chats.reiniciarTopes();
                PruebaCI.comprobar("Ana no puede mandar su vídeo", c != null && Fotos.mandar(ana, videoDeAna, c.id));
            });
        });
        // la galería de Ana, con el vídeo (y lo que dura) entre sus fotos
        paso("267_moviles_fotos_con_video", 40, () -> {
            PruebaCI.comprobar("no se abre la sección Móvil", PanelCliente.abrir(Moderacion.MOVILES));
            moviles().elegir(ANA);
            moviles().modo(VistaMoviles.FOTOS);
        });
        // en grande: se pide por el panel y se reproduce
        paso("268_moviles_video_reproduciendo", 60, () -> {
            PruebaCI.comprobar("el vídeo de Ana no sale en su galería", ModeracionCliente.FOTOS.stream().anyMatch(f -> f.id().equals(videoDeAna) && f.video()));
            moviles().verFoto(videoDeAna);
        });
        sin("modvideo_reproducido", 5, () -> {
            var rep = com.nova3.client.movil.fotos.VideosCliente.hay("mod:" + videoDeAna);
            PruebaCI.comprobar("el vídeo no se reproduce en el panel", rep != null && rep.listo() && !rep.roto() && rep.cambios() >= 3);
            enServidor(sp -> PruebaCI.comprobar("reproducir el vídeo no ha quedado apuntado",
                    !DatosModeracion.de(sp.server).pagina(e -> e.tipo().equals("ver_video") && ANA.equals(e.objetivo()), Long.MAX_VALUE, 1).isEmpty()));
            moviles().verFoto(null);
            moviles().modo(VistaMoviles.CHATS);
        });
        sin("modvideo_chats", 20, () -> {
            ModeracionCliente.ChatDe c = ModeracionCliente.CHATS.stream().filter(x -> x.nombre().equals("Beto")).findFirst()
                    .orElseThrow(() -> new IllegalStateException("no sale el chat de Ana con Beto"));
            moviles().leer(c.id(), Long.MAX_VALUE);
        });
        // en el chat, el mensaje dice que es un vídeo y cuánto dura
        paso("269_moviles_chat_con_video", 30, () -> PruebaCI.comprobar("en el chat leído no está el vídeo",
                ModeracionCliente.MENSAJES.stream().anyMatch(m -> "foto".equals(m.tipoAdjunto()) && m.adjunto().getString("id").equals(videoDeAna))));
        // se borra desde moderación con el chat abierto: el mensaje se va de lo que se está leyendo, sin volver a pedirlo
        sin("modvideo_borrar", 15, () -> enServidor(sp -> PruebaCI.comprobar("no se borra el vídeo desde moderación",
                com.nova3.admin.moderar.Moviles.borrarFoto(sp, videoDeAna, "prueba"))));
        paso("269b_moviles_chat_video_borrado", 30, () -> PruebaCI.comprobar("en el chat leído sigue el vídeo borrado",
                ModeracionCliente.MENSAJES.stream().noneMatch(m -> "foto".equals(m.tipoAdjunto()) && m.adjunto().getString("id").equals(videoDeAna))));

        // quitarle el móvil a quien está grabando: la grabación se tira
        sin("modvideo_camara", 30, () -> {
            mc.setScreen(null);
            com.nova3.client.movil.fotos.CamaraCliente.selfie = false;
            com.nova3.client.movil.fotos.CamaraCliente.video = true;
            abrirApp("camara");
        });
        sin("modvideo_grabar", 15, () -> {
            PruebaCI.comprobar("no se puede empezar a grabar", com.nova3.client.movil.fotos.GrabadoraCliente.listo());
            grabadosAntes = com.nova3.client.movil.fotos.GrabadoraCliente.guardados;
            ((com.nova3.client.movil.MovilScreen) mc.screen).mouseClicked(0, 0, 0);
            PruebaCI.comprobar("el clic no empieza a grabar", com.nova3.client.movil.fotos.GrabadoraCliente.grabando());
        });
        sin("modvideo_quitar", 10, () -> enServidor(sp -> {
            DatosModeracion.de(sp.server).castigoDe(sp.getUUID()).sinMovilHasta = Moderacion.ahora.getAsLong() + 30 * 60_000L;
            Moderacion.enviarCastigoMovil(sp);
        }));
        sin("modvideo_cortada", 60, () -> {
            PruebaCI.comprobar("el móvil no sabe que se lo han quitado", MovilCliente.castigado());
            PruebaCI.comprobar("sigue grabando sin móvil", !com.nova3.client.movil.fotos.GrabadoraCliente.grabando());
            PruebaCI.comprobar("se está guardando lo grabado sin móvil", !com.nova3.client.movil.fotos.GrabadoraCliente.guardando()
                    && com.nova3.client.movil.red.SubidasCliente.enMarcha() == 0);
            PruebaCI.comprobar("la grabación cortada no suelta lo de la tarjeta gráfica", !com.nova3.client.movil.fotos.GrabadoraCliente.tieneRecursos());
            PruebaCI.comprobar("la cámara sigue abierta sin móvil", !(mc.screen instanceof com.nova3.client.movil.MovilScreen));
            PruebaCI.comprobar("lo grabado se ha guardado igual", com.nova3.client.movil.fotos.GrabadoraCliente.guardados == grabadosAntes);
        });
        sin("modvideo_fin", 10, () -> {
            com.nova3.client.movil.fotos.CamaraCliente.video = false;
            enServidor(sp -> {
                DatosModeracion.de(sp.server).castigoDe(sp.getUUID()).sinMovilHasta = 0;
                Moderacion.enviarCastigoMovil(sp);
            });
        });
    }
}
