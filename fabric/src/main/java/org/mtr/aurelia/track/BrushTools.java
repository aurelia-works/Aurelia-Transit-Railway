package org.mtr.aurelia.track;

import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.com.google.gson.JsonParser;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.item.ItemBrush;
import org.mtr.mod.packet.NetworkEdits;
import org.mtr.mod.packet.PacketUpdateData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The server side of the brush's extra modes: paste copied track settings on one rail, paint them along a stretch, and
 * undo the last brush or track rotator change ({@link TrackUndo}). The client picks the rail and sends its two ends with
 * the settings; the server finds the rail in the core, checks the player still holds the tool and is near the node they
 * clicked, and sends the changed rails to the core as MTR's own connector does. No more checks than MTR's brush has.
 */
public final class BrushTools {

	public static final Identifier PASTE = new Identifier("mtr", "atr_brush_paste");
	public static final Identifier STRETCH = new Identifier("mtr", "atr_brush_stretch");
	public static final Identifier UNDO = new Identifier("mtr", "atr_track_undo");
	/** The longest stretch the brush paints in one go. */
	public static final int MAX_STRETCH_RAILS = 2000;
	/** How far from the player the clicked node may be: a little past reach, for lag. */
	private static final double MAX_CLICK_DISTANCE = 16;
	private static final int MAX_SETTINGS_LENGTH = 32767;

	private BrushTools() {
	}

