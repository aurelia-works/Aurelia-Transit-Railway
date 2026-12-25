package org.mtr.aurelia.dashboard;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.map.LineMap;
import org.mtr.aurelia.client.map.MapGround;
import org.mtr.aurelia.client.map.MapPinLayer;
import org.mtr.aurelia.client.map.MapView;
import org.mtr.aurelia.client.map.ServerTiles;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.map.MapCamera;
import org.mtr.core.data.AreaBase;
import org.mtr.core.data.Depot;
import org.mtr.core.data.NameColorDataBase;
import org.mtr.core.data.Route;
import org.mtr.core.data.TransportMode;
import org.mtr.mod.client.MinecraftClientData;

import javax.annotation.Nullable;

/**
 * What ATR adds to MTR's dashboard map ({@code WidgetMap}), drawn through {@code DashboardMapMixin}: the explored ground
 * of the whole world under MTR's overlays, in place of MTR's picture of the loaded chunks only; the railway as a
 * {@link LineMap}; the depots on their own tab; the trains near the player, the player, and the player's home and landmark
 * pins, which a right-click on the map sets and removes.
 */
public final class DashboardMapLayers {

	/** A depot narrower than this on screen gets a square; MTR's own rectangle is too small to see. */
	private static final int SQUARE_BELOW = 10;
	private static final int OUTLINE = 0xFF05070B;
	private static final int PLATE = 0xC00A0D13;
	private static final int HINT = 0xE60A0D13;
	/** From this zoom in a platform is large enough to click. */
	public static final double PLATFORMS_FROM = 4;

	private static final LineMap LINES = new LineMap();

	private DashboardMapLayers() {
	}

	/** Reads the lines and stations again from the dashboard's data. */
	static void read(TransportMode mode) {
		LINES.read(MinecraftClientData.getDashboardInstance(), mode);
	}

	static LineMap lines() {
		return LINES;
	}

	public static void ground(DrawContext context, LineMap.View view) {
		final int right = view.left() + view.width();
		final int bottom = view.top() + view.height();
		context.enableScissor(view.left(), view.top(), right, bottom);
		MapView.sheet(context, view);
		MapGround.draw(context, view.left(), view.top(), view.width(), view.height(), view.centerX(), view.centerZ(), view.scale());
		ServerTiles.askInView(view.width(), view.height(), view.centerX(), view.centerZ(), view.scale());
		context.disableScissor();
	}

	/** Everything over MTR's own drawing: the network, what is picked, trains, the player and the pins. */
	public static void network(DrawContext context, LineMap.View view, boolean stations, @Nullable Text hint, double mouseX, double mouseY) {
		final boolean editing = hint != null;
		final NameColorDataBase picked = NetworkPanel.onMap();
		context.enableScissor(view.left(), view.top(), view.left() + view.width(), view.top() + view.height());
		final boolean area = !editing && picked instanceof AreaBase<?, ?>;
		LINES.draw(context, view, picked instanceof Route ? picked.getId() : 0, area ? picked.getId() : 0, mouseX, mouseY, !stations ? LineMap.Detail.FADED : editing ? LineMap.Detail.EDITING : LineMap.Detail.FULL);
		if (!stations) {
			depots(context, view, picked);
		}
		if (area && AreaBase.validCorners((AreaBase<?, ?>) picked)) {
			frame(context, view, (AreaBase<?, ?>) picked);
		}
		final MapCamera camera = new MapCamera(view.centerX(), view.centerZ(), view.scale());
		// MapCamera stops at 8 pixels a block; closer in MTR draws the player and the platforms at their real size
		if (camera.scale() == view.scale()) {
			MapView.drawTrains(context, view.left(), view.top(), view.width(), view.height(), camera, 4);
			final ClientPlayerEntity player = MinecraftClient.getInstance().player;
			if (player != null) {
				MapView.drawPlayer(context, player, camera, view.left(), view.top(), view.width(), view.height());
			}
		}
		MapPinLayer.draw(context, view.left(), view.top(), view.width(), view.height(), view.centerX(), view.centerZ(), view.scale());
		if (editing) {
			final TextRenderer font = MinecraftClient.getInstance().textRenderer;
			final Text shown = stations && picked instanceof Route && view.scale() < PLATFORMS_FROM ? Text.translatable("gui.aurelia.network.hint.closer") : hint;
			context.fill(view.left(), view.top(), view.left() + view.width(), view.top() + 16, HINT);
			context.drawText(font, shown, view.left() + 6, view.top() + 4, AureliaPalette.TEXT, false);
		}
		context.disableScissor();
	}

	private static void depots(DrawContext context, LineMap.View view, NameColorDataBase picked) {
		final TextRenderer font = MinecraftClient.getInstance().textRenderer;
		for (final Depot depot : MinecraftClientData.getDashboardInstance().depots) {
			if (!AreaBase.validCorners(depot)) {
				continue;
			}
			final double size = Math.max(depot.getMaxX() - depot.getMinX(), depot.getMaxZ() - depot.getMinZ()) * view.scale();
			final int x = (int) Math.round(view.x((depot.getMinX() + depot.getMaxX() + 1) / 2.0));
			final int y = (int) Math.round(view.y((depot.getMinZ() + depot.getMaxZ() + 1) / 2.0));
			if (size < SQUARE_BELOW) {
				context.fill(x - 5, y - 5, x + 5, y + 5, OUTLINE);
				context.fill(x - 4, y - 4, x + 4, y + 4, AureliaPalette.TEXT);
				context.fill(x - 2, y - 2, x + 2, y + 2, AureliaPalette.visible(depot.getColor()));
			}
			final String name = MtrBridge.displayName(depot.getName());
			final int width = font.getWidth(name);
			context.fill(x - width / 2 - 2, y + 7, x - width / 2 + width + 2, y + 18, depot == picked ? OUTLINE : PLATE);
			context.drawText(font, name, x - width / 2, y + 9, AureliaPalette.TEXT, false);
		}
	}

	/** Two lines round a station or depot that is large enough on screen to show as its own area. */
	private static void frame(DrawContext context, LineMap.View view, AreaBase<?, ?> area) {
		final int x = (int) Math.floor(view.x(area.getMinX()));
		final int y = (int) Math.floor(view.y(area.getMinZ()));
		final int w = (int) Math.ceil((area.getMaxX() - area.getMinX()) * view.scale());
		final int h = (int) Math.ceil((area.getMaxZ() - area.getMinZ()) * view.scale());
		if (Math.max(w, h) >= SQUARE_BELOW) {
			AureliaChrome.frame(context, x - 2, y - 2, w + 4, h + 4, OUTLINE);
			AureliaChrome.frame(context, x - 1, y - 1, w + 2, h + 2, AureliaPalette.TEXT);
		}
	}

	/** Where the pointer is, at the foot of the map; under the card it is not needed. */
	public static void coordinates(DrawContext context, LineMap.View view, double mouseX, double mouseY) {
		if (NetworkPanel.cardShown() || mouseX < view.left() || mouseY < view.top()) {
			return;
		}
		final TextRenderer font = MinecraftClient.getInstance().textRenderer;
		final String text = (int) Math.floor(view.centerX() + (mouseX - view.left() - view.width() / 2.0) / view.scale()) + ", " + (int) Math.floor(view.centerZ() + (mouseY - view.top() - view.height() / 2.0) / view.scale());
		final int left = view.left() + 4;
		final int top = view.top() + view.height() - 15;
		context.fill(left, top, left + font.getWidth(text) + 6, top + 11, PLATE);
		context.drawText(font, text, left + 3, top + 2, AureliaPalette.TEXT_DIM, false);
	}
}
