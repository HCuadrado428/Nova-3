package com.nova3.movil.llamadas.voz;

import com.nova3.movil.llamadas.Voz;
import com.nova3.pociones.VocesPociones;
import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EntitySoundPacketEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.LocationalSoundPacketEvent;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.PacketEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;
import de.maxhenkel.voicechat.api.packets.StaticSoundPacket;

import java.util.Set;
import java.util.UUID;

/**
 * El enganche con Simple Voice Chat, lo más fino posible: la regla de a quién se reenvía está en {@link Voz} (Java puro,
 * probada sin el chat de voz). Esta clase solo la carga el propio chat de voz, por el punto de entrada {@code voicechat}
 * de {@code fabric.mod.json}: sin él instalado nadie la toca y el mod arranca igual.
 *
 * <ul>
 *   <li>Cada paquete del micro de alguien que está en una llamada se manda también a los demás de la llamada como sonido
 *       estático (sin posición): se oye a cualquier distancia y en cualquier dimensión.</li>
 *   <li>A quien ya le llega por el móvil se le quita la copia normal de cercanía, para que no lo oiga dos veces si están
 *       al lado. A los demás que estén cerca les sigue llegando como siempre.</li>
 *   <li>Si los dos están en el mismo grupo del chat de voz, no se hace nada: ya se oyen. A quien tiene el chat de voz
 *       apagado no se le manda, y lo que otro plugin haya cancelado tampoco se reenvía.</li>
 *   <li>Las pociones de voz cambian el audio del paquete aquí, antes de que se reparta ({@link VocesPociones}). Un
 *       paquete cancelado (alguien silenciado por otro plugin) no se toca.</li>
 *   <li>El micro se escucha con prioridad baja ({@link #PRIORIDAD_MICRO}): los demás plugins van antes y, si alguno lo
 *       cancela, el chat de voz deja de repartir el evento y aquí no llega (ni se gasta nada en cambiarlo). A cambio,
 *       un plugin que grabe o mire el audio oye la voz sin la poción.</li>
 * </ul>
 */
public class PluginVoz implements VoicechatPlugin {

    /** Prioridad del evento del micro: en Simple Voice Chat, cuanto más alta, antes; esta va detrás de casi todo. */
    public static final int PRIORIDAD_MICRO = -1000;

    private static volatile VoicechatServerApi api;

    @Override
    public String getPluginId() {
        return "nova3_llamadas";
    }

    @Override
    public void initialize(VoicechatApi base) {
        // el Opus de verdad, para la prueba de ida y vuelta (con el chat de voz en las GameTests)
        VocesPociones.fabricaOpus = () -> new CodecOpus(base);
    }

    @Override
    public void registerEvents(EventRegistration r) {
        r.registerEvent(VoicechatServerStartedEvent.class, e -> {
            api = e.getVoicechat();
            Voz.activar(PluginVoz::conectado);
            VoicechatServerApi a = api;
            VocesPociones.conectar(() -> new CodecOpus(a));
        });
        r.registerEvent(VoicechatServerStoppedEvent.class, e -> {
            api = null;
            Voz.desactivar();
            VocesPociones.desconectar();
        });
        r.registerEvent(MicrophonePacketEvent.class, PluginVoz::micro, PRIORIDAD_MICRO);
        r.registerEvent(EntitySoundPacketEvent.class, PluginVoz::quitarCopia);
        r.registerEvent(LocationalSoundPacketEvent.class, PluginVoz::quitarCopia);
    }

    private static boolean conectado(UUID quien) {
        VoicechatServerApi a = api;
        if (a == null) return false;
        VoicechatConnection c = a.getConnectionOf(quien);
        return c != null && c.isInstalled() && !c.isDisabled();
    }

    private static boolean mismoGrupo(VoicechatConnection a, VoicechatConnection b) {
        Group ga = a.getGroup(), gb = b.getGroup();
        return ga != null && gb != null && ga.getId().equals(gb.getId());
    }

    @SuppressWarnings("deprecation")
    private static void micro(MicrophonePacketEvent e) {
        VoicechatServerApi a = api;
        VoicechatConnection yo = e.getSenderConnection();
        // si otro plugin lo ha parado (le ha silenciado, por ejemplo), tampoco va por el móvil
        if (a == null || yo == null || e.isCancelled()) return;
        UUID mio = yo.getPlayer().getUuid();
        // las pociones de voz: se cambia el paquete antes de repartirlo, así lo oyen cambiado todos (también por el móvil)
        VocesPociones.alMicro(mio, e.isCancelled(), e.getPacket()::getOpusEncodedData, e.getPacket()::setOpusEncodedData);
        Voz.marcarHabla(mio, System.currentTimeMillis());
        Set<UUID> destinos = Voz.destinos(mio);
        if (destinos.isEmpty()) return;
        StaticSoundPacket paquete = null;
        for (UUID otro : destinos) {
            VoicechatConnection c = a.getConnectionOf(otro);
            // a quien tiene el chat de voz apagado (o no lo tiene) no se le manda nada
            if (c == null || !c.isInstalled() || c.isDisabled() || mismoGrupo(yo, c)) continue;
            if (paquete == null) paquete = e.getPacket().toStaticSoundPacket();
            a.sendStaticSoundPacketTo(c, paquete);
        }
    }

    private static void quitarCopia(PacketEvent<?> e) {
        VoicechatConnection de = e.getSenderConnection(), para = e.getReceiverConnection();
        if (de == null || para == null || mismoGrupo(de, para)) return;
        if (Voz.quitarCopia(de.getPlayer().getUuid(), para.getPlayer().getUuid())) e.cancel();
    }
}
