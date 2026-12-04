package com.nova3.client.admin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Las secciones del panel que este cliente sabe dibujar. El panel enseña las que además el servidor le deja usar. */
public final class SeccionesCliente {

    private SeccionesCliente() {}

    private static final List<SeccionCliente> SECCIONES = new ArrayList<>();

    public static void registrar(SeccionCliente s) {
        SECCIONES.add(s);
        SECCIONES.sort(Comparator.comparingInt(x -> x.seccion().orden()));
    }

    /** Las que este jugador puede usar ahora mismo, en el orden del menú. */
    public static List<SeccionCliente> disponibles() {
        return SECCIONES.stream().filter(s -> PanelCliente.SECCIONES.contains(s.seccion().id())).toList();
    }
}
