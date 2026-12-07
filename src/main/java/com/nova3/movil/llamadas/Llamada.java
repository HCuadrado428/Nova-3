package com.nova3.movil.llamadas;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Una llamada (o videollamada) en curso, en memoria: si se reinicia el servidor, se corta. Entre dos personas o de un
 * grupo de chat. La decide y la cambia solo {@link Llamadas}.
 */
public final class Llamada {

    /** Cómo está cada uno: le está sonando, o ya está dentro (quien llama está dentro desde el principio). */
    public static final int SONANDO = 0, DENTRO = 1;
    /** Su cámara: apagada, la de delante (se le ve a él, dibujado en el móvil del otro) o la de atrás (vídeo). */
    public static final int CAM_NO = 0, CAM_DELANTERA = 1, CAM_TRASERA = 2;

    /** Una persona de la llamada. */
    public static final class Miembro {
        public final UUID id;
        public final String nombre;
        public int estado;
        public int camara = CAM_NO;
        public boolean silenciado;
        /** Cuándo entró (ms), o -1 si aún le está sonando. */
        long entro = -1;
        /** El último fotograma de su cámara de atrás que se ha reenviado (para la prueba en el juego). */
        byte[] ultimoFotograma;

        Miembro(UUID id, String nombre, int estado) {
            this.id = id;
            this.nombre = nombre;
            this.estado = estado;
        }
    }

    public final int id;
    /** Quien llama. */
    public final UUID quien;
    /** El chat de grupo al que se ha llamado, o -1 si es entre dos. */
    public final int chat;
    /** El nombre del grupo (vacío si es entre dos). */
    public final String grupo;
    /** Si alguien ha encendido la cámara alguna vez (o se llamó por videollamada). */
    public boolean video;
    /** Cuándo empezó a sonar y cuándo la cogió el primero (ms; -1 si nadie la ha cogido aún). */
    public final long creada;
    public long inicio = -1;
    final LinkedHashMap<UUID, Miembro> miembros = new LinkedHashMap<>();
    /** Todos a los que se ha llamado, aunque ya no estén (para el registro de moderación). */
    final List<String> llamados = new ArrayList<>();
    final List<UUID> llamadosIds = new ArrayList<>();
    /** Quienes han llamado a alguien de esta llamada y les ha dado «ocupado»: solo la primera vez cuenta como perdida. */
    final Set<UUID> ocupadoAvisado = new HashSet<>();
    /** Los que tienen puesta su parte en la regla de la voz por esta llamada (para cambiar solo la suya). */
    Set<UUID> vozPuesta = new HashSet<>();

    Llamada(int id, UUID quien, int chat, String grupo, boolean video, long creada) {
        this.id = id;
        this.quien = quien;
        this.chat = chat;
        this.grupo = grupo;
        this.video = video;
        this.creada = creada;
    }

    public boolean esGrupo() {
        return chat >= 0;
    }

    public Miembro miembro(UUID id) {
        return miembros.get(id);
    }

    public List<Miembro> miembros() {
        return new ArrayList<>(miembros.values());
    }

    /** Los que ya están dentro. */
    public List<Miembro> dentro() {
        List<Miembro> l = new ArrayList<>();
        for (Miembro m : miembros.values())
            if (m.estado == DENTRO) l.add(m);
        return l;
    }

    public int cuantos(int estado) {
        int n = 0;
        for (Miembro m : miembros.values())
            if (m.estado == estado) n++;
        return n;
    }
}
