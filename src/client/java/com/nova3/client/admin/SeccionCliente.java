package com.nova3.client.admin;

import com.nova3.admin.Seccion;

import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Una sección del panel, vista desde el cliente.
 *
 * @param seccion la sección (la misma que conoce el servidor)
 * @param abrir   crea su vista
 * @param avisos  cuántas cosas tiene pendientes (reportes sin atender...): sale entre paréntesis en su pestaña
 */
public record SeccionCliente(Seccion seccion, Supplier<VistaPanel> abrir, IntSupplier avisos) {

    /** Una sección sin avisos. */
    public SeccionCliente(Seccion seccion, Supplier<VistaPanel> abrir) {
        this(seccion, abrir, () -> 0);
    }
}
