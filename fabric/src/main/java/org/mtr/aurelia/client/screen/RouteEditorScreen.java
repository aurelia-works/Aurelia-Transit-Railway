package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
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

/** A line: its name, colour and how it runs, and the stops it has. Saves like MTR's route screen, when it closes. */
public final class RouteEditorScreen extends AureliaFrame {

	private final Route route;
	private final Screen mtrScreen;
	private final TextFieldWidget name;
	private final TextFieldWidget number;
	private final EditorRows.Colour colour;
	private final boolean circular;
	private boolean hidden;
	private boolean silent;
	private Route.CircularState direction;
	private OptionList options;

	public RouteEditorScreen(Route route, Screen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.edit.route.title"), parent);
		this.route = route;
		this.mtrScreen = mtrScreen;
		name = EditorRows.field(route.getName(), 1024, text -> {
		});
		number = EditorRows.field(route.getRouteNumber(), 256, text -> {
		});
		colour = new EditorRows.Colour(route.getColor(), value -> {
		});
		hidden = route.getHidden();
		direction = route.getCircularState();
		final List<RoutePlatformData> stops = route.getRoutePlatforms();
		final Platform first = stops.isEmpty() ? null : stops.get(0).platform;
		final Platform last = stops.isEmpty() ? null : stops.get(stops.size() - 1).platform;
		circular = first != null && last != null && first.area != null && last.area != null && first.area.getId() == last.area.getId();
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketCheckRouteIdHasDisabledAnnouncements(route.getId(), value -> silent = value));
	}

	@Override
	protected int accent() {
		return 0xFF000000 | colour.value();
	}

	@Override
	protected Text board() {
		return name.getText().isBlank() ? title : Text.literal(MtrBridge.displayName(name.getText()));
	}

	@Override
	protected boolean helpBeside() {
		return true;
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.edit.route.hint");
	}

	@Override
	protected void build() {
		options = addDrawableChild(new OptionList(body, AureliaPalette.LINE_BUILD).set(options()));
	}

	private List<Option> options() {
		final List<Option> rows = new ArrayList<>();
		rows.add(EditorRows.row("gui.aurelia.edit.name", name).help("gui.aurelia.edit.route.name.help"));
		rows.addAll(colour.rows());
		rows.add(Option.heading("gui.aurelia.edit.route.runs"));
		if (route.getTransportMode().hasRouteTypeVariation) {
			rows.add(Option.choice(() -> Text.literal(typeName()), () -> route.setRouteType(route.getRouteType().next()))
					.help("gui.aurelia.edit.route.type.help"));
		}
		rows.add(EditorRows.row("gui.aurelia.edit.route.number", number).help("gui.aurelia.edit.route.number.help"));
		rows.add(Option.toggle("gui.aurelia.edit.route.announce", () -> !silent, () -> silent = !silent).help("gui.aurelia.edit.route.announce.help"));
		rows.add(Option.toggle("gui.aurelia.edit.route.hidden", () -> hidden, () -> hidden = !hidden).help("gui.aurelia.edit.route.hidden.help"));
		if (circular) {
			rows.add(Option.segments("gui.aurelia.edit.route.loop",
					List.of(Text.translatable("gui.aurelia.edit.route.loop.none"), Text.translatable("gui.aurelia.edit.route.loop.clockwise"), Text.translatable("gui.aurelia.edit.route.loop.anticlockwise")),
					() -> direction == Route.CircularState.CLOCKWISE ? 1 : direction == Route.CircularState.ANTICLOCKWISE ? 2 : 0,
					pick -> direction = pick == 1 ? Route.CircularState.CLOCKWISE : pick == 2 ? Route.CircularState.ANTICLOCKWISE : Route.CircularState.NONE)
					.help("gui.aurelia.edit.route.loop.help"));
		}
		stops(rows);
		rows.add(AureliaEditors.mtrsOwn(mtrScreen, this::save));
		return rows;
	}

	private void stops(List<Option> rows) {
		rows.add(Option.heading("gui.aurelia.edit.route.stops"));
		final List<RoutePlatformData> stops = route.getRoutePlatforms();
		if (stops.isEmpty()) {
			rows.add(Option.info(() -> Text.translatable("gui.aurelia.edit.route.no_stops")).colour(AureliaPalette.CAUTION));
			return;
		}
		for (int i = 0; i < stops.size(); i++) {
			final int place = i + 1;
			final Platform platform = stops.get(i).platform;
			final String where = platform == null ? Text.translatable("gui.aurelia.stops.missing_platform").getString()
					: (platform.area == null ? Text.translatable("gui.aurelia.stops.no_station").getString() : MtrBridge.displayName(platform.area.getName()))
					+ "  " + Text.translatable("gui.aurelia.stops.platform", platform.getName()).getString();
			rows.add(Option.info(() -> Text.literal(place + ".  " + where)));
		}
		rows.add(Option.info(() -> Text.translatable("gui.aurelia.edit.route.stops_on_map")).colour(AureliaPalette.TEXT_DIM));
	}

	private String typeName() {
		final RouteType type = route.getRouteType();
		return switch (route.getTransportMode()) {
			case TRAIN -> (type == RouteType.LIGHT_RAIL ? TranslationProvider.GUI_MTR_ROUTE_TYPE_TRAIN_LIGHT_RAIL : type == RouteType.HIGH_SPEED ? TranslationProvider.GUI_MTR_ROUTE_TYPE_TRAIN_HIGH_SPEED : TranslationProvider.GUI_MTR_ROUTE_TYPE_TRAIN_NORMAL).getString();
			case BOAT -> (type == RouteType.LIGHT_RAIL ? TranslationProvider.GUI_MTR_ROUTE_TYPE_BOAT_LIGHT_RAIL : type == RouteType.HIGH_SPEED ? TranslationProvider.GUI_MTR_ROUTE_TYPE_BOAT_HIGH_SPEED : TranslationProvider.GUI_MTR_ROUTE_TYPE_BOAT_NORMAL).getString();
			default -> "";
		};
	}

	private void save() {
		route.setName(name.getText());
		route.setColor(colour.value());
		route.setRouteNumber(number.getText());
		route.setHidden(hidden);
		route.setCircularState(circular ? direction : Route.CircularState.NONE);
		MinecraftClientData.getInstance().setRouteIdHasDisabledAnnouncements(route.getId(), silent);
		MtrBridge.send(request -> request.addRoute(route));
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketSetRouteIdHasDisabledAnnouncements(route.getId(), silent));
	}

	@Override
	public void close() {
		save();
		super.close();
	}
}
