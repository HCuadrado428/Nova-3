package com.nova3.client.movil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Las apps que este cliente sabe dibujar. La pantalla de inicio enseña las que además el servidor tiene activas. */
public final class AppsCliente {

    private AppsCliente() {}

    private static final List<AppCliente> APPS = new ArrayList<>();

    public static void registrar(AppCliente app) {
        APPS.add(app);
        APPS.sort(Comparator.comparingInt(a -> a.app().orden()));
    }

    /** Las que se pueden usar ahora mismo en este servidor, en su orden. */
    public static List<AppCliente> activas() {
        return APPS.stream().filter(a -> MovilCliente.APPS_ACTIVAS.contains(a.app().id())).toList();
    }
}
