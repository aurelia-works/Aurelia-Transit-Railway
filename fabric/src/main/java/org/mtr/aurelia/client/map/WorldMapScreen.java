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
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUi;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.dashboard.DashboardLayout;
import org.mtr.aurelia.map.MapCamera;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The full-screen map: drag to move, scroll to zoom about the cursor, C to come back to the player, right-click to set
 * home, add a landmark or remove a pin. Laid out like the dashboard: the stations seen so far in a searchable list down the
 * left, where a pick moves the map there, and the map beside it with its switches (the same as the panel's Map tab) at the
 * top, and a bar at the bottom with the cursor's coordinates, the zoom and the way back to the player. The world keeps running behind it.
 */
public final class WorldMapScreen extends CompatScreen {

	private static final int MARGIN = 4;
	private static final int BUTTON = 18;
	/** The bar at the bottom with the coordinates, the hint and the zoom. */
	private static final int BAR = BUTTON + 4;
	private static final int PANEL = DashboardLayout.PANEL_WIDTH;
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
	private boolean dragging;
	private int cursorX = Integer.MIN_VALUE;
	private int cursorZ = Integer.MIN_VALUE;
	private Text cursor = Text.empty();
	/** How to use the map, as far as the bottom bar has room for it. */
	private Text hint = Text.empty();

	public WorldMapScreen() {
		super(Text.translatable("gui.aurelia.map.title"));
		final var player = MinecraftClient.getInstance().player;
		camera = new MapCamera(player == null ? 0 : player.getX(), player == null ? 0 : player.getZ(), lastScale);
	}

	@Override
	protected void init() {
		int x = PANEL + MARGIN;
		x = layer(x, "gui.aurelia.map.layer.rails", "gui.aurelia.map.rails", MapSettings::rails, MapSettings::toggleRails);
		x = layer(x, "gui.aurelia.map.layer.stations", "gui.aurelia.map.stations", MapSettings::stations, MapSettings::toggleStations);
		x = layer(x, "gui.aurelia.map.layer.trains", "gui.aurelia.map.trains", MapSettings::trains, MapSettings::toggleTrains);
		layer(x, "gui.aurelia.map.layer.busy", "gui.aurelia.map.busy", MapSettings::busy, MapSettings::toggleBusy);

		final int bottom = height - 1 - BUTTON;
		final Text centre = Text.translatable("gui.aurelia.map.centre");
		final int centreX = width - MARGIN - textRenderer.getWidth(centre) - 12;
		addDrawableChild(new AureliaButton(new Box(centreX, bottom, width - MARGIN - centreX, BUTTON), centre, false, this::centre));
		addDrawableChild(new AureliaButton(new Box(centreX - 2 - BUTTON, bottom, BUTTON, BUTTON), Text.literal("+"), false, () -> zoom(1.25)));
		addDrawableChild(new AureliaButton(new Box(centreX - 4 - BUTTON * 2, bottom, BUTTON, BUTTON), Text.literal("-"), false, () -> zoom(0.8)));

		filter = addDrawableChild(new TextFieldWidget(textRenderer, 2, 3, PANEL - 5, FIELD, Text.translatable("gui.aurelia.map.find_station")));
		filter.setMaxLength(64);
		filter.setText(lastFilter);
		final Long picked = stations == null ? null : stations.picked();
		stations = addDrawableChild(new PickList<Long>(new Box(0, FIELD + 6, PANEL - 1, height - FIELD - 6), AureliaPalette.LINE_WORLD, this::goTo).whenEmpty(Text.translatable("gui.aurelia.map.stations_none")));
		stations.search(lastFilter);
		network = null;
		readStations(picked);
		filter.setChangedListener(text -> {
			lastFilter = text;
			stations.search(text);
		});
		final int room = centreX - 4 - BUTTON * 2 - PANEL - 100;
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
		final LayerTab tab = addDrawableChild(new LayerTab(new Box(x, MARGIN, w, BUTTON - 2), name, on, flip));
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
			now.stationsById().forEach((id, area) -> rows.add(new PickList.Row<>(id, Text.literal(MtrBridge.displayName(area.name())),
					Text.translatable("gui.aurelia.map.cursor", (area.minX() + area.maxX()) / 2, (area.minZ() + area.maxZ()) / 2), 0xFF000000 | area.color(), PickList.State.NONE)));
		}
		rows.sort(Comparator.comparing(row -> row.title().getString(), String.CASE_INSENSITIVE_ORDER));
		stations.set(rows, picked);
		filter.setPlaceholder(Text.translatable("gui.aurelia.network.search.stations", rows.size()).styled(style -> style.withColor(AureliaPalette.TEXT_DIM & 0xFFFFFF)));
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

	private void zoom(double factor) {
		camera.zoomAt(factor, PANEL + mapWidth() / 2.0, height / 2.0, PANEL, 0, mapWidth(), height);
		lastScale = camera.scale();
	}

	private int mapWidth() {
		return width - PANEL;
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		// claims this frame's background, so super.render on 1.20.4 does not dim the map
		ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		readStations(stations.picked());
		MapView.draw(context, PANEL, 0, mapWidth(), height, camera);
		ServerTiles.askInView(mapWidth(), height, camera.centerX(), camera.centerZ(), camera.scale());
		context.fill(0, 0, PANEL, height, AureliaPalette.SURFACE);
		context.fill(PANEL - 1, 0, PANEL, height, AureliaPalette.LINE);
		context.fill(PANEL, height - BAR, width, height, AureliaPalette.SURFACE);
		context.fill(PANEL, height - BAR, width, height - BAR + 1, AureliaPalette.LINE);
		super.render(context, mouseX, mouseY, delta);
		final int worldX = (int) Math.floor(camera.worldX(mouseX, PANEL, mapWidth()));
		final int worldZ = (int) Math.floor(camera.worldZ(mouseY, 0, height));
		if (worldX != cursorX || worldZ != cursorZ) {
			cursorX = worldX;
			cursorZ = worldZ;
			cursor = Text.translatable("gui.aurelia.map.cursor", worldX, worldZ);
		}
		context.drawText(textRenderer, cursor, PANEL + MARGIN + 2, height - BAR + 7, AureliaPalette.TEXT, false);
		context.drawText(textRenderer, hint, PANEL + 96, height - BAR + 7, AureliaPalette.TEXT_DIM, false);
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
		if (mouseX < PANEL || mouseY >= height - BAR || hoveredElement(mouseX, mouseY).isPresent()) {
			return false;
		}
		setFocused(null);
		if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
			final int worldX = (int) Math.floor(camera.worldX(mouseX, PANEL, mapWidth()));
			final int worldZ = (int) Math.floor(camera.worldZ(mouseY, 0, height));
			pinMenu.open((int) mouseX, (int) mouseY, worldX, worldZ, MapPinLayer.hit(mouseX, mouseY, PANEL, 0, mapWidth(), height, camera.centerX(), camera.centerZ(), camera.scale()));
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
		if (mouseX < PANEL) {
			return stations.mouseScrolled(mouseX, mouseY, amount);
		}
		camera.zoomAt(amount > 0 ? 1.25 : 0.8, mouseX, mouseY, PANEL, 0, mapWidth(), height);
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
