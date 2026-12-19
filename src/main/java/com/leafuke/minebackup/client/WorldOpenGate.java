package com.leafuke.minebackup.client;

import com.leafuke.minebackup.MineBackup;
import com.leafuke.minebackup.interop.WorldAdmission;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.*;

/** Reserve on the shared target gate before calling Minecraft's level-opening flow. */
public final class WorldOpenGate {
    private static final ThreadLocal<Boolean> INSIDE = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> AUTOMATIC = new ThreadLocal<>();
    /** A pending reservation that never lands (user closed the world screen) self-heals after this. */
    private static final long PENDING_TIMEOUT_NS = TimeUnit.SECONDS.toNanos(90);
    private static final ExecutorService io =
            Executors.newSingleThreadExecutor(
                    com.leafuke.minebackup.util.Threads.daemonFactory("minebackup-world-open"));

    private record Opening(Path root, UUID fence, WorldAdmission.Reservation reservation) {}

    private static volatile Opening opening;
    private static volatile boolean pending;
    private static volatile long pendingSince;

    private WorldOpenGate() {}

    static void automatic(Runnable action) {
        AUTOMATIC.set(true);
        try {
            action.run();
        } finally {
            AUTOMATIC.remove();
        }
    }

    /**
     * @return {@code true} when the vanilla open flow must be cancelled because this gate will
     *     either reject the attempt or re-enter {@code WorldOpenFlows} itself once the shared
     *     reservation has been granted.
     */
    public static boolean intercept(WorldOpenFlows flows, String levelId) {
        if (Boolean.TRUE.equals(INSIDE.get())) return false;
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        if (pending && now - pendingSince < PENDING_TIMEOUT_NS) return true;
        if (opening != null) return true;
        Path base = mc.getLevelSource().getBaseDir().toAbsolutePath().normalize();
        Path root = base.resolve(levelId).normalize();
        if (!base.equals(root.getParent())) {
            return true;
        }
        var permit =
                Boolean.TRUE.equals(AUTOMATIC.get()) ? MineBackup.openingPermission(root) : null;
        if (Boolean.TRUE.equals(AUTOMATIC.get()) && permit == null) {
            return true;
        }
        pending = true;
        pendingSince = now;
        Screen previous = mc.screen;
        CompletableFuture.supplyAsync(
                        () -> {
                            try {
                                if (permit != null)
                                    return new Opening(root, permit.operation(),
                                            WorldAdmission.enter(root, permit.operation(), permit.domain(), permit.location()));
                                var fence = MineBackup.knotLink().client().checkManualOpen(root);
                                return new Opening(root, fence.operation(),
                                        WorldAdmission.enter(root, null, null, fence.location()));
                            } catch (Exception e) {
                                throw new CompletionException(e);
                            }
                        },
                        io)
                .whenComplete(
                        (gate, error) ->
                                mc.execute(
                                        () -> {
                                            pending = false;
                                            if (error != null
                                                    || mc.screen != previous
                                                    || mc.level != null
                                                    || permit != null
                                                            && (System.nanoTime()
                                                                            >= permit.startBefore()
                                                                    || !permit.equals(
                                                                            MineBackup
                                                                                    .openingPermission(
                                                                                            root)))) {
                                                if (gate != null) release(gate, false);
                                                if (error != null)
                                                    mc.setScreen(
                                                            new LinkStatusScreen(
                                                                    previous, "world_in_use"));
                                                return;
                                            }
                                            opening = gate;
                                            INSIDE.set(true);
                                            try {
                                                flows.loadLevel(
                                                        previous == null ? mc.screen : previous,
                                                        levelId);
                                            } catch (RuntimeException ex) {
                                                abandon(gate);
                                                throw ex;
                                            } finally {
                                                INSIDE.remove();
                                            }
                                        }));
        return true;
    }

    public static void opened(Path root) {
        Opening o = opening;
        if (o != null && o.root().equals(root.toAbsolutePath().normalize())) {
            opening = null;
            release(o, true);
        }
    }

    private static void abandon(Opening o) {
        if (opening == o) {
            opening = null;
            release(o, false);
        }
    }

    private static void release(Opening opening, boolean opened) {
        io.execute(
                () -> {
                    try {
                        if (opened)
                            MineBackup.knotLink().client().opened(opening.root(), opening.fence());
                    } catch (Exception e) {
                        MineBackup.LOGGER.warn("World fence cleanup needs attention");
                    } finally {
                        try {
                            opening.reservation().close();
                        } catch (Exception e) {
                            MineBackup.LOGGER.warn("World admission cleanup needs attention");
                        }
                    }
                });
    }
}
