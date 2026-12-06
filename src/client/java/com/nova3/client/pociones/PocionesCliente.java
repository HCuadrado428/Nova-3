package com.nova3.client.pociones;

/**
 * Las pociones en el cliente: solo dibujan, con el estado que reparte el servidor (tamaño, burbuja, espejismo) y los
 * efectos propios (ecolocalización). El tamaño, la burbuja y el espejismo van en los mixins de dibujo.
 */
public final class PocionesCliente {

    private PocionesCliente() {}

    public static void registrar() {
        EcoCliente.registrar();
    }
}
