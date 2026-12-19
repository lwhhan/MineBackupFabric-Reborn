package com.leafuke.minebackup.mixin;

import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes the backing {@link IOWorker} of a {@link SectionStorage} so the save
 * coordinator can wait for pending region writes before a backup snapshot.
 *
 * <p>On 1.20.1 the region writer lives in the {@code worker} field
 * ({@code IOWorker}) and drains through {@code synchronize(boolean)}. Newer
 * versions rename the same concept to {@code simpleRegionStorage} /
 * {@code SimpleRegionStorage} with {@code synchronize(boolean)} as well, while
 * 1.21 called it {@code storageAccess} / {@code ChunkPosKeyedStorage} with
 * {@code completeAll(boolean)}.
 */
@Mixin(SectionStorage.class)
public interface SectionStorageAccessor {
    @Accessor("worker")
    IOWorker minebackup$regionWorker();
}
