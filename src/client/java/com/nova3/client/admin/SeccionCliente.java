package com.nova3.client.admin;

import com.nova3.admin.Seccion;

import java.util.function.Supplier;

/**
 * Una sección del panel, vista desde el cliente.
 *
 * @param seccion la sección (la misma que conoce el servidor)
 * @param abrir   crea su vista
 */
public record SeccionCliente(Seccion seccion, Supplier<VistaPanel> abrir) {
}
