package com.nova3.client;

import com.nova3.client.admin.PanelCliente;
import com.nova3.client.admin.SeccionesBase;
import com.nova3.client.banco.BancoCliente;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.apps.AppsBase;
import com.nova3.client.movil.fotos.FotosCliente;
import com.nova3.client.movil.mapa.MapaCliente;
import com.nova3.client.peluches.PeluchesCliente;
import com.nova3.client.prueba.PruebaCI;
import net.fabricmc.api.ClientModInitializer;

/** Entrada de cliente: dibujado, pantallas y teclas. El servidor dedicado no carga nada de esto. */
public class Nova3Cliente implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        PanelCliente.registrar();
        SeccionesBase.registrar();
        com.nova3.client.admin.moderar.ModeracionCliente.registrar();
        MovilCliente.registrar();
        AppsBase.registrar();
        BancoCliente.registrar();
        FotosCliente.registrar();
        com.nova3.client.movil.minegram.MinegramCliente.registrar();
        MapaCliente.registrar();
        PeluchesCliente.registrar();
        com.nova3.client.pociones.PocionesCliente.registrar();
        com.nova3.client.movil.llamadas.LlamadasCliente.registrar();
        com.nova3.client.admin.reportes.ReportesCliente.registrar();
        com.nova3.client.tienda.TiendaCliente.registrar();
        // la prueba automática de la CI: solo con -Dnova3.prueba=true
        PruebaCI.registrar();
    }
}
