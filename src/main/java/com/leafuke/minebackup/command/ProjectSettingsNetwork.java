package com.leafuke.minebackup.command;

import com.leafuke.minebackup.MineBackup;
import com.leafuke.minebackup.interop.InteropClient;
import com.leafuke.minebackup.util.Maths;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

/**
 * Server-owned project settings. Page responses are correlated to a single screen request.
 *
 * <p>Upstream targets the 1.20.5+ payload/codec API ({@code CustomPayload},
 * {@code PacketCodec}, {@code RegistryByteBuf}). Minecraft 1.20.1 predates all of
 * those, so this port uses the classic Fabric Networking v1 channel API with
 * hand-written {@link FriendlyByteBuf} serialisation.
 */
public final class ProjectSettingsNetwork {
    private ProjectSettingsNetwork() {
    }

    public static final UUID NONE = new UUID(0, 0);
    private static final int PAGE_SIZE = 12;

    public static final ResourceLocation REQUEST_CHANNEL = new ResourceLocation("minebackup", "project_request_v1");
    public static final ResourceLocation VIEW_CHANNEL = new ResourceLocation("minebackup", "project_settings_v1");

    public record Request(UUID request, UUID session, InteropClient.Selection action, String key, String scope, int page) {
        public void write(FriendlyByteBuf buffer) {
            buffer.writeUUID(request);
            buffer.writeUUID(session);
            buffer.writeEnum(action);
            buffer.writeUtf(key, 2048);
            buffer.writeUtf(scope, 16);
            buffer.writeVarInt(page);
        }

        public static Request read(FriendlyByteBuf buffer) {
            return new Request(buffer.readUUID(), buffer.readUUID(),
                    buffer.readEnum(InteropClient.Selection.class), buffer.readUtf(2048),
                    buffer.readUtf(16), buffer.readVarInt());
        }
    }

    public record Row(String key, String label, String scope) {
    }

    public record View(UUID request, UUID session, String code, String detail, boolean manage, boolean fixed,
                       String last, String current, List<Row> rows, int page, int pages) {
        public void write(FriendlyByteBuf buffer) {
            buffer.writeUUID(request);
            buffer.writeUUID(session);
            buffer.writeUtf(code);
            buffer.writeUtf(detail);
            buffer.writeBoolean(manage);
            buffer.writeBoolean(fixed);
            buffer.writeUtf(last);
            buffer.writeUtf(current);
            buffer.writeVarInt(rows.size());
            for (Row row : rows) {
                buffer.writeUtf(row.key(), 2048);
                buffer.writeUtf(row.label());
                buffer.writeUtf(row.scope(), 16);
            }
            buffer.writeVarInt(page);
            buffer.writeVarInt(pages);
        }

        public static View read(FriendlyByteBuf buffer) {
            UUID request = buffer.readUUID();
            UUID session = buffer.readUUID();
            String code = buffer.readUtf();
            String detail = buffer.readUtf();
            boolean manage = buffer.readBoolean();
            boolean fixed = buffer.readBoolean();
            String last = buffer.readUtf();
            String current = buffer.readUtf();
            int count = buffer.readVarInt();
            if (count < 0 || count > PAGE_SIZE) {
                throw new io.netty.handler.codec.DecoderException("Invalid project page size");
            }
            var rows = new ArrayList<Row>(count);
            for (int i = 0; i < count; i++) {
                rows.add(new Row(buffer.readUtf(2048), buffer.readUtf(), buffer.readUtf(16)));
            }
            return new View(request, session, code, detail, manage, fixed, last, current,
                    List.copyOf(rows), buffer.readVarInt(), buffer.readVarInt());
        }
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(REQUEST_CHANNEL, (server, player, handler, buffer, sender) -> {
            Request packet = Request.read(buffer);
            server.execute(() -> handle(server, player, packet));
        });
    }

    private static void handle(net.minecraft.server.MinecraftServer server, ServerPlayer player, Request packet) {
        if (!ServerPlayNetworking.canSend(player, VIEW_CHANNEL)) {
            return;
        }
        var link = MineBackup.knotLink().client();
        var world = link.world();
        boolean edit = packet.action != InteropClient.Selection.REFRESH;
        if (!CommandPermissions.canUsePlayer(server, player)) {
            send(player, empty(packet, "permission_denied"));
            return;
        }
        if (world == null || edit && !world.session().equals(packet.session)) {
            send(player, empty(packet, "stale_binding"));
            return;
        }
        Callable<Boolean> access = () -> server.submit(() -> link.isCurrentWorld(world)
                && server.getPlayerList().getPlayer(player.getUUID()) == player
                && CommandPermissions.canUsePlayer(server, player)).get(5, TimeUnit.SECONDS);
        link.choose(world, packet.action, packet.key, packet.scope, access).whenComplete((status, error) ->
                server.execute(() -> {
                    if (server.getPlayerList().getPlayer(player.getUUID()) != player) {
                        return;
                    }
                    if (!link.isCurrentWorld(world) || !CommandPermissions.canUsePlayer(server, player)) {
                        send(player, empty(packet, "stale_binding"));
                        return;
                    }
                    if (error != null) {
                        send(player, empty(packet, "unverified"));
                        return;
                    }
                    var choices = status.choices().stream().filter(c -> !c.target().isEmpty()).toList();
                    int pages = Math.max(1, (choices.size() + PAGE_SIZE - 1) / PAGE_SIZE);
                    int page = Maths.clamp(packet.page, 0, pages - 1);
                    var rows = new ArrayList<Row>();
                    for (var c : choices.subList(page * PAGE_SIZE, Math.min(choices.size(), (page + 1) * PAGE_SIZE))) {
                        rows.add(new Row(c.key(), c.display(), c.scope()));
                    }
                    var pref = link.preference();
                    var binding = link.binding();
                    send(player, new View(packet.request, world.session(), status.code(), status.detail(),
                            true, pref.fixed(), pref.fixed() ? pref.pinnedLabel() : pref.label(),
                            binding == null || binding.id() == null ? "" : binding.choice().display(),
                            rows, page, pages));
                }));
    }

    private static void send(ServerPlayer player, View view) {
        FriendlyByteBuf buffer = PacketByteBufs.create();
        view.write(buffer);
        ServerPlayNetworking.send(player, VIEW_CHANNEL, buffer);
    }

    private static View empty(Request packet, String reason) {
        return new View(packet.request, NONE, reason, "", false, false, "", "", List.of(), 0, 1);
    }
}
