package com.leafuke.minebackup.client;

import com.leafuke.minebackup.MineBackup;
import com.leafuke.minebackup.config.Config;
import com.leafuke.minebackup.restore.RestoreSession;

import net.minecraft.client.Minecraft;
import com.leafuke.minebackup.client.gui.StatusScreen;
import com.leafuke.minebackup.client.gui.NoticeScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;

public final class ClientRejoinController {
    private static final int REJOIN_DELAY_TICKS = 1;
    private static final int REJOIN_DEADLINE_TICKS = 500;
    private static final int LAN_REOPEN_INITIAL_DELAY_TICKS = 20;

    private static State state = State.IDLE;
    private static RestoreSession.RejoinInfo rejoinInfo;
    private static RestoreUiMessages uiMessages;
    private static int delayTicks;
    private static int elapsedTicks;
    private static java.util.function.BooleanSupplier currentSession = () -> true;
    private static java.util.function.BiConsumer<Boolean, String> completion = null;
    private static long clientGeneration;

    private static Config.HostReopen lanReopenSettings;
    private static int lanReopenWaitTicks;
    private static int lanReopenAttempts;
    private static int lanReopenPort = -1;
    private static boolean randomFallbackTried;

    private ClientRejoinController() {
    }

    public static void requestRejoin(Minecraft client, RestoreSession.RejoinInfo info, RestoreUiMessages messages,
            java.util.function.BooleanSupplier current, java.util.function.BiConsumer<Boolean, String> finished) {
        client.execute(
                () -> {
                    if (!current.getAsBoolean()) return;
                    if (state != State.IDLE) {
                        MineBackup.LOGGER.warn("Rejected duplicate client rejoin request.");
                        return;
                    }
                    state = State.DELAYING;
                    currentSession = current;
                    completion = finished;
                    clientGeneration++;
                    uiMessages = messages;
                    String levelId = sanitizeLevelId(info.levelId());
                    if (levelId == null) {
                        finishFailure(client, "invalid_level_id");
                        return;
                    }

                    rejoinInfo =
                            new RestoreSession.RejoinInfo(
                                    levelId, info.reopenLan(), info.lanPort());
                    delayTicks = REJOIN_DELAY_TICKS;
                    elapsedTicks = 0;

                    if (client.level != null) {
                        resetRejoinState();
                        finished.accept(false, "world_changed");
                        return;
                    }
                });
    }

    static void showNotice(Minecraft client, Component message) {
        if (client.player != null) {
            sendClientMessage(client, message);
            return;
        }
        client.setScreen(new NoticeScreen(() -> client.setScreen(new LinkStatusScreen(
                new SelectWorldScreen(new TitleScreen()), null)), Component.translatable("minebackup.interop.title"),
                message, Component.translatable("minebackup.interop.view_status"), true));
    }

    public static void onClientTick(Minecraft client) {
        tickLanReopen(client);
        if (state == State.IDLE) {
            return;
        }

        if (!currentSession.getAsBoolean()) {
            var abandoned = completion;
            resetRejoinState();
            resetLanReopenState();
            abandoned.accept(false, "world_changed");
            return;
        }
        elapsedTicks++;
        if (elapsedTicks >= REJOIN_DEADLINE_TICKS) {
            finishFailure(client, "timeout");
            return;
        }

        if (state == State.OPENING) {
            if (client.level != null && client.player != null) {
                var joined=client.getSingleplayerServer();
                if(joined==null || rejoinInfo==null || !joined.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                        .toAbsolutePath().normalize().equals(client.getLevelSource().getBaseDir().resolve(rejoinInfo.levelId()).toAbsolutePath().normalize())){
                    var finish=completion;
                    resetRejoinState();resetLanReopenState();
                    finish.accept(false,"world_changed");
                }else finishSuccess(client);
            }
            return;
        }

        if (client.getSingleplayerServer() != null) {
            return;
        }
        if (delayTicks > 0) {
            delayTicks--;
            return;
        }
        attemptOpenWorld(client);
    }

    private static void attemptOpenWorld(Minecraft client) {
        RestoreSession.RejoinInfo info = rejoinInfo;
        if (info == null) {
            finishFailure(client, "missing_session");
            return;
        }

        String levelId = sanitizeLevelId(info.levelId());
        if (levelId == null) {
            finishFailure(client, "invalid_level_id");
            return;
        }
        state = State.OPENING;
        client.setScreen(new StatusScreen(uiMessages.rejoining()));
        try {
            // 1.20.1 exposes only WorldOpenFlows.loadLevel(Screen, String); the two-argument
            // openWorld(String, Runnable) with its cancel callback arrives in 1.20.2.
            WorldOpenGate.automatic(
                    () -> client.createWorldOpenFlows().loadLevel(client.screen, levelId));
        } catch (RuntimeException exception) {
            MineBackup.LOGGER.warn("Opening the restored world failed", exception);

            finishFailure(client, "open_failed");
        }
    }

