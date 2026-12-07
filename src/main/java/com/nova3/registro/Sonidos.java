package com.nova3.registro;

import com.nova3.Nova3;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/** Los sonidos del mod. Cada uno tiene su entrada en {@code assets/nova3/sounds.json}. */
public final class Sonidos {

    private Sonidos() {}

    public static final SoundEvent PEL_CHIRRIDO = registrar("pel_chirrido");
    public static final SoundEvent PEL_ABRAZO = registrar("pel_abrazo");
    public static final SoundEvent PEL_CANSADO = registrar("pel_cansado");
    public static final SoundEvent PEL_POF = registrar("pel_pof");

    public static final SoundEvent MOVIL_CLIC = registrar("movil_clic");
    public static final SoundEvent MOVIL_ALARMA = registrar("movil_alarma");
    public static final SoundEvent MOVIL_MENSAJE = registrar("movil_mensaje");
    public static final SoundEvent MOVIL_FOTO = registrar("movil_foto");
    public static final SoundEvent MOVIL_TONO = registrar("movil_tono");
    public static final SoundEvent MOVIL_ESPERA = registrar("movil_espera");
    public static final SoundEvent MOVIL_COLGAR = registrar("movil_colgar");

    private static SoundEvent registrar(String nombre) {
        ResourceLocation id = Nova3.id(nombre);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    /** No hace nada: llamarlo carga la clase y, con ella, registra los sonidos. */
    public static void registrar() {}
}
