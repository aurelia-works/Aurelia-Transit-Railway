package org.mtr.aurelia.dashboard;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.screen.JumpScreen;
import org.mtr.core.data.AreaBase;
import org.mtr.core.data.Station;
import org.mtr.mod.data.IGui;
import org.mtr.mod.screen.DashboardList;
import org.mtr.mod.screen.DashboardListItem;
import org.mtr.mod.screen.DashboardScreen;

import javax.annotation.Nullable;

/**
 * A Teleport button on the dashboard's station list, beside the hovered row's own buttons. It sends the same
 * {@code /atr_jump} as the panel's Jump tool (onto the station's first platform, else its centre at the player's height),
 * so the server checks the same rule: operators and the single-player host. Others never see the button.
 */
public final class StationTeleport {

	private StationTeleport() {
	}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			if (!(screen instanceof DashboardScreen) || !(screen instanceof Dashboard41Access access)) {
				return;
			}
			final ButtonWidget button = ButtonWidget.builder(Text.translatable("gui.aurelia.dashboard.teleport_short"), pressed -> teleport(access.atr$dashboardList()))
					.dimensions(0, 0, IGui.SQUARE_SIZE, IGui.SQUARE_SIZE)
					.tooltip(Tooltip.of(Text.translatable("gui.aurelia.dashboard.teleport_station")))
					.build();
			button.visible = false;
			Screens.getButtons(screen).add(button);
			ScreenEvents.beforeRender(screen).register((renderedScreen, context, mouseX, mouseY, delta) -> {
				final DashboardList list = access.atr$dashboardList();
				button.visible = hoveredStation(list) != null && ClientOperators.isOperator(MinecraftClient.getInstance());
				if (button.visible) {
					button.setX(list.getRowButtonsX() - IGui.SQUARE_SIZE);
					button.setY(list.getRowButtonsY());
				}
			});
		});
	}

	@Nullable
	private static Station hoveredStation(DashboardList list) {
		final DashboardListItem item = list.getHoverItemWithFind();
		return item != null && item.data instanceof Station station ? station : null;
	}

	private static void teleport(DashboardList list) {
		final Station station = hoveredStation(list);
		if (station != null) {
			teleport(station);
		}
	}

	static void teleport(AreaBase<?, ?> area) {
		final MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || !ClientOperators.isOperator(client)) {
			return;
		}
		JumpScreen.areaCommand(area).ifPresent(command -> {
			client.player.networkHandler.sendCommand(command);
			client.setScreen(null);
		});
	}
}
