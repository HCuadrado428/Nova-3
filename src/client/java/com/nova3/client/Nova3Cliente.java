package com.nova3.client;

import com.nova3.client.peluches.PeluchesCliente;
import net.fabricmc.api.ClientModInitializer;

/** Entrada de cliente: dibujado, pantallas y teclas. El servidor dedicado no carga nada de esto. */
public class Nova3Cliente implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        PeluchesCliente.registrar();
    }
}
