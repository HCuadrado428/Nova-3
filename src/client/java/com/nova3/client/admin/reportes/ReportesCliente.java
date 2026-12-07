package com.nova3.client.admin.reportes;

import com.nova3.admin.reportes.Reportes;
import com.nova3.client.admin.PanelCliente;
import com.nova3.client.admin.PanelScreen;
import com.nova3.client.admin.SeccionCliente;
import com.nova3.client.admin.SeccionesCliente;
import com.nova3.client.movil.ayuda.AyudaCliente;
import com.nova3.client.movil.fotos.FotosCliente;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.fotos.Videos;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Los reportes en el cliente: lo que el servidor le cuenta al panel de un admin (el contador de la pestaña, la lista
 * por páginas y el reporte abierto) y la app Ayuda del móvil ({@link AyudaCliente}). Aquí no se decide nada: el servidor
 * ya ha mirado quién puede ver qué.
 */
public final class ReportesCliente {

    private ReportesCliente() {}

    /** Una fila de la lista. */
    public record Fila(long n, int tipo, int estado, String autor, String contra, long cuando, String atiende, boolean foto, String previa) {}

    /** Un reporte abierto en el panel, con todo. */
    public record Detalle(long n, int tipo, int estado, long cuando, UUID autor, String autorNombre, boolean autorAqui, UUID contra,
                          String contraNombre, boolean contraAqui, String texto, String foto, String dimension, int x, int y, int z,
                          String atiende, String cerradoPor, boolean enVanish, long cerrado, String respuesta,
                          boolean fotoBorrada, int videoMs) {
        /** Si lo adjunto es un vídeo (y no una foto). */
        public boolean video() {
            return videoMs > 0;
        }
    }

    /** Sube cada vez que llega algo: la vista lo mira para saber si tiene que rehacerse. */
    public static int version;
    /** Cuántos reportes sin atender puede ver este admin (sale en la pestaña). */
    public static int contador;
    /** De qué filtro es la lista que se tiene y si quedan más páginas. */
    public static int filtro = -1;
    public static boolean hayMas;
    public static final List<Fila> LISTA = new ArrayList<>();
    public static Detalle detalle;
    /** La lista ya no está al día (ha llegado uno nuevo o se ha cambiado uno): la vista la vuelve a pedir. */
    public static boolean listaVieja;
    /** El último aviso del servidor (una clave de idioma) y cuándo llegó. */
    public static String aviso = "";
    public static long avisoCuando;

    /** Las fotos de reportes que este panel ha visto nombrar: solo esas se piden por aquí. */
    private static final Set<String> FOTOS = new HashSet<>();

    public static void registrar() {
        SeccionesCliente.registrar(new SeccionCliente(Reportes.SECCION, VistaReportes::new, () -> contador));
        AyudaCliente.registrar();
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(ReportesCliente::olvidar));

        // lo adjunto se pide por el panel (el servidor mira que sea de un reporte que este admin puede ver): la foto o la
        // miniatura con pedir_foto, y el vídeo con ver_video. Va antes que lo de la sección Móvil, para que se apunte
        // siempre con el número del reporte
        java.util.function.BiPredicate<String, String> pedirAntes = FotosCliente.pedirAparte;
        FotosCliente.pedirAparte = ((java.util.function.BiPredicate<String, String>) (id, tipo) -> {
            if (!FOTOS.contains(id) || !PanelCliente.SECCIONES.contains(Reportes.REPORTES)) return false;
            if (tipo.equals(Videos.CLAVE)) PanelCliente.accion(Reportes.REPORTES, "ver_video", b -> b.writeUtf(id, Fotos.LARGO_ID));
            else PanelCliente.accion(Reportes.REPORTES, "pedir_foto", b -> {
                b.writeUtf(id, Fotos.LARGO_ID);
                b.writeBoolean(tipo.equals("f:"));
            });
            return true;
        }).or(pedirAntes);


