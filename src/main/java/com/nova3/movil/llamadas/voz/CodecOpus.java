package com.nova3.movil.llamadas.voz;

import com.nova3.pociones.voz.Hablantes;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;

/**
 * El decodificador y el codificador Opus del propio chat de voz para la voz de un jugador con una poción de voz (cada
 * uno guarda estado entre paquetes, así que uno por jugador). Solo lo crea {@link PluginVoz}.
 */
final class CodecOpus implements Hablantes.Codec {

    private final OpusDecoder decodificador;
    private final OpusEncoder codificador;

    CodecOpus(VoicechatApi api) {
        OpusDecoder d = api.createDecoder();
        if (d == null) throw new IllegalStateException("el chat de voz no da decodificador Opus");
        OpusEncoder c;
        try {
            c = api.createEncoder();
        } catch (RuntimeException e) {
            d.close();
            throw e;
        }
        if (c == null) {
            d.close();
            throw new IllegalStateException("el chat de voz no da codificador Opus");
        }
        decodificador = d;
        codificador = c;
    }

    @Override
    public short[] decodificar(byte[] opus) {
        return decodificador.decode(opus);
    }

    @Override
    public byte[] codificar(short[] pcm) {
        return codificador.encode(pcm);
    }

    @Override
    public void reiniciar() {
        decodificador.resetState();
        codificador.resetState();
    }

    @Override
    public void cerrar() {
        // aunque cerrar uno falle, el otro se cierra igual
        try {
            if (!decodificador.isClosed()) decodificador.close();
        } finally {
            if (!codificador.isClosed()) codificador.close();
        }
    }
}
