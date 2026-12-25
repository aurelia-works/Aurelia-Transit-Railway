package org.mtr.aurelia.client;

import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.libraries.com.google.gson.JsonObject;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.mtr.aurelia.announce.OnboardWording;
import org.mtr.aurelia.announce.StationName;
import org.mtr.aurelia.config.AureliaSettings;
import org.mtr.aurelia.line.LineStyle;
import org.mtr.aurelia.line.LineStyles;
import org.mtr.aurelia.ride.RideInfo;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.render.PositionAndRotation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Screens inside a train, one above each door: the line's colour, the next stop, the lines to change to there and where
 * the train terminates, laid out in the line's {@link LineStyle}. What a train's screens say is built when its next stop
 * changes, not every frame; where its doors are comes from {@link TrainDoorPlaces}.
 * Only trains near the camera are drawn. Switched by "Train screens" in the panel's Riding page.
 */
public final class TrainScreens {

	/** Trains farther than this from the camera get no screens. */
	private static final double DRAW_DISTANCE = 32;
	/** The bottom of a screen above the car floor, and how far in from the doorway's inner face it hangs. */
	private static final double ABOVE_FLOOR = 2.05;
	private static final double INSET = 0.06;
	/** Size of a screen: {@link #WIDTH} by {@link #HEIGHT} units, each {@link #UNIT} blocks. */
	private static final float WIDTH = 96;
	private static final float HEIGHT = 32;
	private static final float UNIT = 0.9F / WIDTH;
	private static final float PAD = 3;
	private static final float BAND = 2.5F;
	private static final float SMALL_SCALE = 0.62F;
	private static final float MAIN_SCALE = 1.2F;
	private static final int LIGHT = LightmapTextureManager.MAX_LIGHT_COORDINATE;
	private static final Style LED = Style.EMPTY.withFont(new Identifier("aurelia_transit_architecture", "led"));
	private static final Style SANS = Style.EMPTY.withFont(new Identifier("aurelia_transit_architecture", "sans"));
	private static final Style SANS_BOLD = Style.EMPTY.withFont(new Identifier("aurelia_transit_architecture", "sans_bold"));

	private static boolean loaded;
	private static boolean enabled = true;

	private final Map<Long, Content> contents = new HashMap<>();
	private final TrainDoorPlaces doors = new TrainDoorPlaces();
	private final Matrix4f basis = new Matrix4f();
	private final Matrix4f matrix = new Matrix4f();
	private final Matrix4f text = new Matrix4f();

	/** What one train's screens say, and what it was built from. */
	private record Content(String key, int background, int band, int text, int dim, OrderedText top, OrderedText main, float mainSqueeze,
						   OrderedText bottom) {
	}

	private TrainScreens() {
	}

	public static void register() {
		final TrainScreens screens = new TrainScreens();
		WorldRenderEvents.BEFORE_DEBUG_RENDER.register(screens::render);
	}

	public static boolean enabled() {
		load();
		return enabled;
	}

	public static void setEnabled(boolean value) {
		load();
		enabled = value;
		final JsonObject json = new JsonObject();
		json.addProperty("enabled", enabled);
		AureliaSettings.put(AureliaSettings.TRAIN_SCREENS, json);
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		final JsonObject json = AureliaSettings.section(AureliaSettings.TRAIN_SCREENS);
		try {
			if (json.has("enabled")) {
				enabled = json.get("enabled").getAsBoolean();
			}
		} catch (RuntimeException e) {
			AureliaClient.LOGGER.warn("[ATR] Ignoring a bad train_screens setting", e);
		}
	}

	/** The line's chosen style, or the one matching the player's announcement wording. */
	static LineStyle style(String routeName) {
		final LineStyle chosen = LineStyles.client(routeName);
		if (chosen != null) {
			return chosen;
		}
		return Announcer.wording() == OnboardWording.BRITISH ? LineStyle.UK : LineStyle.EU;
	}