        String s = Reportes.REPORTES;
        PanelCliente.alRecibir(s, "contador", b -> {
            int antes = contador;
            contador = b.readVarInt();
            if (contador != antes) listaVieja = true;
            version++;
        });
        PanelCliente.alRecibir(s, "lista", b -> {
            int f = b.readVarInt();
            boolean primera = b.readBoolean();
            if (primera || f != filtro) LISTA.clear();
            filtro = f;
            hayMas = b.readBoolean();
            int n = b.readVarInt();
            for (int i = 0; i < n; i++)
                LISTA.add(new Fila(b.readVarLong(), b.readVarInt(), b.readVarInt(), b.readUtf(), b.readUtf(), b.readLong(), b.readUtf(),
                        b.readBoolean(), b.readUtf()));
            version++;
        });
        PanelCliente.alRecibir(s, "reporte", b -> {
            Detalle antes = detalle;
            detalle = leer(b);
            if (!detalle.foto().isEmpty()) {
                FOTOS.add(detalle.foto());
                // al abrir un reporte, su foto se pide siempre al servidor (no de la caché), para que quede apuntado
                if (antes == null || antes.n() != detalle.n()) FotosCliente.olvidarCopia(detalle.foto());
            }
            if (antes != null && antes.n() == detalle.n() && antes.estado() != detalle.estado()) listaVieja = true;
            version++;
        });
        PanelCliente.alRecibir(s, "aviso", b -> {
            aviso = b.readUtf();
            avisoCuando = Util.getMillis();
            version++;
        });
        // el clic en el aviso del chat: el servidor ya ha mirado que puede verlo
        PanelCliente.alRecibir(s, "abrir", b -> abrir(b.readVarLong()));
    }

    private static Detalle leer(FriendlyByteBuf b) {
        long n = b.readVarLong();
        int tipo = b.readVarInt(), estado = b.readVarInt();
        long cuando = b.readLong();
        UUID autor = b.readUUID();
        String autorNombre = b.readUtf();
        boolean autorAqui = b.readBoolean();
        UUID contra = b.readBoolean() ? b.readUUID() : null;
        String contraNombre = b.readUtf();
        boolean contraAqui = b.readBoolean();
        String texto = b.readUtf(), foto = b.readUtf(Fotos.LARGO_ID), dimension = b.readUtf();
        int x = b.readInt(), y = b.readInt(), z = b.readInt();
        String atiende = b.readUtf(), cerradoPor = b.readUtf();
        boolean enVanish = b.readBoolean();
        long cerrado = b.readLong();
        return new Detalle(n, tipo, estado, cuando, autor, autorNombre, autorAqui, contra, contraNombre, contraAqui, texto, foto, dimension,
                x, y, z, atiende, cerradoPor, enVanish, cerrado, b.readUtf(), b.readBoolean(), b.readVarInt());

    }

    /** Abre el panel en la sección Reportes con ese reporte (0: sin elegir ninguno). @return si se ha abierto */
    public static boolean abrir(long n) {
        if (!PanelCliente.abrir(Reportes.REPORTES)) return false;
        if (n <= 0) return true;
        if (Minecraft.getInstance().screen instanceof PanelScreen p && p.vista() instanceof VistaReportes v) {
            v.abrirReporte(n);
            return true;
        }
        return false;
    }

    /** Si el aviso del servidor es reciente (se enseña unos segundos). */
    public static boolean hayAviso() {
        return !aviso.isEmpty() && Util.getMillis() - avisoCuando < 4000L;
    }

    // ------------------------------------------------------------------ lo que se pide

    public static void accion(String accion, java.util.function.Consumer<FriendlyByteBuf> escribir) {
        PanelCliente.accion(Reportes.REPORTES, accion, escribir);
    }

    public static void pedirLista(int filtro, long antesDe) {
        accion("pedir_lista", b -> {
            b.writeVarInt(filtro);
            b.writeLong(antesDe);
        });
    }

    public static void pedirReporte(long n) {
        accion("pedir_reporte", b -> b.writeVarLong(n));
    }

    private static void olvidar() {
        LISTA.clear();
        FOTOS.clear();
        detalle = null;
        contador = 0;
        filtro = -1;
        hayMas = listaVieja = false;
        aviso = "";
        version++;
    }
}
