package com.nova3.client.movil.apps;

import com.nova3.client.movil.AppCliente;
import com.nova3.client.movil.AppsCliente;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.chats.ChatsCliente;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.apps.Ajustes;
import com.nova3.movil.apps.Reloj;
import com.nova3.movil.linterna.Linterna;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

/** Las apps que vienen con el móvil, en el cliente. Una app nueva se registra igual desde su propio sistema. */
public final class AppsBase {

    private AppsBase() {}

    public static void registrar() {
        AppsCliente.registrar(new AppCliente(Reloj.APP, Ui.APP_RELOJ, VistaReloj::new));
        AppsCliente.registrar(new AppCliente(Linterna.APP, Ui.APP_LINTERNA, VistaLinterna::new));
        AppsCliente.registrar(new AppCliente(Ajustes.APP, Ui.APP_AJUSTES, VistaAjustes::new));

        ChatsCliente.registrar();

        MovilCliente.alRecibir(Linterna.APP.id(), "estado", b -> VistaLinterna.encendida = b.readBoolean());
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(() -> VistaLinterna.encendida = false));
    }
}
