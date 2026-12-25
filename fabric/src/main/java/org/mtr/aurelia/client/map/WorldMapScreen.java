package org.mtr.aurelia.client.map;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.atr.compat.ClientCompat;
import org.mtr.atr.compat.CompatScreen;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUi;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.client.screen.NetworkRows;
import org.mtr.aurelia.dashboard.Dashboard41;
import org.mtr.aurelia.map.MapCamera;
import org.mtr.core.data.Station;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The full-screen map: drag to move, scroll to zoom about the cursor, C to come back to the player, right-click to set
 * home, add a landmark or remove a pin. Laid out like the dashboard: the map in the whole window, the stations seen so far
 * in a searchable list on a panel floating over it, where a pick moves the map there, its switches (the same as the panel's
 * Map tab) at the top, its buttons at the right and the place under the cursor at the foot. The world keeps running behind it.
 */
public final class WorldMapScreen extends CompatScreen {

	private static final int MARGIN = Dashboard41.MARGIN;
	private static final int PAD = 8;
	private static final int FIELD = 16;
	private static double lastScale = 1;
	private static String lastFilter = "";

	private final MapCamera camera;
	private final PinMenu pinMenu = new PinMenu();
	private PickList<Long> stations;
	private TextFieldWidget filter;
	@Nullable
	private SeenNetwork network;
	private int version;
	private Box panel;
	private boolean dragging;
	private int cursorX = Integer.MIN_VALUE;
	private int cursorZ = Integer.MIN_VALUE;
	private Text cursor = Text.empty();
	/** How to use the map, as far as the foot of it has room. */
	private Text hint = Text.empty();

	public WorldMapScreen() {
		super(Text.translatable("gui.aurelia.map.title"));
		final var player = MinecraftClient.getInstance().player;
		camera = new MapCamera(player == null ? 0 : player.getX(), player == null ? 0 : player.getZ(), lastScale);
	}

	@Override
	protected void init() {
		panel = Dashboard41.panelBox(width, height);
		layerY = MARGIN;
		int x = panel.right() + MARGIN;
		x = layer(x, "gui.aurelia.map.layer.lines", "gui.aurelia.map.lines", MapSettings::lines, MapSettings::toggleLines);
		x = layer(x, "gui.aurelia.map.layer.rails", "gui.aurelia.map.rails", MapSettings::rails, MapSettings::toggleRails);
		x = layer(x, "gui.aurelia.map.layer.stations", "gui.aurelia.map.stations", MapSettings::stations, MapSettings::toggleStations);
		x = layer(x, "gui.aurelia.map.layer.trains", "gui.aurelia.map.trains", MapSettings::trains, MapSettings::toggleTrains);
		layer(x, "gui.aurelia.map.layer.busy", "gui.aurelia.map.busy", MapSettings::busy, MapSettings::toggleBusy);

		final MapButton[] buttons = {
				new MapButton(MapButton.IN, Text.translatable("gui.aurelia.network.zoom_in"), () -> false, () -> zoom(1.6)),
				new MapButton(MapButton.OUT, Text.translatable("gui.aurelia.network.zoom_out"), () -> false, () -> zoom(0.625)),
				new MapButton(MapButton.WHOLE, Text.translatable("gui.aurelia.network.whole"), () -> false, this::whole),
				new MapButton(MapButton.ME, Text.translatable("gui.aurelia.network.me"), () -> false, this::centre)
		};
		int y = height - MARGIN - buttons.length * (MapButton.SIZE + 1);
		for (final MapButton button : buttons) {
			button.setX(width - MARGIN - MapButton.SIZE);
			button.setY(y);
			addDrawableChild(button);
			y += MapButton.SIZE + 1;
		}

		filter = addDrawableChild(new TextFieldWidget(textRenderer, panel.x() + PAD - 1, panel.y() + PAD - 1, panel.w() - 2 * PAD + 2, FIELD, Text.translatable("gui.aurelia.map.find_station")));
		filter.setMaxLength(64);
		filter.setText(lastFilter);
		final Long picked = stations == null ? null : stations.picked();
		stations = addDrawableChild(new PickList<Long>(new Box(panel.x() + 3, panel.y() + 26, panel.w() - 5, panel.h() - 30), AureliaPalette.ACCENT, this::goTo).whenEmpty(Text.translatable("gui.aurelia.map.stations_none")));
		stations.search(lastFilter);
		network = null;
		readStations(picked);
		filter.setChangedListener(text -> {
			lastFilter = text;
			stations.search(text);
		});
		final int room = width - panel.right() - 90;
		hint = Text.translatable("gui.aurelia.map.hint");
		if (textRenderer.getWidth(hint) > room) {
			hint = Text.translatable("gui.aurelia.map.hint.short");
		}
		if (textRenderer.getWidth(hint) > room) {
			hint = Text.empty();
		}
	}

