package org.mtr.aurelia.track.client;

import org.mtr.aurelia.client.ui.AureliaFont;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.RegistryKey;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.AureliaClient;
import org.mtr.aurelia.config.AureliaSettings;
import org.mtr.aurelia.track.BrushTools;
import org.mtr.aurelia.track.RailJson;
import org.mtr.aurelia.track.TrackRotatorItem;
import org.mtr.aurelia.track.TrackSettings;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.doubles.DoubleDoubleImmutablePair;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.item.ItemBrush;

import javax.annotation.Nullable;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The brush's extra modes, on the client. The "Brush mode" key (no key until the player sets one in Controls) cycles the
 * mode while holding the brush, shown on the action bar:
 * <ul>
 * <li>MTR's own: the brush as it always was (right-click a node for the rail shape screen, sneak + right-click for the
 * last styles). This is the mode a new game starts in.</li>
 * <li>Copy and paste: sneak + right-click a track to copy its settings ({@link TrackSettings}), right-click another to
 * paste them all.</li>
 * <li>Paint a stretch: sneak + right-click copies as above; right-click a node, then another, and the shortest stretch
 * of track between them is painted, up to {@value BrushTools#MAX_STRETCH_RAILS} rails.</li>
 * </ul>
 * Ctrl+Z while holding the brush or the track rotator undoes the last change either made ({@code TrackUndo}). While
 * holding the brush, the track under the crosshair's speed limit, one-way, length, curve radius and gradient show next to
 * the crosshair; the panel's "Track info on the brush" switch turns that off.
 */
public final class BrushToolsClient {

	public enum Mode {STOCK, COPY_PASTE, STRETCH}

	private static final String HOVER_INFO = "hover_info";
	private static final String RAIL_ADVICE = "rail_advice";
	private static final int HOVER_REFRESH_TICKS = 2;
	private static final int LINE_HEIGHT = 10;
	private static final DecimalFormat ONE_DECIMAL = new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(Locale.ROOT));

	private static Mode mode = Mode.STOCK;
	@Nullable
	private static JsonObject clipboard;
	@Nullable
	private static BlockPos stretchStart;
	@Nullable
	private static RegistryKey<World> stretchWorld;
	private static boolean undoWasDown;
	private static boolean loaded;
	private static boolean hoverInfo = true;
	private static boolean railAdvice = true;
	private static List<Text> hoverLines = Collections.emptyList();
	private static int ticks;
	private static KeyBinding modeKey;

	private BrushToolsClient() {
	}

	public static void register() {
		modeKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.aurelia.brush_mode", InputUtil.UNKNOWN_KEY.getCode(), "key.categories.mtr"));
		ClientTickEvents.START_CLIENT_TICK.register(BrushToolsClient::startTick);
		ClientTickEvents.END_CLIENT_TICK.register(BrushToolsClient::endTick);
		UseBlockCallback.EVENT.register(BrushToolsClient::useBlock);
		HudRenderCallback.EVENT.register((context, tickDelta) -> renderHover(context));
	}

	public static boolean hoverInfo() {
		load();
		return hoverInfo;
	}

	public static void toggleHoverInfo() {
		load();
		hoverInfo = !hoverInfo;
		save(HOVER_INFO, hoverInfo);
		if (!hoverInfo) {
			hoverLines = Collections.emptyList();
		}
	}

	/** Whether the rail connector's preview says why no rail fits ({@link org.mtr.aurelia.client.RailAdviceClient}). */
	public static boolean railAdvice() {
		load();
		return railAdvice;
	}

	public static void toggleRailAdvice() {
		load();
		railAdvice = !railAdvice;
		save(RAIL_ADVICE, railAdvice);
	}

	private static void save(String key, boolean value) {
		final JsonObject json = AureliaSettings.section(AureliaSettings.TRACK_TOOLS);
		json.addProperty(key, value);
		AureliaSettings.put(AureliaSettings.TRACK_TOOLS, json);
	}

	private static void startTick(MinecraftClient client) {
		final PlayerEntity player = client.player;
		if (player == null || client.currentScreen != null) {
			undoWasDown = false;
			return;
		}
		final boolean brush = holdsBrush(player);
		while (modeKey.wasPressed()) {
			if (brush) {
				cycle(client, player);
			}
		}

		final long window = client.getWindow().getHandle();
		final boolean control = InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_LEFT_CONTROL) || InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_RIGHT_CONTROL)
				|| InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_LEFT_SUPER) || InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_RIGHT_SUPER);
		final boolean undoDown = control && InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_Z) && (brush || holdsRotator(player));
		if (undoDown && !undoWasDown) {
			ClientPlayNetworking.send(BrushTools.UNDO, PacketByteBufs.create());
		}
		undoWasDown = undoDown;
	}

	private static void endTick(MinecraftClient client) {
		if (++ticks < HOVER_REFRESH_TICKS) {
			return;
		}
		ticks = 0;
		final PlayerEntity player = client.player;
		if (player == null || client.currentScreen != null || !hoverInfo() || !holdsBrush(player)) {
			hoverLines = Collections.emptyList();
			return;
		}
		hoverLines = describeFacingRail();
	}

	private static void cycle(MinecraftClient client, PlayerEntity player) {
		mode = Mode.values()[(mode.ordinal() + 1) % Mode.values().length];
		stretchStart = null;
		player.sendMessage(Text.translatable("message.aurelia_transit_architecture.brush.mode." + mode.name().toLowerCase(Locale.ROOT), modeKey.getBoundKeyLocalizedText()).formatted(Formatting.AQUA), true);
	}

	/** Clicks on a node with the brush in one of the extra modes; MTR's own mode is left to MTR. */
	private static ActionResult useBlock(PlayerEntity player, World world, Hand hand, BlockHitResult hit) {
		if (!world.isClient() || mode == Mode.STOCK || hand != Hand.MAIN_HAND || !holdsBrush(player) || !(world.getBlockState(hit.getBlockPos()).getBlock() instanceof BlockNode)) {
			return ActionResult.PASS;
		}

		if (player.isSneaking()) {
			final ObjectObjectImmutablePair<Rail, org.mtr.mapping.holder.BlockPos> facing = MinecraftClientData.getInstance().getFacingRailAndBlockPos(false);
			if (facing == null) {
				tell(player, Text.translatable("message.aurelia_transit_architecture.brush.refused.no_rail").formatted(Formatting.RED));
			} else {
				clipboard = TrackSettings.copy(RailJson.write(facing.left()), position(facing.right().data));
				tell(player, Text.translatable("message.aurelia_transit_architecture.brush.copied", describe(clipboard)).formatted(Formatting.GREEN));
			}
		} else if (clipboard == null) {
			tell(player, Text.translatable("message.aurelia_transit_architecture.brush.nothing_copied").formatted(Formatting.RED));
		} else if (mode == Mode.COPY_PASTE) {
			final ObjectObjectImmutablePair<Rail, org.mtr.mapping.holder.BlockPos> facing = MinecraftClientData.getInstance().getFacingRailAndBlockPos(false);
			if (facing == null) {
				tell(player, Text.translatable("message.aurelia_transit_architecture.brush.refused.no_rail").formatted(Formatting.RED));
			} else {
				final BlockPos node = facing.right().data;
				send(BrushTools.PASTE, node, otherEnd(RailJson.write(facing.left()), node), clipboard);
			}
		} else {
			final BlockPos node = hit.getBlockPos().toImmutable();
			if (stretchStart == null || stretchWorld != world.getRegistryKey()) {
				stretchStart = node;
				stretchWorld = world.getRegistryKey();
				tell(player, Text.translatable("message.aurelia_transit_architecture.brush.stretch_start").formatted(Formatting.AQUA));
			} else if (stretchStart.equals(node)) {
				stretchStart = null;
				tell(player, Text.translatable("message.aurelia_transit_architecture.brush.stretch_cancelled").formatted(Formatting.GRAY));
			} else {
				send(BrushTools.STRETCH, stretchStart, node, clipboard);
				stretchStart = null;
			}
		}
		player.swingHand(hand);
		// FAIL: the click is ours, so neither MTR's rail shape screen nor its last-styles paste runs as well
		return ActionResult.FAIL;
	}

	private static void send(Identifier id, BlockPos first, BlockPos second, JsonObject settings) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeLong(first.asLong());
		buf.writeLong(second.asLong());
		buf.writeString(settings.toString());
		ClientPlayNetworking.send(id, buf);
	}

	/** The lines next to the crosshair for the track the brush points at, read as the player looks along it. */
	private static List<Text> describeFacingRail() {
		final ObjectObjectImmutablePair<Rail, org.mtr.mapping.holder.BlockPos> facing = MinecraftClientData.getInstance().getFacingRailAndBlockPos(true);
		final List<Text> lines = new ArrayList<>();
		if (mode != Mode.STOCK) {
			lines.add(Text.translatable("gui.aurelia_transit_architecture.brush.mode." + mode.name().toLowerCase(Locale.ROOT)).formatted(Formatting.AQUA));
		}
		if (facing == null) {
			return lines;
		}
		final Rail rail = facing.left();
		final BlockPos node = facing.right().data;
		final JsonObject json = RailJson.write(rail);
		final JsonObject settings = TrackSettings.copy(json, position(node));
		final long ahead = TrackSettings.speedForward(settings);
		final long back = TrackSettings.speedBackward(settings);

		if (TrackSettings.hasSpeeds(settings)) {
			if (ahead == back) {
				lines.add(Text.translatable("gui.aurelia_transit_architecture.brush.speed", ahead));
			} else {
				lines.add(Text.translatable("gui.aurelia_transit_architecture.brush.speed_each_way", ahead, back));
			}
			if (ahead <= 0 || back <= 0) {
				lines.add(Text.translatable(back <= 0 ? "gui.aurelia_transit_architecture.brush.one_way_ahead" : "gui.aurelia_transit_architecture.brush.one_way_back").formatted(Formatting.YELLOW));
			}
		}

		final double length = rail.railMath.getLength();
		lines.add(Text.translatable("gui.aurelia_transit_architecture.brush.length", ONE_DECIMAL.format(length)));
		final DoubleDoubleImmutablePair radii = rail.railMath.getHorizontalRadii();
		final double radius = smallestRadius(radii.leftDouble(), radii.rightDouble());
		lines.add(radius <= 0 ? Text.translatable("gui.aurelia_transit_architecture.brush.straight") : Text.translatable("gui.aurelia_transit_architecture.brush.radius", ONE_DECIMAL.format(radius)));

		final BlockPos far = otherEnd(json, node);
		final double rise = far.getY() - node.getY();
		final double run = Math.sqrt(Math.max(length * length - rise * rise, 0));
		if (run > 0) {
			lines.add(Text.translatable("gui.aurelia_transit_architecture.brush.gradient", ONE_DECIMAL.format(rise / run * 100)));
		}
		return lines;
	}

	private static void renderHover(DrawContext context) {
		final List<Text> lines = hoverLines;
		final MinecraftClient client = MinecraftClient.getInstance();
		if (lines.isEmpty() || client.options.hudHidden || client.currentScreen != null) {
			return;
		}
		final int x = context.getScaledWindowWidth() / 2 + 12;
		int y = context.getScaledWindowHeight() / 2 - lines.size() * LINE_HEIGHT / 2;
		for (final Text line : lines) {
			context.drawTextWithShadow(AureliaFont.ui(), line, x, y, 0xFFFFFF);
			y += LINE_HEIGHT;
		}
	}

	/** The copied settings in a few words, for the action bar. */
	private static Text describe(JsonObject settings) {
		final MutableText text = Text.empty();
		if (TrackSettings.hasSpeeds(settings)) {
			final long ahead = TrackSettings.speedForward(settings);
			final long back = TrackSettings.speedBackward(settings);
			if (ahead > 0 && back > 0) {
				text.append(ahead == back ? Text.translatable("message.aurelia_transit_architecture.brush.copied_speed", ahead) : Text.translatable("message.aurelia_transit_architecture.brush.copied_speed_each_way", ahead, back));
			} else {
				text.append(Text.translatable("message.aurelia_transit_architecture.brush.copied_one_way", Math.max(ahead, back)));
			}
		} else {
			text.append(Text.translatable("message.aurelia_transit_architecture.brush.copied_looks_only"));
		}
		text.append(", ").append(Text.translatable("message.aurelia_transit_architecture.brush.copied_styles", TrackSettings.styleCount(settings)));
		return text;
	}

	private static double smallestRadius(double first, double second) {
		if (first <= 0) {
			return Math.max(second, 0);
		}
		return second <= 0 ? first : Math.min(first, second);
	}

	private static BlockPos otherEnd(JsonObject rail, BlockPos node) {
		final Position position1 = RailJson.position(rail, RailJson.POSITION_1);
		final Position other = position1.equals(position(node)) ? RailJson.position(rail, RailJson.POSITION_2) : position1;
		return new BlockPos((int) other.getX(), (int) other.getY(), (int) other.getZ());
	}

	private static Position position(BlockPos pos) {
		return new Position(pos.getX(), pos.getY(), pos.getZ());
	}

	private static boolean holdsBrush(PlayerEntity player) {
		return player.getMainHandStack().getItem() instanceof ItemBrush || player.getOffHandStack().getItem() instanceof ItemBrush;
	}

	private static boolean holdsRotator(PlayerEntity player) {
		return player.getMainHandStack().getItem() instanceof TrackRotatorItem || player.getOffHandStack().getItem() instanceof TrackRotatorItem;
	}

	private static void tell(PlayerEntity player, Text text) {
		player.sendMessage(text, true);
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		final JsonObject json = AureliaSettings.section(AureliaSettings.TRACK_TOOLS);
		try {
			if (json.has(HOVER_INFO)) {
				hoverInfo = json.get(HOVER_INFO).getAsBoolean();
			}
			if (json.has(RAIL_ADVICE)) {
				railAdvice = json.get(RAIL_ADVICE).getAsBoolean();
			}
		} catch (RuntimeException e) {
			AureliaClient.LOGGER.warn("[ATR] Ignoring a bad track_tools setting", e);
		}
	}
}
