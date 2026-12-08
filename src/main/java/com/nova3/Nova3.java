package com.nova3;

import com.nova3.admin.Panel;
import com.nova3.admin.Vanish;
import com.nova3.banco.Banco;
import com.nova3.config.Config;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.Movil;
import com.nova3.movil.mapa.Mapa;
import com.nova3.peluches.PelucheEventos;
import com.nova3.peluches.Peluches;
import com.nova3.registro.Pestanas;
import com.nova3.registro.Sonidos;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entrada común del mod (cliente y servidor). Aquí solo se llama al {@code registrar()} de cada sistema;
 * lo de cliente va en {@code src/client} y nunca se usa desde aquí.
 */
public class Nova3 implements ModInitializer {

    public static final String MODID = "nova3";
    public static final Logger LOG = LoggerFactory.getLogger("Nova 3");

    /** Un identificador del mod: {@code nova3:<ruta>}. */
    public static ResourceLocation id(String ruta) {
        return new ResourceLocation(MODID, ruta);
    }

    @Override
    public void onInitialize() {
        // la configuración se lee al arrancar el servidor (también el de un mundo de un jugador)
        ServerLifecycleEvents.SERVER_STARTING.register(servidor -> Config.SERVIDOR.cargar(
                FabricLoader.getInstance().getConfigDir().resolve("nova3-servidor.toml")));
        Sonidos.registrar();
        Pestanas.registrar();
        // cada sistema mete sus objetos en la pestaña: salen en este orden
        Movil.registrar();
        Banco.registrar();
        com.nova3.movil.minegram.Minegram.registrar();
        Peluches.registrar();
        Panel.registrar();
        com.nova3.admin.reportes.Reportes.registrar();
        com.nova3.tienda.Tienda.registrar();
        PelucheEventos.registrar();
        Mapa.registrar();
        com.nova3.pociones.Pociones.registrar();
        // donde se juntan dos sistemas: el vanish de los admins decide quién puede abrirles un chat
        Chats.permisoAbrir = Chats.permisoAbrir.and(Vanish::dejaAbrirChat);
        Agenda.verConectado = Agenda.verConectado.and((para, quien) -> !Vanish.esta(quien) || Vanish.puedeVer(para));
        Agenda.comoDesconectado = Vanish::esta;
        LOG.info("Nova 3 cargado");
    }
}
