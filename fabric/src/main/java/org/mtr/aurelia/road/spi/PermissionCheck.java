/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.spi;

import java.util.UUID;

/**
 * Whether a player holds a Stratos permission node, such as {@code stratos.roads.apply} (editor-protocol §7). Asked on
 * the server for every request. ATR's check ({@code StratosPermissions}) gives every player every node but
 * {@code stratos.limits.bypass}, which needs operator level 4 (add-on fix 04). The singleplayer world's owner holds every node.
 */
@FunctionalInterface
public interface PermissionCheck {
    boolean has(UUID player, String node);
}
