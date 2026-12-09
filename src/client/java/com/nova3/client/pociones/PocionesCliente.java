package com.nova3.client.pociones;

/**
 * Las pociones en el cliente: solo dibujan, con el estado que reparte el servidor (tamaño, burbuja, espejismo, fantasma,
 * camaleón, huellas, sedante dormido) y los efectos propios (ecolocalización, pantalla, miedo, controles). El tamaño, la
 * burbuja, el espejismo, el fantasma y el camaleón van en los mixins de dibujo.
 */
public final class PocionesCliente {

    private PocionesCliente() {}

    public static void registrar() {
        EcoCliente.registrar();
        VistaPociones.registrar();
        HuellasCliente.registrar();
        PantallaCliente.registrar();
        MiedoCliente.registrar();
        BorracheraCliente.registrar();
    }
}
