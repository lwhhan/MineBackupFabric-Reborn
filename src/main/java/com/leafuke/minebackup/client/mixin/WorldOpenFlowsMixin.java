package com.leafuke.minebackup.client.mixin;

import com.leafuke.minebackup.client.WorldOpenGate;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks Minecraft's level-opening flow.
 *
 * <p>Upstream targets 1.21's {@code IntegratedServerLoader.start(String, Runnable)}.
 * On 1.20.1 the same responsibility lives in {@code WorldOpenFlows}, whose entry
 * point is {@code loadLevel(Screen, String)} — the two-argument
 * {@code openWorld(String, Runnable)} overload only appears in 1.20.2.
 */
@Mixin(WorldOpenFlows.class)
abstract class WorldOpenFlowsMixin {
    @Inject(
            method = "loadLevel(Lnet/minecraft/client/gui/screens/Screen;Ljava/lang/String;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void minebackup$admit(Screen parent, String levelId, CallbackInfo ci) {
        if (WorldOpenGate.intercept((WorldOpenFlows) (Object) this, levelId)) {
            ci.cancel();
        }
    }
}
