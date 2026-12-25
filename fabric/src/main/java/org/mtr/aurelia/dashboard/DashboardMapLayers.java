package org.mtr.aurelia.dashboard;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.map.LineMap;
import org.mtr.aurelia.client.map.LiveNetwork;
import org.mtr.aurelia.client.map.MapGround;
import org.mtr.aurelia.client.map.MapPinLayer;
import org.mtr.aurelia.client.map.MapView;
import org.mtr.aurelia.client.map.ServerTiles;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.map.MapCamera;
import org.mtr.core.data.AreaBase;
import org.mtr.core.data.Depot;
import org.mtr.core.data.NameColorDataBase;
import org.mtr.core.data.Route;
import org.mtr.core.data.TransportMode;
import org.mtr.mod.client.MinecraftClientData;

import javax.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What ATR adds to MTR's dashboard map ({@code WidgetMap}), drawn through {@code DashboardMapMixin}: the explored ground
 * of the whole world under MTR's overlays, in place of MTR's picture of the loaded chunks only; the railway as a
 * {@link LineMap}; the depots on their own tab; the trains near the player, the player, and the player's home and landmark
 * pins, which a right-click on the map sets and removes.
 */
public final class DashboardMapLayers {

	/** An area narrower than this on screen has its dot marked instead of its outline. */
	private static final int OUTLINE_FROM = 10;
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
		MapView.wash(context, view);
		ServerTiles.askInView(view.width(), view.height(), view.centerX(), view.centerZ(), view.scale());
		context.disableScissor();
	}

	/** Everything over MTR's own drawing: the network, what is picked, trains, the player and the pins. */
	public static void network(DrawContext context, LineMap.View view, boolean stations, @Nullable Text hint, double mouseX, double mouseY) {
		LiveNetwork.ask();
		final boolean editing = hint != null;
		final NameColorDataBase picked = NetworkPanel.onMap();
		context.enableScissor(view.left(), view.top(), view.left() + view.width(), view.top() + view.height());
		final boolean area = !editing && picked instanceof AreaBase<?, ?>;
		final boolean depots = !editing || !stations;
		LINES.draw(context, view, picked instanceof Route ? picked.getId() : 0, area ? picked.getId() : 0, mouseX, mouseY, editing ? LineMap.Detail.EDITING : LineMap.Detail.FULL,
				() -> depots ? depots(context, view, picked) : List.of());
		if (depots) {
			depotNames(context, view, picked, mouseX, mouseY);
		}
		if (area && AreaBase.validCorners((AreaBase<?, ?>) picked)) {
			frame(context, view, (AreaBase<?, ?>) picked, AureliaPalette.ACCENT);
		}
		final AreaBase<?, ?> pointed = editing ? null : NetworkPanel.areaAt(view, mouseX, mouseY);
		if (pointed != null && pointed != picked) {
			frame(context, view, pointed, AureliaPalette.INK);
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
			final TextRenderer font = AureliaFont.ui();
			final Text shown = stations && picked instanceof Route ? Text.translatable(view.scale() < PLATFORMS_FROM ? "gui.aurelia.network.hint.closer" : "gui.aurelia.network.hint.stops") : hint;
			final int left = view.left() + view.covered() + 6;
			final List<OrderedText> lines = font.wrapLines(shown, Math.max(60, view.left() + view.width() - left - 90));
			AureliaChrome.panel(context, left, view.top() + 6, lines.stream().mapToInt(font::getWidth).max().orElse(0) + 14, 8 + 10 * lines.size(), AureliaPalette.SURFACE);
			for (int i = 0; i < lines.size(); i++) {
				context.drawText(font, lines.get(i), left + 7, view.top() + 11 + 10 * i, AureliaPalette.TEXT, false);
			}
		}
		context.disableScissor();
	}

	/** Depots as small ink squares. Returns where they are, for the names to keep clear of. */
	private static List<int[]> depots(DrawContext context, LineMap.View view, @Nullable NameColorDataBase picked) {
		final List<int[]> places = new ArrayList<>();
		for (final Depot depot : MinecraftClientData.getDashboardInstance().depots) {
			if (!AreaBase.validCorners(depot)) {
				continue;
			}
			final int x = middleX(view, depot);
			final int y = middleY(view, depot);
			places.add(new int[]{x, y, 6});
			AureliaChrome.smooth(context, x - 6, y - 6, 12, 12, 3, depot == picked ? AureliaPalette.ACCENT : AureliaPalette.PAPER);
			AureliaChrome.smooth(context, x - 5, y - 5, 10, 10, 2, AureliaPalette.INK);
			// a shed: a roof over two tracks
			context.fill(x - 3, y - 2, x + 3, y - 1, 0xFFFFFFFF);
			context.fill(x - 3, y - 1, x - 2, y + 3, 0xFFFFFFFF);
			context.fill(x + 2, y - 1, x + 3, y + 3, 0xFFFFFFFF);
		}
		return places;
	}

	/** Only the picked depot and the one under the pointer say their names. */
	private static void depotNames(DrawContext context, LineMap.View view, @Nullable NameColorDataBase picked, double mouseX, double mouseY) {
		final TextRenderer font = AureliaFont.ui();
		final Depot pointed = depotAt(view, mouseX, mouseY);
		for (final Depot depot : MinecraftClientData.getDashboardInstance().depots) {
			if (AreaBase.validCorners(depot) && (depot == picked || depot == pointed)) {
				final String name = MtrBridge.displayName(depot.getName());
				final int width = font.getWidth(name) + 8;
				final int left = middleX(view, depot) - width / 2;
				// under the square, or under its area where that is what shows
				final int top = Math.max(middleY(view, depot) + 8, Math.min(view.top() + view.height() - 16, (int) Math.ceil(view.y(depot.getMaxZ())) + 5));
				context.getMatrices().push();
				// over the names of the stations
				context.getMatrices().translate(0, 0, 1);
				AureliaChrome.smooth(context, left, top, width, 13, 3, AureliaPalette.INK);
				context.drawText(font, name, left + 4, top + 2, AureliaPalette.TEXT, false);
				context.getMatrices().pop();
			}
		}
	}

	private static int middleX(LineMap.View view, Depot depot) {
		return (int) Math.round(view.x((depot.getMinX() + depot.getMaxX() + 1) / 2.0));
	}

	private static int middleY(LineMap.View view, Depot depot) {
		return (int) Math.round(view.y((depot.getMinZ() + depot.getMaxZ() + 1) / 2.0));
	}

	/** The depot whose square is at a point of the screen. */
	@Nullable
	static Depot depotAt(LineMap.View view, double x, double y) {
		for (final Depot depot : MinecraftClientData.getDashboardInstance().depots) {
			if (AreaBase.validCorners(depot) && Math.max(Math.abs(middleX(view, depot) - x), Math.abs(middleY(view, depot) - y)) <= 6) {
				return depot;
			}
		}
		return null;
	}

	/** A band round a station or depot that is large enough on screen to show as its own area. */
	private static void frame(DrawContext context, LineMap.View view, AreaBase<?, ?> area, int colour) {
		frame(context, view, area.getMinX(), area.getMinZ(), area.getMaxX(), area.getMaxZ(), colour);
	}

	private static void frame(DrawContext context, LineMap.View view, double minX, double minZ, double maxX, double maxZ, int colour) {
		final int x = (int) Math.floor(view.x(minX));
		final int y = (int) Math.floor(view.y(minZ));
		final int w = (int) Math.ceil((maxX - minX) * view.scale());
		final int h = (int) Math.ceil((maxZ - minZ) * view.scale());
		if (Math.max(w, h) >= OUTLINE_FROM) {
			AureliaChrome.roundedFrame(context, x - 2, y - 2, w + 4, h + 4, 3, colour);
			AureliaChrome.roundedFrame(context, x - 1, y - 1, w + 2, h + 2, 2, colour);
		}
	}

	/** The area being drawn: its edge breathes, as in MTR 4.1, and its size in blocks stands over it, where no station name goes first. */
	public static void drawn(DrawContext context, LineMap.View view, int x1, int z1, int x2, int z2) {
		final double minX = Math.min(x1, x2);
		final double minZ = Math.min(z1, z2);
		final double maxX = Math.max(x1, x2);
		final double maxZ = Math.max(z1, z2);
		context.enableScissor(view.left() + view.covered(), view.top(), view.left() + view.width(), view.top() + view.height());
		frame(context, view, minX, minZ, maxX, maxZ, AureliaChrome.fade(AureliaPalette.ACCENT, (float) (0.7 + 0.3 * Math.sin(AureliaMotion.now() * Math.PI / 1000))));
		final TextRenderer font = AureliaFont.ui();
		final String size = (int) (maxX - minX) + " × " + (int) (maxZ - minZ);
		final int width = font.getWidth(size) + 8;
		final int left = (int) Math.round(view.x((minX + maxX) / 2)) - width / 2;
		final int top = Math.max(view.top() + 30, (int) Math.floor(view.y(minZ)) - 18);
		context.getMatrices().push();
		context.getMatrices().translate(0, 0, 1);
		AureliaChrome.smooth(context, left, top, width, 13, 3, AureliaPalette.INK);
		context.drawText(font, size, left + 4, top + 2, AureliaPalette.TEXT, false);
		context.getMatrices().pop();
		context.disableScissor();
	}

	/** Where the pointer is, small at the foot of the map. */
	public static void coordinates(DrawContext context, LineMap.View view, double mouseX, double mouseY) {
		if (NetworkPanel.covers(mouseX, mouseY)) {
			return;
		}
		final TextRenderer font = AureliaFont.ui();
		final String text = (int) Math.floor(view.centerX() + (mouseX - view.left() - view.width() / 2.0) / view.scale()) + ", " + (int) Math.floor(view.centerZ() + (mouseY - view.top() - view.height() / 2.0) / view.scale());
		final int right = view.left() + view.width() - view.buttons() - 8;
		context.drawText(font, text, right - font.getWidth(text), view.top() + view.height() - 15, AureliaPalette.INK, false);
	}
}
