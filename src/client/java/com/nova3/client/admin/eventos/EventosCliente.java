package com.nova3.client.admin.eventos;

import com.nova3.admin.Panel;
import com.nova3.admin.eventos.Aviso;
import com.nova3.admin.eventos.CuentaAtras;
import com.nova3.admin.eventos.Eventos;
import com.nova3.admin.eventos.Pinata;
import com.nova3.client.admin.PanelCliente;
import com.nova3.client.admin.SeccionCliente;
import com.nova3.client.admin.SeccionesCliente;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Los eventos del panel en el cliente: los que este cliente sabe enseñar, cuáles tiene activos el servidor y lo
 * último que el servidor ha contestado al lanzar cada uno. Un evento nuevo se apunta con {@link #registrar(EventoCliente)}
 * desde su propio sistema: no hay que tocar la vista de la sección ni los demás eventos.
 */
public final class EventosCliente {

    private EventosCliente() {}

    /** Lo que contestó el servidor la última vez que se lanzó un evento: el motivo por el que no ("" si fue bien) y cuándo. */
    public record Resultado(String motivo, int cuando) {
        public boolean bien() {
            return motivo.isEmpty();
        }
    }

    private static final List<EventoCliente> EVENTOS = new ArrayList<>();
    private static final Map<String, Boolean> ACTIVO = new HashMap<>();
    private static final Map<String, Resultado> RESULTADOS = new HashMap<>();
    /** Los tics que lleva el cliente: con ellos cada vista descuenta el tiempo entre un aviso del servidor y el siguiente. */
    public static int tics;
    /** Cuántos tics se enseña el resultado de lanzar un evento. */
    private static final int DURA_RESULTADO = 80;

    public static void registrar(EventoCliente e) {
        EVENTOS.add(e);
    }

    /** Los eventos que este cliente sabe enseñar, en el orden del servidor. */
    public static List<EventoCliente> todos() {
        List<EventoCliente> l = new ArrayList<>(EVENTOS);
        l.sort((a, b) -> Integer.compare(orden(a.id()), orden(b.id())));
        return l;
    }

    private static int orden(String id) {
        return Eventos.porId(id) == null ? Integer.MAX_VALUE : Eventos.porId(id).orden();
    }

    /** Si el servidor tiene activo ese evento (mientras no diga nada, se da por activo). */
    public static boolean activo(String id) {
        return ACTIVO.getOrDefault(id, true);
    }

    /** Pide al servidor que lance ese evento con esos datos. */
    public static void lanzar(String id, Consumer<FriendlyByteBuf> datos) {
        RESULTADOS.remove(id);
        PanelCliente.accion(Panel.EVENTOS, "lanzar", b -> {
            b.writeUtf(id);
            datos.accept(b);
        });
    }

    /** Pide al servidor que pare ese evento. */
    public static void parar(String id) {
        RESULTADOS.remove(id);
        PanelCliente.accion(Panel.EVENTOS, "parar", b -> b.writeUtf(id));
    }

    /** Lo que contestó el servidor al último intento de lanzar ese evento, si es reciente; si no, null. */
    public static Resultado resultado(String id) {
        Resultado r = RESULTADOS.get(id);
        return r != null && tics - r.cuando() <= DURA_RESULTADO ? r : null;
    }

    public static void registrar() {
        SeccionesCliente.registrar(new SeccionCliente(Eventos.SECCION, VistaEventos::new));
        // los eventos que trae el mod
        registrar(new EventoCliente(Pinata.ID, VistaPinata::new, VistaPinata::alEstado, VistaPinata::enMarcha));
        registrar(new EventoCliente(Aviso.ID, VistaAviso::new, b -> {}, () -> false));
        registrar(new EventoCliente(CuentaAtras.ID, VistaCuentaAtras::new, VistaCuentaAtras::alEstado, VistaCuentaAtras::enMarcha));
        registrar(new EventoCliente(com.nova3.admin.eventos.carrera.Busqueda.ID, com.nova3.client.admin.eventos.carrera.VistaBusqueda::new,
                com.nova3.client.admin.eventos.carrera.VistaBusqueda::alEstado, com.nova3.client.admin.eventos.carrera.VistaBusqueda::enMarcha));
        registrar(new EventoCliente(com.nova3.admin.eventos.carrera.Carrera.ID, com.nova3.client.admin.eventos.carrera.VistaCarrera::new,
                com.nova3.client.admin.eventos.carrera.VistaCarrera::alEstado, com.nova3.client.admin.eventos.carrera.VistaCarrera::enMarcha));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> tics++);
        PanelCliente.alRecibir(Panel.EVENTOS, "estado", b -> {
            int n = b.readVarInt();
            for (int i = 0; i < n; i++) {
                String id = b.readUtf();
                ACTIVO.put(id, b.readBoolean());
                byte[] suyo = b.readByteArray();
                for (EventoCliente e : EVENTOS)
                    if (e.id().equals(id)) e.alEstado().accept(new FriendlyByteBuf(Unpooled.wrappedBuffer(suyo)));
            }
        });
        PanelCliente.alRecibir(Panel.EVENTOS, "resultado", b -> {
            String id = b.readUtf();
            RESULTADOS.put(id, new Resultado(b.readUtf(), tics));
        });
    }
}
