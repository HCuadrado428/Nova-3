package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.fotos.DatosFotos;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.fotos.Imagenes;
import com.nova3.movil.minegram.DatosMinegram;
import com.nova3.movil.minegram.Info;
import com.nova3.movil.minegram.Minegram;
import com.nova3.movil.red.Bajadas;
import com.nova3.movil.red.MovilRed;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/**
 * Minegram en el servidor: publicar (solo fotos tuyas), el pie, me gusta, comentarios, seguir, el inicio por páginas,
 * quién puede bajar una foto publicada, los avisos agrupados, el vanish, los topes y el archivo. Se pide todo como lo
 * pediría un cliente ({@link MovilRed#despachar}) y se mira lo que contesta el servidor ({@link MovilRed#salida}).
 */
public class MinegramPruebas implements FabricGameTest {

    private static final String APP = "minegram";

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static ServerPlayer jugador(GameTestHelper h, String nombre) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(nombre.getBytes()), nombre));
        j.getInventory().clearContent();
        j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        Agenda.revisar(j);
        return j;
    }

    private static MinecraftServer servidor(GameTestHelper h) {
        return h.getLevel().getServer();
    }

    private static FriendlyByteBuf buf(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        escribir.accept(b);
        return b;
    }

    private record Envio(UUID para, String app, String tipo, FriendlyByteBuf datos) {
        boolean es(ServerPlayer j, String queApp, String queTipo) {
            return para.equals(j.getUUID()) && app.equals(queApp) && tipo.equals(queTipo);
        }

        FriendlyByteBuf leer() {
            return new FriendlyByteBuf(datos.copy());
        }
    }

    /** Hace algo (con el disco de las fotos en este hilo) y devuelve todo lo que el servidor ha mandado mientras. */
    private static List<Envio> capturar(Runnable que) {
        List<Envio> enviado = new ArrayList<>();
        BiConsumer<ServerPlayer, FriendlyByteBuf> antes = MovilRed.salida;
        Executor discoAntes = Fotos.disco;
        MovilRed.salida = (quien, b) -> enviado.add(new Envio(quien.getUUID(), b.readUtf(), b.readUtf(), b));
        Fotos.disco = Runnable::run;
        try {
            que.run();
        } finally {
            MovilRed.salida = antes;
            Fotos.disco = discoAntes;
        }
        return enviado;
    }

    private static FriendlyByteBuf ultimo(List<Envio> enviado, ServerPlayer j, String tipo) {
        for (int i = enviado.size() - 1; i >= 0; i--)
            if (enviado.get(i).es(j, APP, tipo)) return enviado.get(i).leer();
        return null;
    }

    private static int cuantos(List<Envio> enviado, ServerPlayer j, String tipo) {
        int n = 0;
        for (Envio e : enviado)
            if (e.es(j, APP, tipo)) n++;
        return n;
    }

    private static boolean pedir(ServerPlayer j, String accion, Consumer<FriendlyByteBuf> escribir) {
        return MovilRed.despachar(j, APP, accion, buf(escribir));
    }

    /** Un JPEG pequeño (un degradado). */
    private static byte[] degradado(int w, int h, int tono) {
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) px[y * w + x] = ((x * 255 / w) << 16) | ((y * 255 / h) << 8) | tono;
        return Imagenes.jpeg(Imagenes.deEnteros(px, w, h), 0.9F);
    }

    /** Una foto de verdad (con su archivo) en la galería de ese jugador. */
    private static String foto(GameTestHelper h, ServerPlayer j) {
        try {
            return Fotos.guardarYa(servidor(h), j.getUUID(), degradado(60, 80, 0x40)).id;
        } catch (Exception e) {
            throw new GameTestAssertException("no se puede guardar una foto de prueba: " + e);
        }
    }

    /** Publica como lo haría el cliente. @return el motivo («» si ha salido bien) y el número */
    private static String publicarPidiendo(ServerPlayer j, String foto, String pie) {
        Minegram.reiniciarTopes();
        List<Envio> e = capturar(() -> pedir(j, "publicar", b -> {
            b.writeUtf(foto);
            b.writeUtf(pie);
        }));
        FriendlyByteBuf r = ultimo(e, j, "publicada");
        comprobar(r != null, "al publicar no contesta");
        return r.readUtf();
    }

    /** Publica una foto nueva de ese jugador y devuelve su publicación. */
    private static DatosMinegram.Publicacion publicacion(GameTestHelper h, ServerPlayer j, String pie) {
        String f = foto(h, j);
        String motivo = publicarPidiendo(j, f, pie);
        comprobar(motivo.isEmpty(), "no se publica una foto propia: " + motivo);
        return DatosMinegram.de(servidor(h)).deFoto(f);
    }

    private static void megusta(ServerPlayer j, long n, boolean dar) {
        Minegram.reiniciarTopes();
        pedir(j, "megusta", b -> {
            b.writeVarLong(n);
            b.writeBoolean(dar);
        });
    }

    private static void comentar(ServerPlayer j, long n, String texto) {
        Minegram.reiniciarTopes();
        pedir(j, "comentar", b -> {
            b.writeVarLong(n);
            b.writeUtf(texto);
        });
    }

    private static void seguir(ServerPlayer j, ServerPlayer a, boolean si) {
        Minegram.reiniciarTopes();
        pedir(j, "seguir", b -> {
            b.writeUUID(a.getUUID());
            b.writeBoolean(si);
        });
    }

    private static DatosMinegram.Perfil perfil(GameTestHelper h, ServerPlayer j) {
        pedir(j, "hola", b -> {});
        return DatosMinegram.de(servidor(h)).perfil(j.getUUID());
    }

    // ------------------------------------------------------------------ publicar

    /** Solo se publican fotos propias, cada una una vez; las de otro o las que no existen, no. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void publicarSoloFotosTuyas(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_pub_ana"), b = jugador(h, "mg_pub_beto");
        String deAna = foto(h, a);
        comprobar(publicarPidiendo(b, deAna, "robada").equals(Minegram.NO_HAY), "se publica la foto de otro");
        comprobar(publicarPidiendo(a, "00000000deadbeef", "").equals(Minegram.NO_HAY), "se publica una foto que no existe");
        comprobar(publicarPidiendo(a, "no es un id", "").equals(Minegram.NO_HAY), "se publica algo que no es una foto");
        comprobar(DatosMinegram.de(servidor(h)).deFoto(deAna) == null, "la foto quedó publicada sin querer");
        comprobar(publicarPidiendo(a, deAna, "Mi primera foto").isEmpty(), "no se publica una foto propia");
        DatosMinegram.Publicacion p = DatosMinegram.de(servidor(h)).deFoto(deAna);
        comprobar(p != null && p.autor.equals(a.getUUID()) && p.pie.equals("Mi primera foto"), "la publicación no queda bien");
        comprobar(publicarPidiendo(a, deAna, "otra vez").equals(Minegram.YA), "se publica dos veces la misma foto");
        // publicar crea el perfil
        comprobar(DatosMinegram.de(servidor(h)).perfil(a.getUUID()) != null, "publicar no crea el perfil");
        h.succeed();
    }

    /** El pie: limpio (sin «§» ni caracteres de control), sin espacios a los lados, de 200 como mucho, y puede ir vacío. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void pieValidado(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_pie_ana");
        MinecraftServer s = servidor(h);
        String f1 = foto(h, a);
        comprobar(publicarPidiendo(a, f1, "x".repeat(Minegram.MAX_PIE + 1)).equals(Minegram.PIE), "entra un pie de más de 200");
        comprobar(DatosMinegram.de(s).deFoto(f1) == null, "con el pie largo queda publicada");
        comprobar(publicarPidiendo(a, f1, "  §cHola\u0007 mundo  ").isEmpty(), "no entra un pie con cosas raras");
        comprobar(DatosMinegram.de(s).deFoto(f1).pie.equals("cHola mundo"), "el pie no se limpia: «" + DatosMinegram.de(s).deFoto(f1).pie + "»");
        String f2 = foto(h, a);
        comprobar(publicarPidiendo(a, f2, "   ​  ").isEmpty(), "no se puede publicar sin pie");
        comprobar(DatosMinegram.de(s).deFoto(f2).pie.isEmpty(), "un pie invisible se queda");
        String f3 = foto(h, a);
        comprobar(publicarPidiendo(a, f3, "y".repeat(Minegram.MAX_PIE)).isEmpty(), "no entra un pie de 200 justos");
        // la presentación: 80 como mucho, limpia
        perfil(h, a);
        comprobar(!Minegram.ponerBio(a, "z".repeat(Minegram.MAX_BIO + 1)), "entra una presentación de más de 80");
        comprobar(Minegram.ponerBio(a, " Constructora §ade castillos "), "no entra una presentación normal");
        comprobar(DatosMinegram.de(s).perfil(a.getUUID()).bio.equals("Constructora ade castillos"), "la presentación no se limpia");
        h.succeed();
    }

    // ------------------------------------------------------------------ me gusta

    /** Dar, no duplicar, quitar y el contador; lo que se manda es el número, no la lista. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void meGusta(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_mg_ana"), b = jugador(h, "mg_mg_beto"), c = jugador(h, "mg_mg_carla");
        DatosMinegram.Publicacion p = publicacion(h, a, "me gusta");
        megusta(b, p.n, true);
        megusta(b, p.n, true);
        comprobar(p.megusta.size() == 1 && p.megusta.contains(b.getUUID()), "el me gusta se duplica o no entra: " + p.megusta.size());
        megusta(c, p.n, true);
        comprobar(p.megusta.size() == 2, "el segundo me gusta no cuenta");
        List<Envio> e = capturar(() -> megusta(b, p.n, false));
        comprobar(p.megusta.size() == 1 && !p.megusta.contains(b.getUUID()), "no se quita el me gusta");
        Info.Publicacion i = Info.Publicacion.leer(ultimo(e, b, "publicacion"));
        comprobar(i.megusta() == 1 && !i.meGusta(), "al quitar no se contesta bien: " + i.megusta() + " " + i.meGusta());
        megusta(b, p.n, false);
        comprobar(p.megusta.size() == 1, "quitar dos veces cambia el contador");
        // a una que no existe, nada
        List<Envio> e2 = capturar(() -> megusta(b, 999_999_999L, true));
        comprobar(ultimo(e2, b, "no_hay") != null, "a una publicación que no existe no se contesta «no hay»");
        h.succeed();
    }

    /** Una publicación con muchos me gusta y comentarios ocupa poco en la red: van contadores, no listas. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void paqueteSinListas(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_pq_ana");
        DatosMinegram.Publicacion p = publicacion(h, a, "famosa");
        for (int i = 0; i < 500; i++) p.megusta.add(UUID.randomUUID());
        for (int i = 0; i < 300; i++) DatosMinegram.de(servidor(h)).comentar(p, a.getUUID(), "comentario número " + i, i, 5000);
        List<Envio> e = capturar(() -> pedir(a, "ver", b -> b.writeVarLong(p.n)));
        FriendlyByteBuf r = ultimo(e, a, "publicacion");
        comprobar(r != null && r.readableBytes() < 200, "la publicación ocupa " + (r == null ? -1 : r.readableBytes()) + " bytes");
        Info.Publicacion i = Info.Publicacion.leer(r);
        comprobar(i.megusta() == 500 && i.comentarios() == 300, "los contadores no cuadran");
        // y los comentarios, por páginas
        List<Envio> e2 = capturar(() -> pedir(a, "comentarios", b -> {
            b.writeVarLong(p.n);
            b.writeLong(Long.MAX_VALUE);
        }));
        FriendlyByteBuf c = ultimo(e2, a, "comentarios");
        c.readVarLong();
        comprobar(c.readBoolean() && c.readBoolean(), "la primera página de comentarios no dice que hay más");
        List<Info.Comentario> l = c.readList(Info.Comentario::leer);
        comprobar(l.size() == Minegram.POR_PAGINA_COMENTARIOS && l.get(0).n() > l.get(1).n(), "la página de comentarios viene mal");
        h.succeed();
    }

    // ------------------------------------------------------------------ comentarios

    /** Escribir, borrar los tuyos; el autor de la publicación borra cualquiera; los demás, no. Y textos validados. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void comentarios(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_com_ana"), b = jugador(h, "mg_com_beto"), c = jugador(h, "mg_com_carla");
        DatosMinegram.Publicacion p = publicacion(h, a, "comentad");
        comentar(b, p.n, "  ¡Qué bonita!  ");
        comentar(c, p.n, "Me encanta");
        comentar(c, p.n, "   ");
        comentar(c, p.n, "​​");
        comentar(c, p.n, "x".repeat(Minegram.MAX_COMENTARIO + 1));
        comprobar(p.comentarios.size() == 2, "deberían entrar 2 comentarios y han entrado " + p.comentarios.size());
        DatosMinegram.Comentario deBeto = p.comentarios.firstEntry().getValue(), deCarla = p.comentarios.lastEntry().getValue();
        comprobar(deBeto.texto.equals("¡Qué bonita!"), "el comentario no se limpia");
        // Carla no puede borrar el de Beto
        comprobar(!Minegram.borrarComentario(c, p.n, deBeto.n), "se borra el comentario de otro");
        comprobar(pedir(c, "borrar_comentario", x -> {
            x.writeVarLong(p.n);
            x.writeVarLong(deBeto.n);
        }) && p.comentarios.containsKey(deBeto.n), "pidiéndolo se borra el comentario de otro");
        // Carla sí el suyo
        comprobar(Minegram.borrarComentario(c, p.n, deCarla.n) && !p.comentarios.containsKey(deCarla.n), "no se borra un comentario propio");
        // Ana, la autora, el de Beto
        comprobar(Minegram.borrarComentario(a, p.n, deBeto.n) && p.comentarios.isEmpty(), "la autora no puede borrar un comentario");
        // lo que se manda: puedo borrar el mío y el de mi publicación
        comentar(b, p.n, "otra vez");
        List<Envio> e = capturar(() -> pedir(c, "comentarios", x -> {
            x.writeVarLong(p.n);
            x.writeLong(Long.MAX_VALUE);
        }));
        FriendlyByteBuf r = ultimo(e, c, "comentarios");
        r.readVarLong();
        r.readBoolean();
        r.readBoolean();
        List<Info.Comentario> l = r.readList(Info.Comentario::leer);
        comprobar(l.size() == 1 && !l.get(0).puedoBorrar() && l.get(0).nombre().equals("mg_com_beto"), "a Carla le sale que puede borrar el de Beto");
        h.succeed();
    }

    // ------------------------------------------------------------------ seguir

    /** Seguir y dejar de seguir, con los contadores; a uno mismo o a quien no tiene perfil, no. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void seguirYDejar(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_seg_ana"), b = jugador(h, "mg_seg_beto"), sin = jugador(h, "mg_seg_sinperfil");
        MinecraftServer s = servidor(h);
        perfil(h, a);
        perfil(h, b);
        seguir(b, a, true);
        seguir(b, a, true);
        DatosMinegram d = DatosMinegram.de(s);
        comprobar(d.perfil(b.getUUID()).sigue.contains(a.getUUID()) && d.seguidores(a.getUUID()) == 1, "no se sigue bien");
        seguir(a, a, true);
        comprobar(!d.perfil(a.getUUID()).sigue.contains(a.getUUID()), "uno se sigue a sí mismo");
        seguir(b, sin, true);
        comprobar(!d.perfil(b.getUUID()).sigue.contains(sin.getUUID()), "se sigue a quien no usa Minegram");
        List<Envio> e = capturar(() -> {
            Minegram.reiniciarTopes();
            pedir(b, "perfil", x -> x.writeUUID(a.getUUID()));
        });
        Info.Perfil i = Info.Perfil.leer(ultimo(e, b, "perfil"));
        comprobar(i.seguidores() == 1 && i.loSigo() && i.puedoSeguir(), "el perfil no dice que lo sigo");
        seguir(b, a, false);
        comprobar(!d.perfil(b.getUUID()).sigue.contains(a.getUUID()) && d.seguidores(a.getUUID()) == 0, "no se deja de seguir");
        h.succeed();
    }

    // ------------------------------------------------------------------ el inicio

    private static List<Info.Publicacion> paginaInicio(ServerPlayer j, int pestana, long antesDe, boolean[] hayMas) {
        List<Envio> e = capturar(() -> pedir(j, "inicio", b -> {
            b.writeVarInt(pestana);
            b.writeLong(antesDe);
        }));
        FriendlyByteBuf r = ultimo(e, j, "inicio");
        comprobar(r != null && r.readVarInt() == pestana, "el inicio no contesta");
        r.readBoolean();
        hayMas[0] = r.readBoolean();
        return r.readList(Info.Publicacion::leer);
    }

    /** «Siguiendo» (lo mío y de quien sigo) y «Todo», por páginas, de lo más nuevo a lo más viejo y sin repetir. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void inicioPorPaginas(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_ini_ana"), b = jugador(h, "mg_ini_beto"), c = jugador(h, "mg_ini_carla");
        DatosMinegram d = DatosMinegram.de(servidor(h));
        perfil(h, a);
        List<Long> deBeto = new ArrayList<>(), deCarla = new ArrayList<>(), mias = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            deBeto.add(d.nueva(b.getUUID(), String.format("%016x", 0xB0B000L + i), 10, 10, "b" + i, i).n);
            deCarla.add(d.nueva(c.getUUID(), String.format("%016x", 0xCA0000L + i), 10, 10, "c" + i, i).n);
            if (i % 3 == 0) mias.add(d.nueva(a.getUUID(), String.format("%016x", 0xA0A000L + i), 10, 10, "a" + i, i).n);
        }
        d.perfil(b.getUUID(), "mg_ini_beto");
        d.perfil(c.getUUID(), "mg_ini_carla");
        seguir(a, b, true);
        // Siguiendo: las de Beto y las mías, nunca las de Carla
        List<Long> esperadas = new ArrayList<>(deBeto);
        esperadas.addAll(mias);
        esperadas.sort((x, y) -> Long.compare(y, x));
        List<Long> vistas = new ArrayList<>();
        boolean[] mas = {true};
        long antes = Long.MAX_VALUE;
        int paginas = 0;
        while (mas[0] && paginas++ < 10) {
            List<Info.Publicacion> l = paginaInicio(a, Minegram.SIGUIENDO, antes, mas);
            comprobar(l.size() <= Minegram.POR_PAGINA_INICIO, "una página trae demasiadas");
            for (Info.Publicacion p : l) vistas.add(p.n());
            if (!l.isEmpty()) antes = l.get(l.size() - 1).n();
        }
        comprobar(vistas.equals(esperadas), "«Siguiendo» viene mal: " + vistas + " en vez de " + esperadas);
        // Todo: lo de los tres, en orden, sin repetir (puede haber de otras pruebas por medio)
        Set<Long> mias3 = new HashSet<>(deBeto);
        mias3.addAll(deCarla);
        mias3.addAll(mias);
        List<Long> todo = new ArrayList<>();
        mas[0] = true;
        antes = Long.MAX_VALUE;
        paginas = 0;
        while (mas[0] && paginas++ < 200) {
            List<Info.Publicacion> l = paginaInicio(a, Minegram.TODO, antes, mas);
            for (Info.Publicacion p : l) todo.add(p.n());
            if (!l.isEmpty()) antes = l.get(l.size() - 1).n();
        }
        for (int i = 1; i < todo.size(); i++) comprobar(todo.get(i) < todo.get(i - 1), "«Todo» no va en orden o repite");
        comprobar(todo.containsAll(mias3), "en «Todo» faltan publicaciones");
        // se limpia (no tienen fotos de verdad)
        for (long n : new ArrayList<>(todo)) if (mias3.contains(n)) d.quitar(d.publicacion(n));
        h.succeed();
    }

    // ------------------------------------------------------------------ las fotos

    /** Si ese jugador puede bajar la miniatura de esa foto pidiéndola por Minegram. */
    private static boolean puedeBajar(GameTestHelper h, ServerPlayer j, String id) {
        List<Envio> e = capturar(() -> {
            pedir(j, "foto_mini", b -> b.writeUtf(id));
            Bajadas.vaciar(servidor(h));
        });
        boolean llega = false, no = false;
        for (Envio x : e) {
            if (x.es(j, "fotos", "bajada") && x.leer().readUtf().equals("m:" + id)) llega = true;
            if (x.es(j, "fotos", "no_hay") && x.leer().readUtf().equals(id)) no = true;
        }
        comprobar(llega != no, "llega a la vez la foto y «no hay» (o ninguna)");
        return llega;
    }

    /** Una foto privada no la baja nadie más; publicada, cualquiera con móvil; al borrar la publicación, otra vez nadie. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void quienPuedeBajarUnaFotoPublicada(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_baj_ana"), b = jugador(h, "mg_baj_beto");
        String f = foto(h, a);
        comprobar(!puedeBajar(h, b, f), "se baja una foto privada");
        comprobar(publicarPidiendo(a, f, "pública").isEmpty(), "no se publica");
        comprobar(puedeBajar(h, b, f), "no se baja una foto publicada");
        comprobar(Fotos.puedeVer(b, f), "Fotos.puedeVer no deja ver una foto publicada");
        long n = DatosMinegram.de(servidor(h)).deFoto(f).n;
        // otro no puede borrarla
        pedir(b, "borrar", x -> x.writeVarLong(n));
        comprobar(DatosMinegram.de(servidor(h)).publicacion(n) != null, "se borra la publicación de otro");
        pedir(a, "borrar", x -> x.writeVarLong(n));
        comprobar(DatosMinegram.de(servidor(h)).publicacion(n) == null, "no se borra la publicación propia");
        comprobar(!puedeBajar(h, b, f), "tras borrar la publicación se sigue bajando la foto");
        comprobar(puedeBajar(h, a, f) && DatosFotos.de(servidor(h)).foto(f) != null, "al borrar la publicación se va la foto de la galería");
        h.succeed();
    }

    /** Borrar la foto de la galería borra su publicación (y los avisos de ella). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void borrarLaFotoBorraLaPublicacion(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_bf_ana"), b = jugador(h, "mg_bf_beto");
        DatosMinegram.Publicacion p = publicacion(h, a, "se irá");
        megusta(b, p.n, true);
        comprobar(DatosMinegram.de(servidor(h)).perfil(a.getUUID()).avisos.stream().anyMatch(x -> x.pub == p.n), "no hay aviso del me gusta");
        List<Envio> e = capturar(() -> MovilRed.despachar(a, "fotos", "borrar", buf(x -> x.writeUtf(p.foto))));
        comprobar(DatosMinegram.de(servidor(h)).publicacion(p.n) == null, "la publicación sigue tras borrar su foto");
        comprobar(DatosMinegram.de(servidor(h)).perfil(a.getUUID()).avisos.stream().noneMatch(x -> x.pub == p.n), "quedan avisos de una publicación borrada");
        comprobar(ultimo(e, a, "borrada") != null, "al autor no se le dice que su publicación se ha ido");
        h.succeed();
    }

    // ------------------------------------------------------------------ avisos

    /** Muchos me gusta de una foto: un solo aviso con el total; quitar y volver a dar no avisa; el cartel, de vez en cuando. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void avisosAgrupados(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_av_ana");
        DatosMinegram.Publicacion p = publicacion(h, a, "avisos");
        DatosMinegram.Perfil per = DatosMinegram.de(servidor(h)).perfil(a.getUUID());
        Minegram.reiniciarTopes();
        List<Envio> e = capturar(() -> {
            for (int i = 0; i < 5; i++) {
                ServerPlayer x = jugador(h, "mg_av_fan" + i);
                megusta(x, p.n, true);
            }
        });
        comprobar(per.avisos.size() == 1 && per.avisos.peekLast().total == 5, "5 me gusta deberían ser 1 aviso con 5: " + per.avisos.size());
        int carteles = 0;
        for (Envio x : e) {
            if (!x.es(a, APP, "sin_ver")) continue;
            FriendlyByteBuf r = x.leer();
            r.readVarInt();
            if (r.readBoolean()) carteles++;
        }
        comprobar(carteles == 1, "deberían salir 1 cartel y salen " + carteles);
        // quitar y volver a dar: ni aviso nuevo ni más total
        ServerPlayer fan = jugador(h, "mg_av_fan0");
        megusta(fan, p.n, false);
        megusta(fan, p.n, true);
        comprobar(per.avisos.size() == 1 && per.avisos.peekLast().total == 5, "quitar y volver a dar avisa otra vez");
        // comentarios de la misma persona: un aviso; y otro de seguir aparte
        ServerPlayer com = jugador(h, "mg_av_comenta");
        comentar(com, p.n, "uno");
        comentar(com, p.n, "dos");
        perfil(h, com);
        seguir(com, a, true);
        comprobar(per.avisos.size() == 3, "deberían ser 3 avisos (me gusta, comentarios, seguir) y son " + per.avisos.size());
        comprobar(per.sinVer() == 3, "sin ver deberían ser 3");
        DatosMinegram.Aviso deComentarios = per.avisos.stream().filter(x -> x.tipo == Minegram.AVISO_COMENTARIO).findFirst().orElseThrow();
        comprobar(deComentarios.total == 1 && deComentarios.texto.equals("dos"), "los comentarios de uno no se juntan");
        // visto: lo siguiente empieza un grupo nuevo
        pedir(a, "vistos", x -> {});
        comprobar(per.sinVer() == 0, "tras verlos siguen sin ver");
        megusta(jugador(h, "mg_av_tarde"), p.n, true);
        comprobar(per.avisos.size() == 4 && per.sinVer() == 1 && per.avisos.peekLast().total == 1, "tras verlos no empieza un aviso nuevo");
        // tope: muchas publicaciones con un me gusta cada una no pasan de MAX_AVISOS
        ServerPlayer fan2 = jugador(h, "mg_av_fan_mucho");
        for (int i = 0; i < Minegram.MAX_AVISOS + 10; i++) {
            DatosMinegram.Publicacion otra = DatosMinegram.de(servidor(h)).nueva(a.getUUID(), String.format("%016x", 0xAF0000L + i), 10, 10, "", i);
            megusta(fan2, otra.n, true);
        }
        comprobar(per.avisos.size() == Minegram.MAX_AVISOS, "los avisos pasan del tope: " + per.avisos.size());
        // la página de avisos: del más nuevo al más viejo, con su total
        List<Envio> e2 = capturar(() -> pedir(a, "avisos", x -> x.writeLong(Long.MAX_VALUE)));
        FriendlyByteBuf r = ultimo(e2, a, "avisos");
        r.readBoolean();
        comprobar(r.readBoolean(), "la primera página de avisos no dice que hay más");
        List<Info.Aviso> l = r.readList(Info.Aviso::leer);
        comprobar(l.size() == Minegram.POR_PAGINA_AVISOS && l.get(0).n() > l.get(1).n() && l.get(0).nuevo(), "la página de avisos viene mal");
        for (DatosMinegram.Publicacion x : new ArrayList<>(DatosMinegram.de(servidor(h)).todas()))
            if (x.autor.equals(a.getUUID()) && x != p) DatosMinegram.de(servidor(h)).quitar(x);
        h.succeed();
    }

    // ------------------------------------------------------------------ vanish

    /** Si al último «sin_ver» que le llegó a ese jugador le acompañaba el cartel (null si no le llegó ninguno). */
    private static Boolean cartel(List<Envio> enviado, ServerPlayer j) {
        FriendlyByteBuf r = ultimo(enviado, j, "sin_ver");
        if (r == null) return null;
        r.readVarInt();
        return r.readBoolean();
    }

    /**
     * Vanish, como la agenda: quien está en vanish sale al buscar y se le puede seguir (esconderle le delataría, porque a
     * los desconectados sí se les ve). Los avisos que provoca él se apuntan, pero sin cartel para quien no puede verle.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void vanishSeVeComoDesconectadoYAvisaSinCartel(GameTestHelper h) {
        ServerPlayer fantasma = jugador(h, "mgvan_fantasma"), normal = jugador(h, "mgvan_normal"), admin = jugador(h, "mgvan_admin");
        perfil(h, fantasma);
        perfil(h, normal);
        perfil(h, admin);
        BiPredicate<ServerPlayer, UUID> antes = Agenda.verConectado;
        Agenda.verConectado = antes.and((para, quien) -> !quien.equals(fantasma.getUUID()) || para.getUUID().equals(admin.getUUID()));
        try {
            DatosMinegram d = DatosMinegram.de(servidor(h));
            List<Info.Persona> vistoPorNormal = Minegram.buscar(normal, "mgvan_", 0);
            comprobar(vistoPorNormal.stream().anyMatch(p -> p.id().equals(fantasma.getUUID())), "quien está en vanish no sale al buscar (le delata)");
            comprobar(vistoPorNormal.size() == 3, "al buscar faltan: " + vistoPorNormal.size());
            List<Envio> e = capturar(() -> pedir(normal, "perfil", x -> x.writeUUID(fantasma.getUUID())));
            comprobar(Info.Perfil.leer(ultimo(e, normal, "perfil")).puedoSeguir(), "el perfil no ofrece seguir a alguien en vanish (le delata)");
            seguir(normal, fantasma, true);
            comprobar(d.perfil(normal.getUUID()).sigue.contains(fantasma.getUUID()), "no se puede seguir a alguien en vanish (le delata)");

            // lo que provoca él: apuntado, pero sin cartel para quien no le ve; con cartel para quien sí
            DatosMinegram.Perfil deNormal = d.perfil(normal.getUUID()), deAdmin = d.perfil(admin.getUUID());
            int avisosAntes = deNormal.avisos.size();
            e = capturar(() -> seguir(fantasma, normal, true));
            comprobar(deNormal.avisos.size() == avisosAntes + 1, "el aviso de alguien en vanish no se apunta");
            comprobar(Boolean.FALSE.equals(cartel(e, normal)), "el aviso de alguien en vanish sale con cartel: " + cartel(e, normal));
            DatosMinegram.Publicacion p = publicacion(h, normal, "de normal");
            e = capturar(() -> {
                megusta(fantasma, p.n, true);
                comentar(fantasma, p.n, "hola");
            });
            comprobar(deNormal.avisos.size() == avisosAntes + 3, "los avisos de me gusta y comentario en vanish no se apuntan");
            comprobar(cuantos(e, normal, "sin_ver") == 2 && e.stream().filter(x -> x.es(normal, APP, "sin_ver")).allMatch(x -> {
                FriendlyByteBuf r = x.leer();
                r.readVarInt();
                return !r.readBoolean();
            }), "el me gusta o el comentario de alguien en vanish sale con cartel");
            e = capturar(() -> seguir(fantasma, admin, true));
            comprobar(Boolean.TRUE.equals(cartel(e, admin)) && deAdmin.sinVer() == 1, "quien sí ve al de vanish no tiene su cartel");
        } finally {
            Agenda.verConectado = antes;
        }
        h.succeed();
    }

    /** Dejar de seguir y volver a seguir no avisa otra vez. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void volverASeguirNoAvisa(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_vs_ana"), b = jugador(h, "mg_vs_beto");
        perfil(h, a);
        perfil(h, b);
        DatosMinegram.Perfil deAna = DatosMinegram.de(servidor(h)).perfil(a.getUUID());
        seguir(b, a, true);
        comprobar(deAna.avisos.size() == 1 && deAna.sinVer() == 1, "seguir no avisa");
        seguir(b, a, false);
        List<Envio> e = capturar(() -> seguir(b, a, true));
        comprobar(DatosMinegram.de(servidor(h)).perfil(b.getUUID()).sigue.contains(a.getUUID()), "no se vuelve a seguir");
        comprobar(deAna.avisos.size() == 1 && deAna.avisos.peekLast().total == 1 && cuantos(e, a, "sin_ver") == 0, "volver a seguir avisa otra vez");
        h.succeed();
    }

    /** Con Minegram apagado, una foto publicada vuelve a ser solo de su dueño. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void conMinegramApagadoLaFotoVuelveASerPrivada(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_off_ana"), b = jugador(h, "mg_off_beto");
        DatosMinegram.Publicacion p = publicacion(h, a, "pública");
        comprobar(Fotos.puedeVer(b, p.foto), "una foto publicada no se puede ver");
        try {
            com.nova3.config.Config.SERVIDOR.fijar("movil.minegram.activa", "false");
            comprobar(!Fotos.puedeVer(b, p.foto), "con Minegram apagado se sigue viendo una foto publicada");
            comprobar(Fotos.puedeVer(a, p.foto), "con Minegram apagado el dueño no ve su foto");
        } finally {
            com.nova3.config.Config.SERVIDOR.fijar("movil.minegram.activa", "true");
        }
        comprobar(Fotos.puedeVer(b, p.foto), "al encender Minegram la foto publicada no vuelve a verse");
        h.succeed();
    }

    /** Los comentarios por persona en una publicación y al día tienen tope (los dos en la configuración). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void comentariosTopePorPersonaYAlDia(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_tc_ana"), b = jugador(h, "mg_tc_beto");
        java.util.function.LongSupplier reloj = Minegram.ahora;
        long[] ahora = {40_000L * 86_400_000L + 3_600_000L};
        com.nova3.config.Config c = com.nova3.config.Config.SERVIDOR;
        String porPersona = String.valueOf(c.entero(Minegram.COMENTARIOS_POR_PERSONA)), alDia = String.valueOf(c.entero(Minegram.COMENTARIOS_AL_DIA));
        try {
            Minegram.ahora = () -> ahora[0];
            c.fijar(Minegram.COMENTARIOS_POR_PERSONA, "3");
            c.fijar(Minegram.COMENTARIOS_AL_DIA, "6");
            DatosMinegram.Publicacion p = publicacion(h, a, "uno"), p2 = publicacion(h, a, "dos");
            for (int i = 0; i < 4; i++) comentar(b, p.n, "en la uno " + i);
            comprobar(p.comentarios.size() == 3, "una persona pasa del tope de comentarios en una publicación: " + p.comentarios.size());
            // borrando uno, cabe otro
            comprobar(Minegram.borrarComentario(b, p.n, p.comentarios.firstKey()), "no se borra el comentario propio");
            comentar(b, p.n, "otra vez");
            comprobar(p.comentarios.size() == 3, "tras borrar uno no cabe otro");
            // la autora no cuenta para el tope de Beto
            comentar(a, p.n, "gracias");
            comprobar(p.comentarios.size() == 4, "el tope de una persona frena a otra");
            // al día: Beto lleva 4; dos más en la otra y ya no
            comentar(b, p2.n, "en la dos 1");
            comentar(b, p2.n, "en la dos 2");
            comentar(b, p2.n, "en la dos 3");
            comprobar(p2.comentarios.size() == 2, "se pasa del tope de comentarios al día: " + p2.comentarios.size());
            // al día siguiente, sí
            ahora[0] += 86_400_000L;
            comentar(b, p2.n, "mañana");
            comprobar(p2.comentarios.size() == 3, "al día siguiente no se puede comentar");
        } finally {
            Minegram.ahora = reloj;
            c.fijar(Minegram.COMENTARIOS_POR_PERSONA, porPersona);
            c.fijar(Minegram.COMENTARIOS_AL_DIA, alDia);
        }
        h.succeed();
    }

    /** Lo que se guarda en una publicación tiene tope (la configuración), también pidiéndolo como un cliente. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void recorteDeComentariosPorLaConfiguracion(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_rc_ana"), b = jugador(h, "mg_rc_beto");
        com.nova3.config.Config c = com.nova3.config.Config.SERVIDOR;
        String porPublicacion = String.valueOf(c.entero(Minegram.COMENTARIOS_POR_PUBLICACION)),
                porPersona = String.valueOf(c.entero(Minegram.COMENTARIOS_POR_PERSONA));
        try {
            c.fijar(Minegram.COMENTARIOS_POR_PUBLICACION, "10");
            c.fijar(Minegram.COMENTARIOS_POR_PERSONA, "50");
            DatosMinegram.Publicacion p = publicacion(h, a, "muchos");
            for (int i = 0; i < 12; i++) comentar(b, p.n, "comentario " + i);
            comprobar(p.comentarios.size() == 10, "no se recorta a 10: " + p.comentarios.size());
            comprobar(p.comentarios.firstEntry().getValue().texto.equals("comentario 2") && p.comentarios.lastEntry().getValue().texto.equals("comentario 11"),
                    "no se van los más viejos");
        } finally {
            c.fijar(Minegram.COMENTARIOS_POR_PUBLICACION, porPublicacion);
            c.fijar(Minegram.COMENTARIOS_POR_PERSONA, porPersona);
        }
        h.succeed();
    }

    /** La búsqueda: textos raros, por páginas y sin pasarse. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void buscarPorPaginas(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mgbus_ana");
        DatosMinegram d = DatosMinegram.de(servidor(h));
        for (int i = 0; i < Minegram.POR_PAGINA_BUSQUEDA + 4; i++) d.perfil(UUID.nameUUIDFromBytes(("mgbus" + i).getBytes()), "zzmgbus" + i);
        comprobar(Minegram.buscar(a, "", 0).isEmpty() && Minegram.buscar(a, "   ", 0).isEmpty(), "se busca con nada");
        comprobar(Minegram.buscar(a, "x".repeat(Minegram.MAX_BUSCAR + 1), 0).isEmpty(), "se busca con un texto larguísimo");
        comprobar(Minegram.buscar(a, "zzmgbus", -1).isEmpty() && Minegram.buscar(a, "zzmgbus", Minegram.MAX_DESDE + 1).isEmpty(), "se busca desde fuera");
        List<Info.Persona> p1 = Minegram.buscar(a, "zzmgbus", 0), p2 = Minegram.buscar(a, "zzmgbus", Minegram.POR_PAGINA_BUSQUEDA);
        comprobar(p1.size() == Minegram.POR_PAGINA_BUSQUEDA && p2.size() == 4, "las páginas de la búsqueda vienen mal: " + p1.size() + " " + p2.size());
        h.succeed();
    }

    // ------------------------------------------------------------------ topes por segundo

    /** Publicar, comentar, me gusta y seguir tienen tope en el mismo segundo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void topesPorSegundo(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_tope_ana"), b = jugador(h, "mg_tope_beto");
        DatosMinegram d = DatosMinegram.de(servidor(h));
        Minegram.reiniciarTopes();
        String f1 = foto(h, a), f2 = foto(h, a);
        comprobar(Minegram.publicar(a, f1, "") == null, "no se publica la primera");
        comprobar(Minegram.RAPIDO.equals(Minegram.publicar(a, f2, "")), "se publican dos seguidas");
        DatosMinegram.Publicacion p = d.deFoto(f1);
        int entran = 0;
        for (int i = 0; i < 10; i++) if (Minegram.comentar(b, p.n, "hola " + i) != null) entran++;
        comprobar(entran == 3, "en un segundo deberían entrar 3 comentarios y entran " + entran);
        int cambios = 0;
        for (int i = 0; i < 20; i++) if (Minegram.meGusta(b, p.n, i % 2 == 0)) cambios++;
        comprobar(cambios == 6, "en un segundo deberían entrar 6 me gusta y entran " + cambios);
        ServerPlayer[] otros = new ServerPlayer[6];
        for (int i = 0; i < otros.length; i++) {
            otros[i] = jugador(h, "mg_tope_otro" + i);
            perfil(h, otros[i]);
        }
        int siguen = 0;
        for (ServerPlayer o : otros) if (Minegram.seguir(b, o.getUUID(), true)) siguen++;
        comprobar(siguen == 4, "en un segundo debería poder seguir a 4 y sigue a " + siguen);
        Minegram.reiniciarTopes();
        h.succeed();
    }

    // ------------------------------------------------------------------ moderación

    /** La puerta de los admins: borrar una publicación o un comentario de cualquiera, y ver quién dio me gusta. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void moderacion(GameTestHelper h) {
        ServerPlayer a = jugador(h, "mg_mod_ana"), b = jugador(h, "mg_mod_beto");
        DatosMinegram.Publicacion p = publicacion(h, a, "a moderar");
        megusta(b, p.n, true);
        comentar(b, p.n, "algo feo");
        comprobar(Minegram.quienDaMeGusta(servidor(h), p.n).equals(List.of(b.getUUID())), "no se ve quién dio me gusta");
        long cn = p.comentarios.firstKey();
        comprobar(Minegram.moderarComentario(servidor(h), p.n, cn) && p.comentarios.isEmpty(), "no se borra el comentario");
        comprobar(!Minegram.moderarComentario(servidor(h), p.n, cn), "se borra dos veces");
        comprobar(Minegram.borrarPublicacion(servidor(h), p.n) && DatosMinegram.de(servidor(h)).publicacion(p.n) == null, "no se borra la publicación");
        comprobar(!Fotos.puedeVer(b, p.foto), "tras moderar se sigue viendo la foto");
        h.succeed();
    }

    // ------------------------------------------------------------------ el archivo

    /** Lo guardado va y vuelve, y lo que no se entiende (de una versión más nueva) se conserva. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void datosVanYVuelven(GameTestHelper h) {
        UUID ana = UUID.nameUUIDFromBytes("mg_dat_ana".getBytes()), beto = UUID.nameUUIDFromBytes("mg_dat_beto".getBytes());
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", 7);
        tag.putLong("siguiente", 40);
        tag.putString("del_futuro", "hola");
        ListTag pubs = new ListTag();
        CompoundTag p = new CompoundTag();
        p.putLong("n", 12);
        p.putUUID("autor", ana);
        p.putString("foto", "00112233445566aa");
        p.putInt("ancho", 300);
        p.putInt("alto", 400);
        p.putString("pie", "Atardecer");
        p.putLong("cuando", 1234L);
        ListTag mg = new ListTag();
        mg.add(NbtUtils.createUUID(beto));
        p.put("megusta", mg);
        ListTag coms = new ListTag();
        CompoundTag c = new CompoundTag();
        c.putLong("n", 3);
        c.putUUID("autor", beto);
        c.putString("texto", "¡Precioso!");
        c.putLong("cuando", 1300L);
        c.putString("reaccion_del_futuro", "fuego");
        coms.add(c);
        CompoundTag comRaro = new CompoundTag();
        comRaro.putString("lo_que_sea", "x");
        coms.add(comRaro);
        p.put("comentarios", coms);
        p.putString("filtro_del_futuro", "sepia");
        pubs.add(p);
        CompoundTag pubRara = new CompoundTag();
        pubRara.putString("tipo", "video");
        pubs.add(pubRara);
        tag.put("publicaciones", pubs);
        ListTag perfiles = new ListTag();
        CompoundTag pa = new CompoundTag();
        pa.putUUID("id", ana);
        pa.putString("nombre", "Ana");
        pa.putString("bio", "Hola");
        pa.putLong("visto", 2);
        pa.putLong("siguiente", 5);
        pa.putString("tema_del_futuro", "rosa");
        ListTag avisos = new ListTag();
        CompoundTag av = new CompoundTag();
        av.putLong("n", 4);
        av.putInt("tipo", Minegram.AVISO_MEGUSTA);
        av.putLong("pub", 12);
        ListTag quienes = new ListTag();
        quienes.add(NbtUtils.createUUID(beto));
        av.put("quienes", quienes);
        av.putInt("total", 9);
        av.putString("extra", "y");
        avisos.add(av);
        pa.put("avisos", avisos);
        perfiles.add(pa);
        CompoundTag pb = new CompoundTag();
        pb.putUUID("id", beto);
        pb.putString("nombre", "Beto");
        ListTag sigue = new ListTag();
        sigue.add(NbtUtils.createUUID(ana));
        pb.put("sigue", sigue);
        perfiles.add(pb);
        tag.put("perfiles", perfiles);

        DatosMinegram d = DatosMinegram.cargar(tag);
        DatosMinegram.Publicacion leida = d.publicacion(12);
        comprobar(leida != null && leida.autor.equals(ana) && leida.pie.equals("Atardecer") && leida.megusta.contains(beto)
                && leida.comentarios.size() == 1 && leida.comentarios.get(3L).texto.equals("¡Precioso!") && leida.siguiente == 4, "la publicación no se lee bien");
        comprobar(d.deFoto("00112233445566aa") == leida && d.todas().size() == 1, "la publicación rara cuenta");
        comprobar(d.seguidores(ana) == 1 && d.perfil(beto).sigue.contains(ana), "los seguidores no se leen");
        DatosMinegram.Perfil perfilAna = d.perfil(ana);
        comprobar(perfilAna.bio.equals("Hola") && perfilAna.avisos.size() == 1 && perfilAna.avisos.peek().total == 9 && perfilAna.sinVer() == 1,
                "el perfil no se lee bien");
        DatosMinegram.Publicacion nueva = d.nueva(beto, "aabbccddeeff0011", 10, 20, "nueva", 5L);
        comprobar(nueva.n == 40, "el número de la siguiente no sigue al guardado: " + nueva.n);

        CompoundTag guardado = d.save(new CompoundTag());
        comprobar(guardado.getInt("version") == 7 && guardado.getString("del_futuro").equals("hola"), "se pierde lo de fuera");
        DatosMinegram e = DatosMinegram.cargar(guardado);
        comprobar(e.todas().size() == 2 && e.deFoto("aabbccddeeff0011") != null && e.seguidores(ana) == 1, "lo nuevo no vuelve");
        CompoundTag otraVez = e.save(new CompoundTag());
        String texto = otraVez.toString();
        for (String debe : new String[]{"filtro_del_futuro", "reaccion_del_futuro", "lo_que_sea", "video", "tema_del_futuro", "extra"})
            comprobar(texto.contains(debe), "se pierde lo desconocido: " + debe);
        comprobar(otraVez.getLong("siguiente") == 41, "se pierde el número de la siguiente");
        h.succeed();
    }

    /**
     * Al preparar el archivo solo se rehace lo que ha cambiado (lo demás se reutiliza) y lo que sale es lo mismo que
     * rehaciéndolo todo; y se vuelve a leer bien.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void archivoSoloRehaceLoCambiado(GameTestHelper h) {
        UUID ana = UUID.nameUUIDFromBytes("mg_inc_ana".getBytes()), beto = UUID.nameUUIDFromBytes("mg_inc_beto".getBytes());
        DatosMinegram d = DatosMinegram.cargar(new CompoundTag());
        DatosMinegram.Perfil pa = d.perfil(ana, "Ana"), pb = d.perfil(beto, "Beto");
        List<DatosMinegram.Publicacion> pubs = new ArrayList<>();
        for (int i = 0; i < 20; i++) pubs.add(d.nueva(i % 2 == 0 ? ana : beto, String.format("%016x", 0x1C0000L + i), 10, 10, "pub " + i, i));
        CompoundTag primero = d.save(new CompoundTag());
        comprobar(d.rehechos()[0] == 20 && d.rehechos()[1] == 2, "la primera vez no se hace todo: " + d.rehechos()[0] + "/" + d.rehechos()[1]);
        CompoundTag otraVez = d.save(new CompoundTag());
        comprobar(d.rehechos()[0] == 0 && d.rehechos()[1] == 0 && otraVez.equals(primero), "sin cambios se rehace algo");

        // un comentario: solo esa publicación
        d.comentar(pubs.get(5), beto, "¡Qué bien!", 99L, 500);
        CompoundTag conComentario = d.save(new CompoundTag());
        comprobar(d.rehechos()[0] == 1 && d.rehechos()[1] == 0, "por un comentario se rehace de más: " + d.rehechos()[0] + "/" + d.rehechos()[1]);
        // seguir: solo ese perfil
        d.seguir(pb, ana, true);
        CompoundTag conSeguir = d.save(new CompoundTag());
        comprobar(d.rehechos()[0] == 0 && d.rehechos()[1] == 1, "por seguir se rehace de más: " + d.rehechos()[0] + "/" + d.rehechos()[1]);
        // quitar una: no queda en el archivo
        d.quitar(pubs.get(7));
        CompoundTag sinUna = d.save(new CompoundTag());
        comprobar(sinUna.getList("publicaciones", Tag.TAG_COMPOUND).size() == 19, "la publicación quitada sigue en el archivo");

        // lo que sale es lo mismo que rehaciéndolo todo
        d.cambiado();
        CompoundTag todo = d.save(new CompoundTag());
        comprobar(d.rehechos()[0] == 19 && todo.equals(sinUna), "lo hecho por partes no es igual que rehacerlo todo");
        comprobar(!conComentario.equals(primero) && !conSeguir.equals(conComentario), "los cambios no llegan al archivo");

        // y se vuelve a leer bien
        DatosMinegram e = DatosMinegram.cargar(todo.copy());
        comprobar(e.todas().size() == 19 && e.publicacion(pubs.get(7).n) == null, "al leerlo no salen las publicaciones que tocan");
        comprobar(e.publicacion(pubs.get(5).n).comentarios.size() == 1 && e.publicacion(pubs.get(5).n).comentarios.firstEntry().getValue().texto.equals("¡Qué bien!"),
                "al leerlo no sale el comentario");
        comprobar(e.perfil(beto).sigue.contains(ana) && e.seguidores(ana) == 1 && e.perfil(ana).nombre.equals("Ana"), "al leerlo no salen los perfiles");
        h.succeed();
    }
}
