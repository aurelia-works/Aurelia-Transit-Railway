/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.fabric.net;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import org.mtr.aurelia.road.proto.EditorServer;

/**
 * Who holds a Stratos permission node (editor-protocol §7). Only two kinds of player may build with Stratos (Jah,
 * 2026-12-03): the host of a singleplayer world, who holds every node so cheats needn't be on, and operators, by level:
 * {@link #ADMIN_LEVEL} for {@code stratos.limits.bypass} and {@code stratos.admin}, so that level-2 operators still have
 * the limits, and {@link #EDIT_LEVEL} for the rest. Nothing else counts: not creative mode, not a config, not what the
 * client says. The server asks this for every request, so a client that hides nothing is still refused. ATR asks no
 * permissions mod, so none can hand the nodes to a player who isn't an operator.
 */
public final class StratosPermissions {
    /** The operator level each node needs. */
    public static final int EDIT_LEVEL = 2;
    /** The operator level {@code stratos.limits.bypass} and {@code stratos.admin} need. */
    public static final int ADMIN_LEVEL = 4;
    /** Baking the world to vanilla and redrawing every road's markings; later journal repair and data commands. */
    public static final String NODE_ADMIN = EditorServer.NODE_ADMIN;

    private StratosPermissions() {
    }

    /** Whether {@code player} holds {@code node}. */
    public static boolean has(ServerPlayerEntity player, String node) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        return allows(server.isHost(player.getGameProfile()), server.getPermissionLevel(player.getGameProfile()), node);
    }

    /**
     * The rule itself: whether a player holds {@code node} who is (or isn't) the singleplayer world's host and has
     * {@code operatorLevel} (0 for a player who isn't an operator). Game mode is not part of it.
     */
    public static boolean allows(boolean host, int operatorLevel, String node) {
        return host || operatorLevel >= level(node);
    }

    /** The operator level {@code node} needs. */
    public static int level(String node) {
        return node.equals(EditorServer.NODE_LIMITS_BYPASS) || node.equals(NODE_ADMIN) ? ADMIN_LEVEL : EDIT_LEVEL;
    }
}