	private void render(WorldRenderContext context) {
		if (!enabled() || context.consumers() == null || context.camera() == null || context.matrixStack() == null) {
			contents.clear();
			doors.clear();
			return;
		}
		final TextRenderer textRenderer = AureliaFont.ui();
		final Vec3d camera = context.camera().getPos();
		final long now = System.currentTimeMillis();
		final Matrix4f view = context.matrixStack().peek().getPositionMatrix();
		final VertexConsumerProvider consumers = context.consumers();
		final List<Long> seen = new ArrayList<>();
		for (final VehicleExtension vehicle : MinecraftClientData.getInstance().vehicles) {
			if (vehicle.getTransportMode() != TransportMode.TRAIN) {
				continue;
			}
			final Vector head = vehicle.getHeadPosition();
			if (head == null || Math.abs(head.x - camera.x) > DRAW_DISTANCE * 4 || Math.abs(head.z - camera.z) > DRAW_DISTANCE * 4) {
				continue;
			}
			final ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars;
			try {
				cars = vehicle.getVehicleCarsAndPositions();
			} catch (Exception e) {
				continue;
			}
			if (cars == null || cars.isEmpty()) {
				continue;
			}
			final Content content = content(vehicle, textRenderer);
			if (content == null) {
				continue;
			}
			seen.add(vehicle.getId());
			final double[][] trainDoors = doors.doors(vehicle, cars, now);
			for (int car = 0; car < cars.size() && car < trainDoors.length; car++) {
				final double[] screens = trainDoors[car];
				if (screens.length == 0) {
					continue;
				}
				final PositionAndRotation pose = TrainDoorPlaces.pose(cars.get(car));
				if (pose == null || pose.position.distanceTo(new Vector(camera.x, camera.y, camera.z)) > DRAW_DISTANCE) {
					continue;
				}
				for (int i = 0; i < screens.length; i += TrainDoorPlaces.STRIDE) {
					drawScreen(content, pose, screens[i], screens[i + 2], screens[i + 4], camera, view, consumers, textRenderer);
				}
			}
		}
		contents.keySet().retainAll(seen);
		doors.retain(seen);
		if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
			immediate.draw();
		}
	}

	/** What the train's screens say, rebuilt when its line, style, next stop or the lines to change to there change. */
	private Content content(VehicleExtension vehicle, TextRenderer textRenderer) {
		final String routeName = vehicle.vehicleExtraData.getThisRouteName();
		final String nextStation = vehicle.vehicleExtraData.getNextStationName();
		if (routeName == null || routeName.isEmpty() || nextStation == null || nextStation.isEmpty()) {
			return null;
		}
		final LineStyle style = style(routeName);
		final String key = style.id + '\n' + vehicle.vehicleExtraData.getNextPlatformId() + '\n' + routeName + '\n' + nextStation + '\n'
				+ vehicle.vehicleExtraData.getThisRouteDestination();
		final Content cached = contents.get(vehicle.getId());
		if (cached != null && cached.key().equals(key)) {
			return cached;
		}
		final RideInfo info = MtrBridge.rideInfo(vehicle);
		final Content built = build(key, style, info, textRenderer);
		contents.put(vehicle.getId(), built);
		return built;
	}

	private static Content build(String key, LineStyle style, RideInfo info, TextRenderer textRenderer) {
		final int band = 0xFF000000 | info.routeColor();
		final boolean last = info.laterStops().isEmpty();
		final String prefix = "gui.aurelia.train_screen." + style.id + ".";
		final String top = Text.translatable(prefix + "towards", info.destination()).getString();
		final String main = Text.translatable(prefix + "next", info.nextStop()).getString();
		final String bottom;
		if (last) {
			bottom = Text.translatable(prefix + "terminates").getString();
		} else if (!info.changes().isEmpty()) {
			final List<String> lines = new ArrayList<>();
			for (final RideInfo.Change change : info.changes()) {
				lines.add(StationName.of(change.routeName()).english());
			}
			bottom = Text.translatable(prefix + "change", String.join(", ", lines)).getString();
		} else {
			bottom = "";
		}
		final Style small = style == LineStyle.UK ? LED : SANS;
		final Style big = style == LineStyle.UK ? LED : SANS_BOLD;
		final float mainWidth = textRenderer.getWidth(Text.literal(main).setStyle(big)) * MAIN_SCALE;
		final float squeeze = mainWidth <= WIDTH - 2 * PAD ? 1 : Math.max(0.55F, (WIDTH - 2 * PAD) / mainWidth);
		final OrderedText mainText = fit(textRenderer, main, big, (WIDTH - 2 * PAD) / (MAIN_SCALE * squeeze));
		final OrderedText topText = fit(textRenderer, top, small, (WIDTH - 2 * PAD) / SMALL_SCALE);
		final OrderedText bottomText = fit(textRenderer, bottom, small, (WIDTH - 2 * PAD) / SMALL_SCALE);
		return switch (style) {
			case UK -> new Content(key, 0xFF050505, band, 0xFFFFB000, 0xFFC08400, topText, mainText, squeeze, bottomText);
			case EU -> new Content(key, 0xFF0B1F4A, band, 0xFFFFFFFF, 0xFFFFC917, topText, mainText, squeeze, bottomText);
			case US -> new Content(key, 0xFF101010, band, 0xFFFFFFFF, 0xFFFF8A1F, topText, mainText, squeeze, bottomText);
		};
	}

	/** {@code text} cut to {@code width} font units, with "..." when it does not fit. */
	private static OrderedText fit(TextRenderer textRenderer, String text, Style style, float width) {
		if (textRenderer.getWidth(Text.literal(text).setStyle(style)) <= width) {
			return Text.literal(text).setStyle(style).asOrderedText();
		}
		final String ellipsis = "...";
		final int room = Math.max(0, (int) width - textRenderer.getWidth(Text.literal(ellipsis).setStyle(style)));
		final String cut = textRenderer.getTextHandler().trimToWidth(text, room, style);
		return Text.literal(cut.stripTrailing() + ellipsis).setStyle(style).asOrderedText();
	}

	/** One screen: the car's door at x (signed by side), floor y and z along the car, in the car's coordinates. */
	private void drawScreen(Content content, PositionAndRotation pose, double doorX, double floorY, double doorZ, Vec3d camera, Matrix4f view,
							VertexConsumerProvider consumers, TextRenderer textRenderer) {
		final double side = Math.signum(doorX);
		final double centreY = floorY + ABOVE_FLOOR + HEIGHT * UNIT / 2;
		final Vector centre = TrainDoorPlaces.world(pose, doorX - side * INSET, centreY, doorZ);
		// the screen faces into the car: its normal points from the wall to the car's middle
		final Vector normal = TrainDoorPlaces.direction(pose, -side, 0, 0);
		final Vector up = TrainDoorPlaces.direction(pose, 0, 1, 0);
		// a viewer looking at the screen (along -normal) has this on the right
		final Vector right = TrainDoorPlaces.cross(new Vector(-normal.x, -normal.y, -normal.z), up);
		final double halfWidth = WIDTH * UNIT / 2;
		final double halfHeight = HEIGHT * UNIT / 2;
		final double originX = centre.x - right.x * halfWidth + up.x * halfHeight - camera.x;
		final double originY = centre.y - right.y * halfWidth + up.y * halfHeight - camera.y;
		final double originZ = centre.z - right.z * halfWidth + up.z * halfHeight - camera.z;
		// screen units: x to the viewer's right, y down, z towards the viewer
		basis.set((float) (right.x * UNIT), (float) (right.y * UNIT), (float) (right.z * UNIT), 0,
				(float) (-up.x * UNIT), (float) (-up.y * UNIT), (float) (-up.z * UNIT), 0,
				(float) (normal.x * UNIT), (float) (normal.y * UNIT), (float) (normal.z * UNIT), 0,
				(float) originX, (float) originY, (float) originZ, 1);
		matrix.set(view).mul(basis);

		final VertexConsumer quads = consumers.getBuffer(RenderLayer.getTextBackground());
		rect(quads, matrix, 0, 0, WIDTH, HEIGHT, -0.6F, content.background());
		rect(quads, matrix, 0, 0, WIDTH, BAND, -0.3F, content.band());
		textRenderer.draw(content.top(), 0, 0, content.dim(), false, scaled(PAD, BAND + 2.5F, SMALL_SCALE, 1), consumers,
				TextRenderer.TextLayerType.POLYGON_OFFSET, 0, LIGHT);
		textRenderer.draw(content.main(), 0, 0, content.text(), false, scaled(PAD, BAND + 9.5F, MAIN_SCALE, content.mainSqueeze()), consumers,
				TextRenderer.TextLayerType.POLYGON_OFFSET, 0, LIGHT);
		textRenderer.draw(content.bottom(), 0, 0, content.dim(), false, scaled(PAD, HEIGHT - 7.5F, SMALL_SCALE, 1), consumers,
				TextRenderer.TextLayerType.POLYGON_OFFSET, 0, LIGHT);
	}

	private Matrix4f scaled(float x, float y, float k, float squeeze) {
		return text.set(matrix).translate(x, y, 0).scale(k * squeeze, k, 1);
	}

	private static void rect(VertexConsumer quads, Matrix4f matrix, float x1, float y1, float x2, float y2, float z, int argb) {
		final int a = argb >>> 24;
		final int r = (argb >> 16) & 0xFF;
		final int g = (argb >> 8) & 0xFF;
		final int b = argb & 0xFF;
		quads.vertex(matrix, x1, y1, z).color(r, g, b, a).light(LIGHT).next();
		quads.vertex(matrix, x1, y2, z).color(r, g, b, a).light(LIGHT).next();
		quads.vertex(matrix, x2, y2, z).color(r, g, b, a).light(LIGHT).next();
		quads.vertex(matrix, x2, y1, z).color(r, g, b, a).light(LIGHT).next();
	}
}