	public static void registerServer() {
		ServerPlayNetworking.registerGlobalReceiver(PASTE, (server, player, handler, buf, response) -> {
			final BlockPos from = BlockPos.fromLong(buf.readLong());
			final BlockPos to = BlockPos.fromLong(buf.readLong());
			final String settings = buf.readString(MAX_SETTINGS_LENGTH);
			server.execute(() -> paste(player, from, to, settings));
		});
		ServerPlayNetworking.registerGlobalReceiver(STRETCH, (server, player, handler, buf, response) -> {
			final BlockPos start = BlockPos.fromLong(buf.readLong());
			final BlockPos end = BlockPos.fromLong(buf.readLong());
			final String settings = buf.readString(MAX_SETTINGS_LENGTH);
			server.execute(() -> stretch(player, start, end, settings));
		});
		ServerPlayNetworking.registerGlobalReceiver(UNDO, (server, player, handler, buf, response) -> server.execute(() -> {
			if (NetworkEdits.mayBuild(player) && (holdsBrush(player) || holdsRotator(player))) {
				TrackUndo.undo(player);
			}
		}));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> TrackUndo.forget(handler.player.getUuid()));
	}

	/** Pastes {@code settingsText} on the rail from {@code from} (the clicked node) to {@code to}. Server thread. */
	private static void paste(ServerPlayerEntity player, BlockPos from, BlockPos to, String settingsText) {
		final ServerWorld world = player.getServerWorld();
		final JsonObject settings = parse(settingsText);
		if (settings == null || !NetworkEdits.mayBuild(player) || !holdsBrush(player) || !isNode(world, from) || !isNode(world, to) || !near(player, from)) {
			return;
		}
		final Position fromPosition = position(from);
		final Position toPosition = position(to);
		ServerRails.withSimulator(world.getServer(), dimension(world), simulator -> {
			final Map<Position, Rail> connected = simulator.positionsToRail.get(fromPosition);
			final Rail rail = connected == null ? null : connected.get(toPosition);
			return rail == null ? null : RailJson.copy(rail);
		}, rail -> {
			if (rail == null) {
				tell(player, "refused.no_rail", Formatting.RED);
				return;
			}
			apply(player, world, List.of(rail), List.of(fromPosition), settings, 1);
		});
	}

	/** Paints {@code settingsText} on the shortest stretch from {@code start} to {@code end} (the node clicked last). Server thread. */
	private static void stretch(ServerPlayerEntity player, BlockPos start, BlockPos end, String settingsText) {
		final ServerWorld world = player.getServerWorld();
		final JsonObject settings = parse(settingsText);
		if (settings == null || !NetworkEdits.mayBuild(player) || !holdsBrush(player) || !isNode(world, start) || !isNode(world, end) || !near(player, end)) {
			return;
		}
		final Position startPosition = position(start);
		final Position endPosition = position(end);
		ServerRails.<Object>withSimulator(world.getServer(), dimension(world), simulator -> {
			final RailPath.Result result = RailPath.find(simulator.positionsToRail, startPosition, endPosition, MAX_STRETCH_RAILS);
			if (result.refused != null) {
				return result;
			}
			// detached copies, read on the core's thread
			final List<Rail> rails = new ArrayList<>();
			final List<Position> froms = new ArrayList<>();
			for (final RailPath.Leg leg : result.legs) {
				final Rail copy = RailJson.copy(leg.rail);
				if (copy != null) {
					rails.add(copy);
					froms.add(leg.from);
				}
			}
			return new Copied(rails, froms);
		}, answer -> {
			if (answer == null) {
				tell(player, "refused.no_answer", Formatting.RED);
			} else if (answer instanceof RailPath.Result) {
				tell(player, ((RailPath.Result) answer).refused == RailPath.Reason.TOO_LONG ? "refused.too_long" : "refused.no_stretch", Formatting.RED, MAX_STRETCH_RAILS);
			} else {
				final Copied copied = (Copied) answer;
				apply(player, world, copied.rails, copied.froms, settings, copied.rails.size());
			}
		});
	}

	/** Pastes on each rail (forward away from its {@code from} node), sends the changes and saves one undo step. */
	private static void apply(ServerPlayerEntity player, ServerWorld world, List<Rail> rails, List<Position> froms, JsonObject settings, int expected) {
		final TrackUndo.Step step = new TrackUndo.Step(world.getRegistryKey());
		final List<Rail> changed = new ArrayList<>();
		int skipped = 0;
		for (int i = 0; i < rails.size(); i++) {
			final Rail before = rails.get(i);
			final JsonObject pasted = TrackSettings.paste(RailJson.write(before), settings, froms.get(i));
			final Rail after = pasted == null ? null : RailJson.read(pasted);
			if (after == null || !after.isValid()) {
				skipped++;
				continue;
			}
			step.rail(before, after);
			changed.add(after);
		}
		if (changed.isEmpty()) {
			tell(player, "refused.different_kind", Formatting.RED);
			return;
		}
		final org.mtr.mapping.holder.ServerWorld holderWorld = new org.mtr.mapping.holder.ServerWorld(world);
		changed.forEach(rail -> PacketUpdateData.sendDirectlyToServerRail(holderWorld, rail));
		TrackUndo.push(player, step);
		if (skipped > 0) {
			tell(player, "painted_some", Formatting.GOLD, changed.size(), skipped);
		} else {
			tell(player, expected == 1 ? "pasted" : "painted", Formatting.GREEN, changed.size());
		}
	}

	public static boolean holdsBrush(ServerPlayerEntity player) {
		return isBrush(player.getMainHandStack()) || isBrush(player.getOffHandStack());
	}

	public static boolean holdsRotator(ServerPlayerEntity player) {
		return player.getMainHandStack().getItem() instanceof TrackRotatorItem || player.getOffHandStack().getItem() instanceof TrackRotatorItem;
	}

	private static boolean isBrush(ItemStack stack) {
		return stack.getItem() instanceof ItemBrush;
	}

	private static boolean isNode(ServerWorld world, BlockPos pos) {
		return world.isChunkLoaded(pos) && world.getBlockState(pos).getBlock() instanceof BlockNode;
	}

	private static boolean near(ServerPlayerEntity player, BlockPos pos) {
		return player.getPos().squaredDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= MAX_CLICK_DISTANCE * MAX_CLICK_DISTANCE;
	}

	private static Position position(BlockPos pos) {
		return new Position(pos.getX(), pos.getY(), pos.getZ());
	}

	private static String dimension(ServerWorld world) {
		return Init.getWorldId(new org.mtr.mapping.holder.World(world));
	}

	@Nullable
	private static JsonObject parse(String text) {
		try {
			return JsonParser.parseString(text).getAsJsonObject();
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static void tell(ServerPlayerEntity player, String key, Formatting formatting, Object... args) {
		player.sendMessage(Text.translatable("message.aurelia_transit_architecture.brush." + key, args).formatted(formatting), true);
	}

	/** The stretch's rails, copied off the core's thread, each with the node it is entered from. */
	private static final class Copied {

		private final List<Rail> rails;
		private final List<Position> froms;

		private Copied(List<Rail> rails, List<Position> froms) {
			this.rails = rails;
			this.froms = froms;
		}
	}
}