    private static void finishSuccess(Minecraft client) {
        if (!currentSession.getAsBoolean()) {
            var abandoned = completion;
            resetRejoinState();
            resetLanReopenState();
            abandoned.accept(false, "world_changed");
            return;
        }
        if (state != State.OPENING) {
            return;
        }
        RestoreSession.RejoinInfo completedInfo = rejoinInfo;
        Component successMessage = uiMessages == null
                ? Component.translatable("minebackup.message.restore.success_overlay")
                : uiMessages.succeeded();
        var finished = completion;
        resetRejoinState();
        if (completedInfo != null) {
            scheduleLanReopen(completedInfo);
        }
        finished.accept(true, null);
        sendClientMessage(client, successMessage);
    }

    private static void finishFailure(Minecraft client, String reason) {
        if (!currentSession.getAsBoolean()) {
            var abandoned = completion;
            resetRejoinState();
            resetLanReopenState();
            abandoned.accept(false, "world_changed");
            return;
        }
        if (state == State.IDLE) {
            return;
        }
        var finished = completion;
        var messages = uiMessages;
        resetRejoinState();
        resetLanReopenState();
        finished.accept(false, reason);

        // Show user-friendly error message
        Component errorMessage = Component.translatable(
                "minebackup.message.restore.rejoin_error." + reason);
        showNotice(client, messages == null ? errorMessage : messages.failureMessage().apply(errorMessage));
    }

    private static void resetRejoinState() {
        clientGeneration++;
        currentSession = () -> true;
        completion = null;
        state = State.IDLE;
        rejoinInfo = null;
        uiMessages = null;
        delayTicks = 0;
        elapsedTicks = 0;
    }

    private static void scheduleLanReopen(RestoreSession.RejoinInfo info) {
        Config.HostReopen config = Config.get().hostReopen();
        if (!config.enabled() || !info.reopenLan()) {
            resetLanReopenState();
            return;
        }
        lanReopenSettings = config;
        lanReopenPort = info.lanPort();
        lanReopenWaitTicks = LAN_REOPEN_INITIAL_DELAY_TICKS;
        lanReopenAttempts = 0;
        randomFallbackTried = false;
    }

    private static void tickLanReopen(Minecraft client) {
        if (lanReopenSettings == null || client.level == null) {
            return;
        }
        IntegratedServer server = client.getSingleplayerServer();
        if (server == null) {
            return;
        }
        // Minecraft 1.20.1 has no IntegratedServer#isRemote(); an integrated server is always local.
        if (lanReopenWaitTicks > 0) {
            lanReopenWaitTicks--;
            return;
        }

        int targetPort = lanReopenPort;
        if (targetPort <= 0) {
            targetPort = findAvailablePort();
            lanReopenPort = targetPort;
        }
        if (targetPort <= 0) {
            finishLanReopenFailure(client);
            return;
        }

        if (publishLan(server, targetPort)) {
            resetLanReopenState();
            sendClientMessage(client, Component.translatable(
                    "minebackup.message.lan.reopen.success",
                    targetPort));
            return;
        }

        Config.HostReopen config = lanReopenSettings;
        lanReopenAttempts++;
        if (lanReopenAttempts < config.retryCount()) {
            lanReopenWaitTicks = config.retryIntervalTicks();
            return;
        }
        if (!randomFallbackTried && config.allowRandomPortFallback()) {
            int fallbackPort = findAvailablePort();
            if (fallbackPort > 0 && fallbackPort != lanReopenPort) {
                lanReopenPort = fallbackPort;
                lanReopenAttempts = 0;
                randomFallbackTried = true;
                lanReopenWaitTicks = config.retryIntervalTicks();
                sendClientMessage(client, Component.translatable(
                        "minebackup.message.lan.reopen.fallback",
                        fallbackPort));
                return;
            }
        }
        finishLanReopenFailure(client);
    }

    private static boolean publishLan(IntegratedServer server, int port) {
        try {
            GameType gameType = server.getDefaultGameType();
            boolean allowCommands = server.getPlayerList().isAllowCheatsForAllPlayers();
            return server.publishServer(gameType, allowCommands, port);
        } catch (RuntimeException exception) {
            MineBackup.LOGGER.warn("Failed to reopen LAN after restore", exception);
            return false;
        }
    }

    private static void finishLanReopenFailure(Minecraft client) {
        resetLanReopenState();
        sendClientMessage(client, Component.translatable("minebackup.message.lan.reopen.failed"));
    }

    private static void sendClientMessage(Minecraft client, Component message) {
        if (client.player != null) {
            try {
                client.player.displayClientMessage(message, false);
            } catch (RuntimeException | LinkageError exception) {
                MineBackup.LOGGER.warn("Failed to display client restore message", exception);
            }
        }
    }

    private static void resetLanReopenState() {
        lanReopenSettings = null;
        lanReopenWaitTicks = 0;
        lanReopenAttempts = 0;
        lanReopenPort = -1;
        randomFallbackTried = false;
    }

    private static String sanitizeLevelId(String rawLevelId) {
        if (rawLevelId == null) {
            return null;
        }
        String normalized = rawLevelId.trim();
        if (normalized.isEmpty()
                || ".".equals(normalized)
                || "..".equals(normalized)
                || normalized.contains("/")
                || normalized.contains("\\")) {
            return null;
        }
        return normalized;
    }

    private enum State {
        IDLE,
        DELAYING,
        OPENING
    }

    private static int findAvailablePort() {
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (java.io.IOException e) {
            return -1;
        }
    }
}
