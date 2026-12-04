package com.nova3.client.movil;

import com.nova3.movil.AppMovil;
import net.minecraft.network.chat.Component;

import java.util.function.Supplier;

/**
 * Una app del móvil, vista desde el cliente: su icono y la pantalla que abre.
 *
 * @param app    la app del código común
 * @param icono  cuál de los iconos de la hoja (ver {@code Ui.APP_*})
 * @param abrir  crea su pantalla principal
 */
public record AppCliente(AppMovil app, int icono, Supplier<Vista> abrir) {

    /** Su nombre, de {@code movil.nova3.app.<id>}. */
    public Component nombre() {
        return Component.translatable("movil.nova3.app." + app.id());
    }
}
