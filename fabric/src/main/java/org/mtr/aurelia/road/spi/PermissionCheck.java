/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.spi;

import java.util.UUID;

/**
 * Whether a player holds a Stratos permission node, such as {@code stratos.roads.apply} (editor-protocol §7). Asked on
 * the server for every request. ATR's check ({@code StratosPermissions}) gives the nodes to the singleplayer world's
 * host and to operators only, by level (2, or 4 for {@code stratos.limits.bypass} and {@code stratos.admin}); creative
 * mode and permissions mods play no part.
 */
@FunctionalInterface
public interface PermissionCheck {
    boolean has(UUID player, String node);
}
