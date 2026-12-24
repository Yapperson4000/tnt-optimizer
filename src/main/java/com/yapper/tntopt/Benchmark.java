package com.yapper.tntopt;

import net.minecraft.commands.arguments.IntegerArgument;
import com.mojang.brigadier.context.CommandContext;
import java.util.Locale;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.phys.Vec3;

/**
 * /tntbench, so the mod's claims can be checked rather than believed.
 *
 * It spawns a fixed pile of primed TNT, measures how long each server tick takes while they fly
 * and detonate, and reports the total and the worst tick. Run it with the optimizations on and
 * then with them off in the config, and compare.
 */
public final class Benchmark {

    /**
     * 26.x replaced numeric command levels with named permissions, and no longer accepts an
     * arbitrary lambda in requires(). COMMANDS_GAMEMASTER is the old level 2.
     */
    private static final PermissionCheck PERMISSION_CHECK =
        new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER);

    private static boolean running;
    /** True only between a START and its own END, so the partial tick the command ran in is not measured. */
    private static boolean tickOpen;
    private static int ticksLeft;
    private static long tickStart;
    private static long totalNanos;
    private static long worstNanos;
    private static int ticksMeasured;
    private static int spawned;
    private static CommandSourceStack reportTo;

    private Benchmark() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
            dispatcher.register(
                Commands.literal("tntbench")
                    .requires(Commands.hasPermission(PERMISSION_CHECK))
                    .then(
                        Commands.argument("count", IntegerArgument.integer(1, 200000))
                            .executes(ctx -> start(ctx, IntegerArgument.getInteger(ctx, "count"), 40, 3.0))
                            .then(
                                Commands.argument("fuse", IntegerArgument.integer(1, 2000))
                                    .executes(ctx -> start(
                                        ctx,
                                        IntegerArgument.getInteger(ctx, "count"),
                                        IntegerArgument.getInteger(ctx, "fuse"),
                                        3.0
                                    ))
                            )
                    )
            )
        );

        ServerTickEvents.START_SERVER_TICK.register(server -> {
            if (running) {
                tickStart = System.nanoTime();
                tickOpen = true;
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!running || !tickOpen) {
                return;
            }
            tickOpen = false;
            final long elapsed = System.nanoTime() - tickStart;
            totalNanos += elapsed;
            worstNanos = Math.max(worstNanos, elapsed);
            ticksMeasured++;
            if (--ticksLeft <= 0) {
                finish();
            }
        });
    }

    private static int start(
        final CommandContext<CommandSourceStack> ctx,
        final int count,
        final int fuse,
        final double spread
    ) {
        if (running) {
            ctx.getSource().sendFailure(Component.literal("A benchmark is already running."));
            return 0;
        }

        final ServerLevel level = ctx.getSource().getLevel();
        final Vec3 origin = ctx.getSource().getPosition();

        // A deterministic lattice rather than random placement, so two runs are comparable.
        final int side = (int) Math.ceil(Math.cbrt(count));
        int made = 0;
        outer:
        for (int x = 0; x < side; x++) {
            for (int y = 0; y < side; y++) {
                for (int z = 0; z < side; z++) {
                    if (made >= count) {
                        break outer;
                    }
                    final PrimedTnt tnt = new PrimedTnt(
                        level,
                        origin.x + (x - side / 2.0) * spread / side,
                        origin.y + 1.0 + y * spread / side,
                        origin.z + (z - side / 2.0) * spread / side,
                        null
                    );
                    tnt.setFuse(fuse);
                    level.addFreshEntity(tnt);
                    made++;
                }
            }
        }

        spawned = made;
        reportTo = ctx.getSource();
        totalNanos = 0;
        worstNanos = 0;
        ticksMeasured = 0;
        ticksLeft = fuse + 60;
        ClearPath.resetStats();
        tickOpen = false;
        running = true;

        final String opening = "Spawned " + made + " TNT, fuse " + fuse + ". Measuring " + (fuse + 60) + " ticks.";
        ctx.getSource().sendSuccess(() -> Component.literal(opening), false);
        return made;
    }

    private static void finish() {
        running = false;
        final double totalMs = totalNanos / 1_000_000.0;
        final double avgMs = totalMs / Math.max(1, ticksMeasured);
        final double worstMs = worstNanos / 1_000_000.0;

        final String report = String.format(
            Locale.ROOT,
            "TNT %d | ticks %d | total %.0f ms | avg %.2f ms | worst %.1f ms | clear path %d taken / %d declined | verified %d, mismatches %d",
            spawned,
            ticksMeasured,
            totalMs,
            avgMs,
            worstMs,
            ClearPath.accepted(),
            ClearPath.rejected(),
            ClearPath.verified(),
            ClearPath.mismatches()
        );

        TntOptimizer.LOGGER.info(report);
        if (reportTo != null) {
            reportTo.sendSuccess(() -> Component.literal(report), false);
            reportTo = null;
        }
    }
}
