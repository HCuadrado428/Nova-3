package com.nova3.movil.apps;

import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import com.nova3.movil.Movil;
import com.nova3.movil.datos.DatosMovil;
import com.nova3.movil.red.MovilRed;
import net.minecraft.server.level.ServerPlayer;

/** La app Ajustes: por ahora, el fondo de pantalla. Se guarda en el servidor, así que te sigue de un PC a otro. */
public final class Ajustes {

    private Ajustes() {}

    public static final AppMovil APP = Apps.registrar(new AppMovil("ajustes", 90));

    /** Cuántos fondos de pantalla hay. */
    public static final int FONDOS = 4;
    private static final String FONDO = "fondo";

    public static void registrar() {
        MovilRed.alRecibir(APP.id(), "fondo", (j, datos) -> ponerFondo(j, datos.readVarInt()));
    }

    public static int fondo(ServerPlayer j) {
        return DatosMovil.de(j.server).app(j.getUUID(), APP.id()).getInt(FONDO);
    }

    /** Cambia el fondo. Un fondo que no existe se ignora. */
    public static boolean ponerFondo(ServerPlayer j, int cual) {
        if (cual < 0 || cual >= FONDOS) return false;
        DatosMovil datos = DatosMovil.de(j.server);
        datos.app(j.getUUID(), APP.id()).putInt(FONDO, cual);
        datos.cambiado();
        Movil.enviarDatos(j, APP.id());
        return true;
    }
}
