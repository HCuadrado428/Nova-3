package com.nova3.admin.reportes;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.UUID;

/**
 * Un reporte: lo que un jugador ha pedido a los admins (desde la app Ayuda del móvil o con {@code /ayuda}) y lo que
 * ha pasado con él. Lo que viene de una versión más nueva y esta no entiende se conserva en {@link #otros}.
 */
public final class Reporte {

    /** Los tipos: reportar a un jugador, un fallo del juego, una pregunta u otra cosa. */
    public static final int JUGADOR = 0, BUG = 1, PREGUNTA = 2, OTRO = 3, TIPOS = 4;
    /** En qué está: nadie lo ha cogido, un admin lo está atendiendo o ya se ha respondido y cerrado. */
    public static final int ABIERTO = 0, ATENDIENDO = 1, CERRADO = 2;

    static final String[] CONOCIDAS = {"n", "cuando", "autor", "autor_nombre", "tipo", "contra", "contra_nombre", "contra_admin",
            "texto", "foto", "dimension", "x", "y", "z", "estado", "atiende", "atiende_nombre", "cerrado", "cerrado_por",
            "cerrado_por_nombre", "en_vanish", "respuesta", "visto", "foto_borrada", "video_ms", "video_bytes"};

    public final long n, cuando;
    public final UUID autor;
    public final String autorNombre;
    /** Uno de los de arriba o, si viene de una versión más nueva, otro número (se conserva; se enseña con {@link #tipoMostrado}). */
    public final int tipo;
    /** A quién se reporta (null: a nadie). */
    public final UUID contra;
    public final String contraNombre;
    /** Si cuando se hizo, aquel contra quien va era admin (op o con un rango que da el panel): entonces solo lo ven los op. */
    public final boolean contraAdmin;
    public final String texto;
    /** Una foto o un vídeo de la galería de su autor ("" si no lleva): si es un vídeo, {@link #videoMs} no es 0. */
    public final String foto;
    /** Dónde estaba su autor al hacerlo. */
    public final String dimension;
    public final int x, y, z;

    public int estado = ABIERTO;
    /** Quién lo está atendiendo (null: nadie). */
    public UUID atiende;
    public String atiendeNombre = "";
    /** Quién lo cerró, cuándo, si estaba en vanish (al jugador se le dice entonces «el staff») y lo que le respondió. */
    public UUID cerradoPor;
    public String cerradoPorNombre = "";
    public long cerrado;
    public boolean enVanish;
    public String respuesta = "";
    /** Si su autor ya ha visto la respuesta en el móvil. */
    public boolean visto = true;
    /**
     * Si su autor ha borrado la foto de su galería con el reporte sin cerrar: el archivo se conserva para los admins
     * hasta que se cierre, y entonces se borra de verdad.
     */
    public boolean fotoBorrada;
    /**
     * Si lo adjunto es un vídeo: lo que dura (ms) y lo que ocupa su archivo (bytes); 0 si es una foto. Se guarda al
     * hacerlo para poder mandarlo entero aunque su autor lo borre de la galería (se conserva, como una foto).
     */
    public int videoMs, videoBytes;
    CompoundTag otros;

    /** Si lo adjunto es un vídeo. */
    public boolean conVideo() {
        return videoBytes > 0;
    }

    /** El tipo que se enseña: los que esta versión no conoce (de una más nueva, por ejemplo), como «Otro». */
    public static int tipoMostrado(int tipo) {
        return tipo >= 0 && tipo < TIPOS ? tipo : OTRO;
    }

    public Reporte(long n, long cuando, UUID autor, String autorNombre, int tipo, UUID contra, String contraNombre, boolean contraAdmin,
                   String texto, String foto, String dimension, int x, int y, int z) {
        this.n = n;
        this.cuando = cuando;
        this.autor = autor;
        this.autorNombre = autorNombre;
        this.tipo = tipo;
        this.contra = contra;
        this.contraNombre = contraNombre;
        this.contraAdmin = contraAdmin;
        this.texto = texto;
        this.foto = foto;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public boolean cerrado() {
        return estado == CERRADO;
    }

    CompoundTag guardar() {
        CompoundTag t = otros == null ? new CompoundTag() : otros.copy();
        t.putLong("n", n);
        t.putLong("cuando", cuando);
        t.putUUID("autor", autor);
        t.putString("autor_nombre", autorNombre);
        t.putInt("tipo", tipo);
        if (contra != null) t.putUUID("contra", contra);
        t.putString("contra_nombre", contraNombre);
        t.putBoolean("contra_admin", contraAdmin);
        t.putString("texto", texto);
        t.putString("foto", foto);
        t.putString("dimension", dimension);
        t.putInt("x", x);
        t.putInt("y", y);
        t.putInt("z", z);
        t.putInt("estado", estado);
        if (atiende != null) t.putUUID("atiende", atiende);
        t.putString("atiende_nombre", atiendeNombre);
        t.putLong("cerrado", cerrado);
        if (cerradoPor != null) t.putUUID("cerrado_por", cerradoPor);
        t.putString("cerrado_por_nombre", cerradoPorNombre);
        t.putBoolean("en_vanish", enVanish);
        t.putString("respuesta", respuesta);
        t.putBoolean("visto", visto);
        t.putBoolean("foto_borrada", fotoBorrada);
        if (conVideo()) {
            t.putInt("video_ms", videoMs);
            t.putInt("video_bytes", videoBytes);
        }
        return t;
    }

    /** El reporte guardado en ese tag, o null si le falta lo imprescindible. */
    static Reporte cargar(CompoundTag t) {
        if (!t.contains("n", Tag.TAG_LONG) || !t.hasUUID("autor")) return null;
        Reporte r = new Reporte(t.getLong("n"), t.getLong("cuando"), t.getUUID("autor"), t.getString("autor_nombre"),
                t.getInt("tipo"), t.hasUUID("contra") ? t.getUUID("contra") : null, t.getString("contra_nombre"),
                t.getBoolean("contra_admin"), t.getString("texto"), t.getString("foto"), t.getString("dimension"),
                t.getInt("x"), t.getInt("y"), t.getInt("z"));
        int estado = t.getInt("estado");
        r.estado = estado >= ABIERTO && estado <= CERRADO ? estado : ABIERTO;
        r.atiende = t.hasUUID("atiende") ? t.getUUID("atiende") : null;
        r.atiendeNombre = t.getString("atiende_nombre");
        r.cerrado = t.getLong("cerrado");
        r.cerradoPor = t.hasUUID("cerrado_por") ? t.getUUID("cerrado_por") : null;
        r.cerradoPorNombre = t.getString("cerrado_por_nombre");
        r.enVanish = t.getBoolean("en_vanish");
        r.respuesta = t.getString("respuesta");
        r.visto = !t.contains("visto") || t.getBoolean("visto");
        r.fotoBorrada = t.getBoolean("foto_borrada");
        r.videoMs = Math.max(0, t.getInt("video_ms"));
        r.videoBytes = Math.max(0, t.getInt("video_bytes"));

        CompoundTag resto = t.copy();
        for (String clave : CONOCIDAS) resto.remove(clave);
        r.otros = resto.isEmpty() ? null : resto;
        return r;
    }
}
