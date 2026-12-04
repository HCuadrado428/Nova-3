package com.nova3.movil;

import com.nova3.config.Config;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Las apps del móvil que existen.
 *
 * <p><b>Cómo se añade una app:</b>
 * <ol>
 *   <li>Aquí (o en la clase de la app): {@code Apps.registrar(new AppMovil("mi_app", 50))}. Con eso ya tiene su
 *       interruptor en la configuración.</li>
 *   <li>Lo que el jugador puede pedir al servidor: {@code MovilRed.alRecibir("mi_app", "accion", ...)}. Sus datos
 *       guardados: {@code DatosMovil.de(servidor).app(jugador, "mi_app")}.</li>
 *   <li>En el cliente: {@code AppsCliente.registrar(new AppCliente(app, icono, MiVista::new))}.</li>
 * </ol>
 * No hay que tocar la pantalla del móvil ni las demás apps.
 */
public final class Apps {

    private Apps() {}

    private static final Map<String, AppMovil> APPS = new LinkedHashMap<>();

    public static AppMovil registrar(AppMovil app) {
        if (!app.id().matches("[a-z0-9_]{1,24}"))
            throw new IllegalArgumentException("Id de app no válido: " + app.id());
        if (APPS.putIfAbsent(app.id(), app) != null)
            throw new IllegalStateException("Ya hay una app con el id " + app.id());
        Config.SERVIDOR.definirBool(claveActiva(app.id()), true, "Móvil: activa la app «" + app.id() + "».");
        return app;
    }

    private static String claveActiva(String id) {
        return "movil." + id + ".activa";
    }

    /** Todas, en el orden de la pantalla de inicio. */
    public static List<AppMovil> todas() {
        List<AppMovil> l = new ArrayList<>(APPS.values());
        l.sort(Comparator.comparingInt(AppMovil::orden));
        return l;
    }

    /** La app con ese id, o null. */
    public static AppMovil porId(String id) {
        return APPS.get(id);
    }

    /** Si la app existe y el servidor la tiene activa. */
    public static boolean activa(String id) {
        return APPS.containsKey(id) && Config.SERVIDOR.bool(claveActiva(id));
    }
}
