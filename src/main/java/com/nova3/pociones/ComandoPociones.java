package com.nova3.pociones;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.Collection;

/**
 * {@code /nova3 pocion dar <objetivos> <poción> [segundos] [nivel]} y {@code /nova3 pocion quitar <objetivos> [poción]}:
 * dar o quitar los efectos de Nova 3 (también los de admin). Solo op (nivel 2). Respeta los interruptores: una poción
 * apagada no se da. {@code /nova3 pocion voz}: lo que cuesta cambiar las voces en el chat de voz.
 */
final class ComandoPociones {

    private ComandoPociones() {}

    private static final SuggestionProvider<CommandSourceStack> POCIONES = (c, b) ->
            SharedSuggestionProvider.suggest(Pociones.todas().stream().map(p -> p.id), b);

    static void registrar(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("nova3").then(Commands.literal("pocion").requires(s -> s.hasPermission(2))
                .then(Commands.literal("dar").then(Commands.argument("objetivos", EntityArgument.entities())
                        .then(Commands.argument("pocion", StringArgumentType.word()).suggests(POCIONES)
                                .executes(c -> dar(c, 0, 1))
                                .then(Commands.argument("segundos", IntegerArgumentType.integer(1, 86400))
                                        .executes(c -> dar(c, IntegerArgumentType.getInteger(c, "segundos"), 1))
                                        .then(Commands.argument("nivel", IntegerArgumentType.integer(1, Tamanos.MAX_PASOS))
                                                .executes(c -> dar(c, IntegerArgumentType.getInteger(c, "segundos"),
                                                        IntegerArgumentType.getInteger(c, "nivel"))))))))
                .then(Commands.literal("voz").executes(ComandoPociones::voz))
                .then(Commands.literal("quitar").then(Commands.argument("objetivos", EntityArgument.entities())
                        .executes(c -> quitar(c, null))
                        .then(Commands.argument("pocion", StringArgumentType.word()).suggests(POCIONES)
                                .executes(c -> quitar(c, StringArgumentType.getString(c, "pocion"))))))));
    }

    private static PocionNova pocion(CommandContext<CommandSourceStack> c, String id) {
        PocionNova p = Pociones.porId(id);
        if (p == null) c.getSource().sendFailure(Component.translatable("comando.nova3.pocion.no_existe", id));
        return p;
    }

    private static int dar(CommandContext<CommandSourceStack> c, int segundos, int nivel) throws CommandSyntaxException {
        PocionNova p = pocion(c, StringArgumentType.getString(c, "pocion"));
        if (p == null) return 0;
        if (!p.activa()) {
            c.getSource().sendFailure(Component.translatable("comando.nova3.pocion.apagada", nombre(p)));
            return 0;
        }
        int tics = segundos > 0 ? segundos * 20 : p.corta;
        int hechos = 0;
        for (Entity e : EntityArgument.getEntities(c, "objetivos"))
            if (e instanceof LivingEntity v && v.addEffect(p.instancia(tics, nivel - 1), c.getSource().getEntity())) hechos++;
        int n = hechos;
        c.getSource().sendSuccess(() -> Component.translatable("comando.nova3.pocion.dada", nombre(p), n), true);
        return hechos;
    }

    private static int quitar(CommandContext<CommandSourceStack> c, String id) throws CommandSyntaxException {
        PocionNova sola = null;
        if (id != null && (sola = pocion(c, id)) == null) return 0;
        Collection<? extends Entity> objetivos = EntityArgument.getEntities(c, "objetivos");
        int hechos = 0;
        for (Entity e : objetivos) {
            if (!(e instanceof LivingEntity v)) continue;
            boolean algo = false;
            for (PocionNova p : Pociones.todas())
                if ((sola == null || sola == p) && v.removeEffect(p.efecto)) algo = true;
            if (algo) hechos++;
        }
        int n = hechos;
        c.getSource().sendSuccess(() -> Component.translatable("comando.nova3.pocion.quitada", n), true);
        return hechos;
    }

    /** Cuánto cuesta cambiar las voces en el chat de voz (para medirlo en el servidor de verdad). */
    private static int voz(CommandContext<CommandSourceStack> c) {
        long[] n = VocesPociones.cuentas();
        if (n == null) {
            c.getSource().sendFailure(Component.translatable("comando.nova3.pocion.voz.sin_svc"));
            return 0;
        }
        int hablantes = VocesPociones.hablantes();
        c.getSource().sendSuccess(() -> Component.translatable("comando.nova3.pocion.voz.cuentas", hablantes, n[0], n[1],
                String.format(java.util.Locale.ROOT, "%.2f", n[2] / 1_000_000.0D), String.format(java.util.Locale.ROOT, "%.2f", n[3] / 1_000_000.0D)), false);
        return 1;
    }

    private static Component nombre(PocionNova p) {
        return Component.translatable(p.efecto.getDescriptionId());
    }
}
