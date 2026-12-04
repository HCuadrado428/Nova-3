package com.nova3.client.movil;

import com.nova3.movil.AppMovil;
import net.minecraft.network.chat.Component;

import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Una app del móvil, vista desde el cliente: su icono y la pantalla que abre.
 *
 * @param app    la app del código común
 * @param icono  cuál de los iconos de la hoja (ver {@code Ui.APP_*})
 * @param abrir  crea su pantalla principal
 * @param avisos cuántas cosas tiene pendientes (mensajes sin leer...): sale como un número sobre su icono
 */
public record AppCliente(AppMovil app, int icono, Supplier<Vista> abrir, IntSupplier avisos) {

    /** Una app sin avisos. */
    public AppCliente(AppMovil app, int icono, Supplier<Vista> abrir) {
        this(app, icono, abrir, () -> 0);
    }

    /** Su nombre, de {@code movil.nova3.app.<id>}. */
    public Component nombre() {
        return Component.translatable("movil.nova3.app." + app.id());
    }
}
