package com.nova3.client.prueba;

import com.nova3.admin.moderar.DatosModeracion;
import com.nova3.admin.moderar.Moderacion;
import com.nova3.admin.reportes.Reporte;
import com.nova3.admin.reportes.Reportes;
import com.nova3.client.admin.PanelCliente;
import com.nova3.client.admin.PanelScreen;
import com.nova3.client.admin.moderar.ModeracionCliente;
import com.nova3.client.admin.moderar.VistaMoviles;
import com.nova3.client.admin.reportes.ReportesCliente;
import com.nova3.client.admin.reportes.VistaReportes;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.MovilScreen;
import com.nova3.client.movil.ayuda.VistaElegirFoto;
import com.nova3.config.Config;
import com.nova3.movil.Movil;
import com.nova3.movil.MovilItem;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.fotos.DatosFotos;
import com.nova3.movil.fotos.Imagenes;
import com.nova3.movil.fotos.VideoArchivo;
import com.nova3.movil.fotos.Videos;
import com.nova3.movil.llamadas.Llamadas;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.LongSupplier;

import static com.nova3.client.prueba.PruebaCI.enServidor;
import static com.nova3.client.prueba.PruebaCI.paso;
import static com.nova3.client.prueba.PruebaCI.sin;

/**
 * Los pasos de la junta 5 (lo que conecta los sistemas), capturas 430 a 439. Van en su propia clase y se llaman desde
 * {@link Pasos#definir()}. Dani y Eva (de mentira, nuevos: a Ana y Beto los castigan los pasos de moderación) se llaman
 * por teléfono; el op mira el historial de llamadas de Dani desde la sección Móvil. Dani manda un reporte con un vídeo
 * suyo, que el op reproduce desde la sección Reportes. Y el jugador de la prueba elige un vídeo suyo en la app Ayuda.
 */
final class PasosJunta {

    private PasosJunta() {}

    private static UUID persona(String nombre) {
        return UUID.nameUUIDFromBytes(("prueba:" + nombre).getBytes());
    }

    private static final UUID DANI = persona("Dani");

    private static ServerPlayer deMentira(ServerPlayer sp, String nombre, double dx) {
        ServerPlayer j = net.fabricmc.fabric.api.entity.FakePlayer.get(sp.serverLevel(), new com.mojang.authlib.GameProfile(persona(nombre), nombre));
        if (!Movil.tieneMovil(j)) j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        j.setPos(sp.getX() + dx, sp.getY(), sp.getZ() + 3);
        Agenda.revisar(j);
        return j;
    }

    /** Un vídeo de 2 segundos (un degradado que se mueve), guardado como si lo hubiera grabado ese jugador. */
    private static DatosFotos.Foto video(ServerPlayer j) {
        int w = 160, h = 120, n = 20;
        List<byte[]> f = new ArrayList<>();
        int[] t = new int[n];
        for (int k = 0; k < n; k++) {
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                    px[y * w + x] = ((((x + k * 8) % w) * 255 / w) << 16) | ((y * 255 / h) << 8) | (((k * 12) + 80) & 0xFF);
            f.add(Imagenes.jpeg(Imagenes.deEnteros(px, w, h), 0.85F));
            t[k] = k * 100;
        }
        try {
            return Videos.guardarYa(j.server, j.getUUID(), VideoArchivo.escribir(w, h, n * 100, t, f));
        } catch (Exception e) {
            throw new IllegalStateException("no se puede guardar el vídeo de " + j.getGameProfile().getName() + ": " + e);
        }
    }

    private static VistaMoviles moviles() {
        if (!(Minecraft.getInstance().screen instanceof PanelScreen p) || !(p.vista() instanceof VistaMoviles v))
            throw new IllegalStateException("no está abierta la sección Móvil");
        return v;
    }

    private static VistaReportes reportes() {
        if (!(Minecraft.getInstance().screen instanceof PanelScreen p) || !(p.vista() instanceof VistaReportes v))
            throw new IllegalStateException("no está abierta la sección Reportes");
        return v;
    }

    private static volatile long reporte = -1;
    private static String esperaAntes = "60";

