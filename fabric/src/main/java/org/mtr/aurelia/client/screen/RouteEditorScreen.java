package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.route.RouteControlStore;
import org.mtr.aurelia.route.StopOrder;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.core.data.RouteType;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.packet.PacketCheckRouteIdHasDisabledAnnouncements;
import org.mtr.mod.packet.PacketSetRouteIdHasDisabledAnnouncements;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A line: drawn stop by stop in its own colour, where stops can be moved, with its name, colour and the way it runs
 * beside it. Saves like MTR's route screen, when it closes.
 */
public final class RouteEditorScreen extends AureliaFrame {

	private final Route route;
	private final Screen mtrScreen;
	private final TextFieldWidget name;
	private final TextFieldWidget number;
	private final EditorRows.Colour colour;
	private boolean hidden;
	private boolean silent;
	private Route.CircularState direction;
	private OptionList options;
	private LineDiagram diagram;
	private StopOrder order;
	private Text said = Text.empty();

	public RouteEditorScreen(Route route, Screen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.edit.route.title"), parent);
		this.route = route;
		this.mtrScreen = mtrScreen;
		name = EditorRows.field(route.getName(), 1024, text -> {
		});
		number = EditorRows.field(route.getRouteNumber(), 256, text -> {
		});
		colour = new EditorRows.Colour(route.getColor(), value -> diagram.setColour(value));
		hidden = route.getHidden();
		direction = route.getCircularState();
		order = new StopOrder(route.getRoutePlatforms().size());
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketCheckRouteIdHasDisabledAnnouncements(route.getId(), value -> silent = value));
	}

	@Override
	protected int accent() {
		return 0xFF000000 | colour.value();
	}

	@Override
	protected Text board() {
		return name.getText().isBlank() ? Text.translatable("gui.aurelia.edit.route.new") : Text.literal(MtrBridge.displayName(name.getText()));
	}

	@Override
	protected Text hint() {
		if (!said.getString().isEmpty()) {
			return said;
		}
		return Text.translatable(route.getRoutePlatforms().isEmpty() ? "gui.aurelia.edit.route.no_stops" : order.isChanged() ? "gui.aurelia.edit.route.moved" : canMove() ? "gui.aurelia.edit.route.move" : "gui.aurelia.edit.route.hint");
	}

	/** Whether the line ends in the station it starts from. */
	private boolean circular() {
		final List<RoutePlatformData> stops = route.getRoutePlatforms();
		if (stops.isEmpty() || order.size() != stops.size()) {
			return false;
		}
		final Platform first = stops.get(order.originalIndexAt(0)).platform;
		final Platform last = stops.get(order.originalIndexAt(stops.size() - 1)).platform;
		return first != null && last != null && first.area != null && last.area != null && first.area.getId() == last.area.getId();
	}

	private boolean canMove() {
		return MtrBridge.canEdit() && order.size() > 1;
	}

	@Override
	protected void build() {
		// the line is the subject: it gets half the page, and all of its height
		final int w = Math.max(116, body.w() * 48 / 100);
		diagram = addDrawableChild(new LineDiagram(body.x(), body.y(), w, body.h()));
		diagram.active = canMove();
		draw();
		options = addDrawableChild(new OptionList(body.afterLeft(w + 6), AureliaPalette.LINE_BUILD).set(options()));
	}

	private void draw() {
		diagram.setOrder(order, colour.value(), circular(), index -> LineDiagram.stop(route, index), () -> said = Text.empty());
	}

	private List<Option> options() {
		final List<Option> rows = new ArrayList<>();
		rows.add(EditorRows.row("gui.aurelia.edit.name", name).help("gui.aurelia.edit.route.name.help"));
		rows.addAll(colour.rows(() -> options.set(options())));
		rows.add(Option.heading("gui.aurelia.edit.route.runs"));
		if (route.getTransportMode().hasRouteTypeVariation) {
			rows.add(Option.choice(() -> Text.literal(typeName()), () -> route.setRouteType(route.getRouteType().next()))
					.help("gui.aurelia.edit.route.type.help"));
		}
		rows.add(EditorRows.row("gui.aurelia.edit.route.number", number).help("gui.aurelia.edit.route.number.help"));
		rows.add(Option.toggle("gui.aurelia.edit.route.announce", () -> !silent, () -> silent = !silent).help("gui.aurelia.edit.route.announce.help"));
		rows.add(Option.toggle("gui.aurelia.edit.route.hidden", () -> hidden, () -> hidden = !hidden).help("gui.aurelia.edit.route.hidden.help"));
		if (circular()) {
			rows.add(Option.segments("gui.aurelia.edit.route.loop",
					List.of(Text.translatable("gui.aurelia.edit.route.loop.none"), Text.translatable("gui.aurelia.edit.route.loop.clockwise"), Text.translatable("gui.aurelia.edit.route.loop.anticlockwise")),
					() -> direction == Route.CircularState.CLOCKWISE ? 1 : direction == Route.CircularState.ANTICLOCKWISE ? 2 : 0,
					pick -> direction = pick == 1 ? Route.CircularState.CLOCKWISE : pick == 2 ? Route.CircularState.ANTICLOCKWISE : Route.CircularState.NONE)
					.help("gui.aurelia.edit.route.loop.help"));
		}
		if (!route.getRoutePlatforms().isEmpty()) {
			rows.add(Option.heading("gui.aurelia.edit.route.stops"));
			rows.add(Option.action("gui.aurelia.stops.reverse", () -> {
				order.reverse();
				said = Text.empty();
			}).help("gui.aurelia.edit.route.reverse.help").enabled(this::canMove).tile());
			rows.add(Option.action("gui.aurelia.stops.revert", () -> order.reset()).enabled(() -> order.isChanged()).tile());
			rows.add(Option.action("gui.aurelia.stops.regenerate", () -> {
				save();
				said = Text.translatable("gui.aurelia.stops.regenerating", MtrBridge.regenerateDepots(route));
			}).help(() -> Text.translatable(route.depots.isEmpty() ? "gui.aurelia.edit.route.no_depot" : "gui.aurelia.stops.regenerate.tooltip")).enabled(() -> MtrBridge.canEdit() && !route.depots.isEmpty()));
			rows.add(Option.info(() -> Text.translatable("gui.aurelia.edit.route.stops_on_map")).colour(AureliaPalette.TEXT_DIM));
		}
		rows.add(AureliaEditors.mtrsOwn(mtrScreen, this::save));
		return rows;
	}

	private String typeName() {
		final RouteType type = route.getRouteType();
		return switch (route.getTransportMode()) {
			case TRAIN -> (type == RouteType.LIGHT_RAIL ? TranslationProvider.GUI_MTR_ROUTE_TYPE_TRAIN_LIGHT_RAIL : type == RouteType.HIGH_SPEED ? TranslationProvider.GUI_MTR_ROUTE_TYPE_TRAIN_HIGH_SPEED : TranslationProvider.GUI_MTR_ROUTE_TYPE_TRAIN_NORMAL).getString();
			case BOAT -> (type == RouteType.LIGHT_RAIL ? TranslationProvider.GUI_MTR_ROUTE_TYPE_BOAT_LIGHT_RAIL : type == RouteType.HIGH_SPEED ? TranslationProvider.GUI_MTR_ROUTE_TYPE_BOAT_HIGH_SPEED : TranslationProvider.GUI_MTR_ROUTE_TYPE_BOAT_NORMAL).getString();
			default -> "";
		};
	}

	/** Puts the stops in the order of the diagram, unless the line was changed elsewhere in the meantime. */
	private void saveStops() {
		final List<RoutePlatformData> live = route.getRoutePlatforms();
		if (order.isChanged() && order.size() == live.size()) {
			final List<RoutePlatformData> reordered = order.apply(live);
			live.clear();
			live.addAll(reordered);
			RouteControlStore.invalidateRoute(route.getId());
		}
		order = new StopOrder(live.size());
		draw();
	}

	private void save() {
		saveStops();
		route.setName(name.getText());
		route.setColor(colour.value());
		route.setRouteNumber(number.getText());
		route.setHidden(hidden);
		route.setCircularState(circular() ? direction : Route.CircularState.NONE);
		MinecraftClientData.getInstance().setRouteIdHasDisabledAnnouncements(route.getId(), silent);
		MtrBridge.send(request -> request.addRoute(route));
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketSetRouteIdHasDisabledAnnouncements(route.getId(), silent));
	}

	/** Shift with up or down moves the stop last pressed, as in the stops tool. */
	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (getFocused() == diagram && diagram.active && (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) && Screen.hasShiftDown()) {
			diagram.moveSelected(keyCode == GLFW.GLFW_KEY_UP ? -1 : 1);
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public void close() {
		save();
		super.close();
	}
}
