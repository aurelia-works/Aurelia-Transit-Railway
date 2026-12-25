package org.mtr.aurelia.client.map;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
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
 * home, add a landmark or remove a pin. Laid out like the dashboard: the stations seen so far in a searchable list down the
 * left, where a pick moves the map there, and the map in all the rest of the window with its switches (the same as the
 * panel's Map tab) at the top, its buttons at the right and the place under the cursor in the corner. The world keeps running behind it.
 */
public final class WorldMapScreen extends CompatScreen {

	private static final int MARGIN = 4;
	private static final int PLATE = 0xC00A0D13;
	private static final int FIELD = 14;
	private static double lastScale = 1;
	private static String lastFilter = "";

	private final MapCamera camera;
	private final PinMenu pinMenu = new PinMenu();
	private PickList<Long> stations;
	private TextFieldWidget filter;
	@Nullable
	private SeenNetwork network;
	private int version;
	private int panel;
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
		panel = Dashboard41.panel(width);
		int x = panel + MARGIN;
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

		filter = addDrawableChild(new TextFieldWidget(textRenderer, 2, 3, panel - 5, FIELD, Text.translatable("gui.aurelia.map.find_station")));
		filter.setMaxLength(64);
		filter.setText(lastFilter);
		final Long picked = stations == null ? null : stations.picked();
		stations = addDrawableChild(new PickList<Long>(new Box(0, FIELD + 6, panel - 1, height - FIELD - 6), AureliaPalette.LINE_WORLD, this::goTo).whenEmpty(Text.translatable("gui.aurelia.map.stations_none")));
		stations.search(lastFilter);
		network = null;
		readStations(picked);
		filter.setChangedListener(text -> {
			lastFilter = text;
			stations.search(text);
		});
		final int room = width - panel - 130;
		hint = Text.translatable("gui.aurelia.map.hint");
		if (textRenderer.getWidth(hint) > room) {
			hint = Text.translatable("gui.aurelia.map.hint.short");
		}
		if (textRenderer.getWidth(hint) > room) {
			hint = Text.empty();
		}
	}

	/** A switch as a small tab: underlined while its layer shows. Returns where the next one goes. */
	private int layer(int x, String key, String longKey, BooleanSupplier on, Runnable flip) {
		final Text name = Text.translatable(key);
		final int w = textRenderer.getWidth(name) + 8;
		final LayerTab tab = addDrawableChild(new LayerTab(new Box(x, MARGIN, w, 16), name, on, flip));
		tab.setTooltip(Tooltip.of(Text.translatable(longKey, ScreenTexts.onOrOff(on.getAsBoolean()))));
		return x + w + 2;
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
			camera.center((area.minX() + area.maxX() + 1) / 2.0, (area.minZ() + area.maxZ() + 1) / 2.0);
		}
	}

	private void centre() {
		if (client != null && client.player != null) {
			camera.center(client.player.getX(), client.player.getZ());
		}
	}

	private void whole() {
		final double[] box = MapView.network();
		if (box != null) {
			camera.center((box[0] + box[2]) / 2, (box[1] + box[3]) / 2);
			zoom(Math.min(1, Math.min((mapWidth() - 90) / Math.max(1, box[2] - box[0]), (height - 60) / Math.max(1, box[3] - box[1]))) / camera.scale());
		}
	}

	private void zoom(double factor) {
		camera.zoomAt(factor, panel + mapWidth() / 2.0, height / 2.0, panel, 0, mapWidth(), height);
		lastScale = camera.scale();
	}

	private int mapWidth() {
		return width - panel;
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		// claims this frame's background, so super.render on 1.20.4 does not dim the map
		ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		readStations(stations.picked());
		MapView.draw(context, panel, 0, mapWidth(), height, camera, stations.picked() == null ? 0 : stations.picked(), mouseX, mouseY);
		ServerTiles.askInView(mapWidth(), height, camera.centerX(), camera.centerZ(), camera.scale());
		context.fill(0, 0, panel, height, AureliaPalette.SURFACE);
		context.fill(panel - 1, 0, panel, height, AureliaPalette.LINE);
		super.render(context, mouseX, mouseY, delta);
		final int worldX = (int) Math.floor(camera.worldX(mouseX, panel, mapWidth()));
		final int worldZ = (int) Math.floor(camera.worldZ(mouseY, 0, height));
		if (worldX != cursorX || worldZ != cursorZ) {
			cursorX = worldX;
			cursorZ = worldZ;
			cursor = Text.translatable("gui.aurelia.map.cursor", worldX, worldZ);
		}
		if (mouseX >= panel) {
			plate(context, cursor, panel + MARGIN, AureliaPalette.TEXT);
		} else if (!hint.getString().isEmpty()) {
			plate(context, hint, panel + MARGIN, AureliaPalette.TEXT_DIM);
		}
		pinMenu.render(context, mouseX, mouseY, width, height);
	}

	private void plate(DrawContext context, Text text, int x, int colour) {
		context.fill(x, height - 16, x + textRenderer.getWidth(text) + 8, height - 4, PLATE);
		context.drawText(textRenderer, text, x + 4, height - 14, colour, false);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (pinMenu.click(mouseX, mouseY)) {
			return true;
		}
		if (super.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		if (mouseX < panel || hoveredElement(mouseX, mouseY).isPresent()) {
			return false;
		}
		setFocused(null);
		if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
			final int worldX = (int) Math.floor(camera.worldX(mouseX, panel, mapWidth()));
			final int worldZ = (int) Math.floor(camera.worldZ(mouseY, 0, height));
			pinMenu.open((int) mouseX, (int) mouseY, worldX, worldZ, MapPinLayer.hit(mouseX, mouseY, panel, 0, mapWidth(), height, camera.centerX(), camera.centerZ(), camera.scale()));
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
		if (mouseX < panel) {
			return stations.mouseScrolled(mouseX, mouseY, amount);
		}
		camera.zoomAt(amount > 0 ? 1.25 : 0.8, mouseX, mouseY, panel, 0, mapWidth(), height);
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
			AureliaChrome.button(context, getX(), getY(), width, height, isHovered(), true, isFocused() && AureliaUi.keyboardNavigation());
			if (on.getAsBoolean()) {
				context.fill(getX() + 1, getY() + height - 3, getX() + width - 1, getY() + height - 1, AureliaPalette.LINE_WORLD);
			}
			context.drawCenteredTextWithShadow(MinecraftClient.getInstance().textRenderer, getMessage(), getX() + width / 2, getY() + 4, on.getAsBoolean() ? AureliaPalette.TEXT : AureliaPalette.TEXT_DISABLED);
		}
	}
}