    static void definir() {
        Minecraft mc = Minecraft.getInstance();
        sin("junta_preparar", 20, () -> {
            mc.setScreen(null);
            esperaAntes = String.valueOf(Config.SERVIDOR.entero(Reportes.SEGUNDOS_ENTRE));
            Config.SERVIDOR.fijar(Reportes.SEGUNDOS_ENTRE, "0");
            enServidor(sp -> {
                ServerPlayer dani = deMentira(sp, "Dani", 2), eva = deMentira(sp, "Eva", -2);
                // tres llamadas en el historial de Dani: una videollamada de 2:05 a Eva, una de Eva que no coge y una de 0:40
                LongSupplier antes = Llamadas.reloj;
                long[] t = {System.currentTimeMillis() - 7_200_000L};
                Llamadas.reloj = () -> t[0];
                try {
                    PruebaCI.comprobar("Dani no puede llamar a Eva", Llamadas.llamar(dani, eva.getUUID(), true) != null);
                    Llamadas.coger(eva);
                    t[0] += 125_000L;
                    Llamadas.colgar(dani);
                    t[0] += 600_000L;
                    PruebaCI.comprobar("Eva no puede llamar a Dani", Llamadas.llamar(eva, dani.getUUID(), false) != null);
                    Llamadas.colgar(eva);
                    t[0] += 600_000L;
                    PruebaCI.comprobar("Eva no puede volver a llamar a Dani", Llamadas.llamar(eva, dani.getUUID(), false) != null);
                    Llamadas.coger(dani);
                    t[0] += 40_000L;
                    Llamadas.colgar(eva);
                } finally {
                    Llamadas.reloj = antes;
                }
                // y un reporte de Dani con un vídeo suyo
                DatosFotos.Foto v = video(dani);
                Reportes.Resultado r = Reportes.crear(dani, Reporte.JUGADOR, "Eva", "Eva me ha tirado a la lava desde el puente, está en el vídeo", v.id);
                PruebaCI.comprobar("no se crea el reporte con vídeo: " + r.error(), r.reporte() != null && r.reporte().conVideo());
                reporte = r.reporte().n;
            });
        });

        // el historial de llamadas de Dani, desde la sección Móvil
        paso("430_moviles_llamadas", 30, () -> {
            PruebaCI.comprobar("no se abre la sección Móvil", PanelCliente.abrir(Moderacion.MOVILES));
            moviles().elegir(DANI);
            moviles().modo(VistaMoviles.LLAMADAS);
        });
        sin("llamadas_comprobar", 5, () -> {
            PruebaCI.comprobar("no llega el historial de llamadas de Dani (" + ModeracionCliente.LLAMADAS.size() + ")",
                    DANI.equals(ModeracionCliente.llamadasDe) && ModeracionCliente.LLAMADAS.size() == 3
                            && ModeracionCliente.LLAMADAS.get(0).ms() == 40_000L && ModeracionCliente.LLAMADAS.get(2).video());
            enServidor(sp -> PruebaCI.comprobar("mirar las llamadas no ha quedado apuntado", !DatosModeracion.de(sp.server)
                    .pagina(e -> e.tipo().equals("ver_llamadas") && DANI.equals(e.objetivo()), Long.MAX_VALUE, 1).isEmpty()));
        });
        paso("431_moviles_lecturas_llamadas", 15, () -> moviles().modo(VistaMoviles.LECTURAS));

        // el reporte con vídeo: pequeño, con lo que dura, y reproduciéndose en grande
        paso("432_reporte_video", 40, () -> {
            PruebaCI.comprobar("no se sabe el número del reporte con vídeo", reporte > 0);
            mc.setScreen(null);
            PruebaCI.comprobar("no se abre el reporte con vídeo", ReportesCliente.abrir(reporte));
        });
        paso("433_reporte_video_grande", 60, () -> {
            PruebaCI.comprobar("el panel no sabe que lo adjunto es un vídeo",
                    ReportesCliente.detalle != null && ReportesCliente.detalle.n() == reporte && ReportesCliente.detalle.video());
            reportes().fotoGrande(true);
        });
        sin("reporte_video_comprobar", 5, () -> {
            PruebaCI.comprobar("el vídeo del reporte no se reproduce", reportes().reproductor() != null && reportes().reproductor().listo());
            long n = reporte;
            enServidor(sp -> PruebaCI.comprobar("reproducir el vídeo del reporte no ha quedado apuntado con su número", !DatosModeracion.de(sp.server)
                    .pagina(e -> e.tipo().equals("ver_video") && e.detalle().endsWith("(reporte #" + n + ")"), Long.MAX_VALUE, 1).isEmpty()));
        });
        paso("434_reporte_video_pausa", 10, () -> reportes().reproductor().alternar());

        // en la app Ayuda, los vídeos de la galería se pueden adjuntar (con su ▶ y lo que duran)
        paso("435_ayuda_elegir_video", 40, () -> {
            mc.setScreen(null);
            MovilCliente.abrir(MovilItem.COLOR_BASE);
            if (!(mc.screen instanceof MovilScreen m)) throw new IllegalStateException("el móvil no está abierto");
            m.abrir(new VistaElegirFoto(id -> {}));
        });

        sin("junta_fin", 10, () -> {
            mc.setScreen(null);
            Config.SERVIDOR.fijar(Reportes.SEGUNDOS_ENTRE, esperaAntes);
            long n = reporte;
            enServidor(sp -> Reportes.cerrar(sp, n, "Visto, gracias"));
        });
    }
}
