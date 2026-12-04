package com.nova3.client.admin;

import com.nova3.admin.Mundo;
import com.nova3.admin.Rangos;
import com.nova3.admin.Vanish;
import com.nova3.client.admin.eventos.EventosCliente;

/** Las secciones que vienen con el panel. Las demás se registran igual desde su propio sistema. */
public final class SeccionesBase {

    private SeccionesBase() {}

    public static void registrar() {
        SeccionesCliente.registrar(new SeccionCliente(Rangos.JUGADORES, VistaJugadores::new));
        SeccionesCliente.registrar(new SeccionCliente(Rangos.SECCION, VistaRangos::new));
        SeccionesCliente.registrar(new SeccionCliente(Vanish.SECCION, VistaVanish::new));
        SeccionesCliente.registrar(new SeccionCliente(Mundo.SECCION, VistaMundo::new));
        EventosCliente.registrar();
    }
}
