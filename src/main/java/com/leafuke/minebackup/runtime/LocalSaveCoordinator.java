package com.leafuke.minebackup.runtime;

import com.leafuke.minebackup.MineBackup;
import com.leafuke.minebackup.mixin.SectionStorageAccessor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Flushes vanilla world data before a backup snapshot is taken.
 *
 * <p>Upstream also drains 1.21.9+'s asynchronous {@code DimensionDataStorage}
 * write queue through reflection. Minecraft 1.20.1 saves dimension data
 * synchronously inside {@code MinecraftServer#saveEverything}, so there is no
 * pending-write queue to observe and the reflective probe is not needed.
 */
public final class LocalSaveCoordinator {
    private LocalSaveCoordinator() {
    }

    public static boolean save(MinecraftServer server) {
        if (server == null) {
            return false;
        }

        boolean playersSaved = true;
        try {
            server.getPlayerList().saveAll();
        } catch (RuntimeException exception) {
            playersSaved = false;
            MineBackup.LOGGER.error("Failed to save player data before MineBackup operation", exception);
        }

        try {
            boolean worldSaved = server.saveEverything(true, true, true);
            return playersSaved && worldSaved;
        } catch (RuntimeException exception) {
            MineBackup.LOGGER.error("Failed to save world data before MineBackup operation", exception);
            return false;
        }
    }

    static CompletableFuture<Void> drainHotSaveWrites(MinecraftServer server) {
        List<CompletableFuture<?>> writes = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            // A full chunk save can leave dirty POI for chunks without a loaded holder.
            var poi = level.getPoiManager();
            poi.tick(() -> true);
            writes.add(((SectionStorageAccessor) poi).minebackup$regionWorker().synchronize(true));
        }
        return CompletableFuture.allOf(writes.toArray(CompletableFuture<?>[]::new));
    }
}
