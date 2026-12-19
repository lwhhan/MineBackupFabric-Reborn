package com.leafuke.minebackup.mixin;

import com.leafuke.minebackup.runtime.MineBackupRuntime;

import net.minecraft.server.MinecraftServer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Releases an in-flight hot-save step before a forced world save.
 *
 * <p>Upstream targets 1.21, where Fabric API exposes
 * {@code ServerLifecycleEvents.BEFORE_SAVE}. The 1.20.1 lifecycle module has no such event,
 * so the same hook is taken directly from {@code MinecraftServer.saveEverything} — the method
 * that event wraps.
 */
@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin {
    @Inject(method = "saveEverything", at = @At("HEAD"))
    private void minebackup$beforeForcedSave(
            boolean suppressLog, boolean flush, boolean forced, CallbackInfoReturnable<Boolean> cir) {
        if (forced) {
            MineBackupRuntime.beforeForcedSave((MinecraftServer) (Object) this);
        }
    }
}
