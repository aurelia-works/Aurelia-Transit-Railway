/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.fabric.net;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import org.mtr.aurelia.road.proto.EditorServer;

/**
 * Who holds a Stratos permission node (editor-protocol §7). Every player holds every node, so a player who isn't an
 * operator can build, edit, undo and run the world tasks too (add-on fix 04: no admin or ops-only refusals). The one
 * exception is {@code stratos.limits.bypass}: the edit limits still apply to everyone below {@link #LIMITS_BYPASS_LEVEL}.
 * The singleplayer world's owner holds every node, so cheats needn't be on. Stratos asked a permissions mod first;
 * ATR needs no permissions library.
 */
public final class StratosPermissions {
    /** The operator level {@code stratos.limits.bypass} needs. */
    public static final int LIMITS_BYPASS_LEVEL = 4;

    private StratosPermissions() {
    }

    /** Whether {@code player} holds {@code node}. */
    public static boolean has(ServerPlayerEntity player, String node) {
        if (!node.equals(EditorServer.NODE_LIMITS_BYPASS)) {
            return true;
        }
        MinecraftServer server = player.getServer();
        return server != null && server.isHost(player.getGameProfile()) || player.hasPermissionLevel(LIMITS_BYPASS_LEVEL);
    }
}