	private int layerY;

	/** A switch as a small pill: its dot lit while its layer shows; on the next row where this one is full. Returns where the next one goes. */
	private int layer(int x, String key, String longKey, BooleanSupplier on, Runnable flip) {
		final Text name = Text.translatable(key);
		final int w = AureliaFont.strong().getWidth(name) + 20;
		if (x + w > width - MARGIN) {
			x = panel.right() + MARGIN;
			layerY += Dashboard41.BAR + 3;
		}
		final LayerTab tab = addDrawableChild(new LayerTab(new Box(x, layerY, w, Dashboard41.BAR), name, on, flip));
		tab.setTooltip(Tooltip.of(Text.translatable(longKey, ScreenTexts.onOrOff(on.getAsBoolean()))));
		return x + w + 3;
	}

	/** Reads the list again when the map has seen another station. */
	private void readStations(@Nullable Long picked) {
		final SeenNetwork now = MapClient.network();
		if (now == network && (now == null || now.stationsVersion() == version)) {
			return;
		}
		network = now;
		version = now == null ? 0 : now.stationsVersion();
		final List<PickList.Row<Long>> rows = new ArrayList<>();
		if (now != null) {
			// a station the server no longer has is not offered, once the server's list for this world is in
			final var known = MtrBridge.dashboardData().stationIdMap;
			final boolean listed = now.stationsById().keySet().stream().anyMatch(id -> known.containsKey((long) id));
			now.stationsById().entrySet().stream().filter(entry -> !listed || known.containsKey((long) entry.getKey())).forEach(entry -> {
				final long id = entry.getKey();
				final SeenNetwork.Area area = entry.getValue();
				rows.add(new PickList.Row<>(id, Text.literal(MtrBridge.displayName(area.name())),
					detail(id, area), 0xFF000000 | area.color(), PickList.State.NONE));
			});
		}
		rows.sort(Comparator.comparing(row -> row.title().getString(), String.CASE_INSENSITIVE_ORDER));
		stations.set(rows, picked);
		filter.setPlaceholder(Text.translatable("gui.aurelia.network.search.stations", rows.size()).styled(style -> style.withColor(AureliaPalette.TEXT_DIM & 0xFFFFFF)));
	}

	/** The lines that call there, once the server has sent them; until then where it is. */
	private static Text detail(long id, SeenNetwork.Area area) {
		final Station station = MtrBridge.dashboardData().stationIdMap.get(id);
		return station == null ? Text.translatable("gui.aurelia.map.cursor", (area.minX() + area.maxX()) / 2, (area.minZ() + area.maxZ()) / 2) : NetworkRows.station(station).detail();
	}

	private void goTo(@Nullable Long id) {
		final SeenNetwork.Area area = network == null || id == null ? null : network.stationsById().get(id);
		if (area != null) {
			centre((area.minX() + area.maxX() + 1) / 2.0, (area.minZ() + area.maxZ() + 1) / 2.0);
		}
	}

	private void centre() {
		if (client != null && client.player != null) {
			centre(client.player.getX(), client.player.getZ());
		}
	}

	/** Puts a place in the middle of what the panel leaves free. */
	private void centre(double x, double z) {
		camera.center(x - panel.right() / 2.0 / camera.scale(), z);
	}

	private void whole() {
		final double[] box = MapView.network();
		if (box != null) {
			zoom(Math.min(1, Math.min((width - panel.right() - 90) / Math.max(1, box[2] - box[0]), (height - 60) / Math.max(1, box[3] - box[1]))) / camera.scale());
			centre((box[0] + box[2]) / 2, (box[1] + box[3]) / 2);
		}
	}

	private void zoom(double factor) {
		camera.zoomAt(factor, (panel.right() + width) / 2.0, height / 2.0, 0, 0, width, height);
		lastScale = camera.scale();
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		// claims this frame's background, so super.render on 1.20.4 does not dim the map
		ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		readStations(stations.picked());
		MapView.draw(context, 0, 0, width, height, panel.right(), camera, stations.picked() == null ? 0 : stations.picked(), true, mouseX, mouseY);
		ServerTiles.askInView(width, height, camera.centerX(), camera.centerZ(), camera.scale());
		AureliaChrome.panel(context, panel.x(), panel.y(), panel.w(), panel.h(), AureliaPalette.SURFACE);
		super.render(context, mouseX, mouseY, delta);
		final int worldX = (int) Math.floor(camera.worldX(mouseX, 0, width));
		final int worldZ = (int) Math.floor(camera.worldZ(mouseY, 0, height));
		if (worldX != cursorX || worldZ != cursorZ) {
			cursorX = worldX;
			cursorZ = worldZ;
			cursor = Text.translatable("gui.aurelia.map.cursor", worldX, worldZ);
		}
		final Text foot = panel.contains(mouseX, mouseY) ? hint : cursor;
		context.drawText(textRenderer, foot, panel.right() + MARGIN + 2, height - MARGIN - 9, AureliaPalette.INK, false);
		pinMenu.render(context, mouseX, mouseY, width, height);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (pinMenu.click(mouseX, mouseY)) {
			return true;
		}
		if (super.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		if (panel.contains(mouseX, mouseY) || hoveredElement(mouseX, mouseY).isPresent()) {
			return false;
		}
		setFocused(null);
		if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
			final int worldX = (int) Math.floor(camera.worldX(mouseX, 0, width));
			final int worldZ = (int) Math.floor(camera.worldZ(mouseY, 0, height));
			pinMenu.open((int) mouseX, (int) mouseY, worldX, worldZ, MapPinLayer.hit(mouseX, mouseY, 0, 0, width, height, camera.centerX(), camera.centerZ(), camera.scale()));
			return true;
		}
		dragging = button == 0;
		return dragging;
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		dragging = false;
		stations.release();
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		if (dragging) {
			camera.drag(deltaX, deltaY);
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
	}

	@Override
	protected boolean onMouseScrolled(double mouseX, double mouseY, double amount) {
		if (panel.contains(mouseX, mouseY)) {
			return stations.mouseScrolled(mouseX, mouseY, amount);
		}
		camera.zoomAt(amount > 0 ? 1.25 : 0.8, mouseX, mouseY, 0, 0, width, height);
		lastScale = camera.scale();
		return true;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE && pinMenu.isOpen()) {
			pinMenu.close();
			return true;
		}
		if (filter.isFocused()) {
			// typing goes to the filter; Enter goes to the first match, the arrows through the matches
			if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
				stations.pickFirst();
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_DOWN || keyCode == GLFW.GLFW_KEY_UP) {
				return stations.keyPressed(keyCode, scanCode, modifiers);
			}
			return super.keyPressed(keyCode, scanCode, modifiers);
		}
		if (keyCode == GLFW.GLFW_KEY_C) {
			centre();
			return true;
		}
		if (MapClient.openKey().matchesKey(keyCode, scanCode)) {
			close();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	private static final class LayerTab extends ButtonWidget {

		private final BooleanSupplier on;

		private LayerTab(Box box, Text name, BooleanSupplier on, Runnable flip) {
			super(box.x(), box.y(), box.w(), box.h(), name, button -> flip.run(), DEFAULT_NARRATION_SUPPLIER);
			this.on = on;
		}

		/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			final boolean lit = on.getAsBoolean();
			AureliaChrome.smooth(context, getX(), getY(), width, height, AureliaPalette.RADIUS_SMALL, isHovered() ? AureliaPalette.RAISED_HOVER : AureliaPalette.SURFACE);
			if (isFocused() && AureliaUi.keyboardNavigation()) {
				AureliaChrome.focusRing(context, getX(), getY(), width, height);
			}
			AureliaChrome.smooth(context, getX() + 6, getY() + 7, 4, 4, 2, lit ? AureliaPalette.ACCENT : AureliaPalette.TEXT_DISABLED);
			context.drawText(AureliaFont.strong(), getMessage(), getX() + 14, getY() + 5, lit ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, false);
		}
	}
}
