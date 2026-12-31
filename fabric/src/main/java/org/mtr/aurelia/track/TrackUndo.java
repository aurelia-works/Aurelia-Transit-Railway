package org.mtr.aurelia.track;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TwoPositionsBase;
import org.mtr.core.operation.RailsRequest;
import org.mtr.core.operation.RailsResponse;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.com.google.gson.JsonParser;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.packet.PacketUpdateData;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * The last {@value #MAX_STEPS} track tool changes of each player (track rotator, and the brush), kept on the server for
 * this session only. One step is one click: the node blocks it turned and every rail it rebuilt, as they were before and as
 * the step left them. Undoing a step puts back only what is still as the step left it, so a later change by anyone else is
 * never overwritten; a node or rail changed or removed since is left alone. A turn goes back whole or not at all.
 */
public final class TrackUndo {

	public static final int MAX_STEPS = 20;
	/** Times the rails are read again because someone edited meanwhile, before the undo is refused and can be pressed again. */
	private static final int MAX_READS = 20;
	private static final Map<UUID, Deque<Step>> STEPS = new ConcurrentHashMap<>();
	/** Players whose undo is waiting for the core; pressing again meanwhile does nothing. */
	private static final Set<UUID> UNDOING = ConcurrentHashMap.newKeySet();

	private TrackUndo() {
	}

	public static void push(ServerPlayerEntity player, Step step) {
		if (step.blocks.isEmpty() && step.rails.isEmpty()) {
			return;
		}
		final Deque<Step> steps = STEPS.computeIfAbsent(player.getUuid(), uuid -> new ArrayDeque<>());
		synchronized (steps) {
			steps.push(step);
			while (steps.size() > MAX_STEPS) {
				steps.removeLast();
			}
		}
	}

	@Nullable
	public static Step pop(ServerPlayerEntity player) {
		final Deque<Step> steps = STEPS.get(player.getUuid());
		if (steps == null) {
			return null;
		}
		synchronized (steps) {
			return steps.poll();
		}
	}

	public static void forget(UUID uuid) {
		STEPS.remove(uuid);
		UNDOING.remove(uuid);
	}

	/** Undoes the player's last step; tells them on the action bar. Server thread. */
	public static void undo(ServerPlayerEntity player) {
		final UUID uuid = player.getUuid();
		if (UNDOING.contains(uuid)) {
			return;
		}
		final Step step = pop(player);
		if (step == null) {
			player.sendMessage(Text.translatable("message.aurelia_transit_architecture.track_undo.nothing").formatted(Formatting.GRAY), true);
			return;
		}
		final MinecraftServer server = player.getServer();
		final ServerWorld world = server == null ? null : server.getWorld(step.world);
		if (world == null) {
			player.sendMessage(Text.translatable("message.aurelia_transit_architecture.track_undo.other_world").formatted(Formatting.RED), true);
			return;
		}

		UNDOING.add(uuid);
		read(player, step, world, MAX_READS);
	}

	/**
	 * Asks the core for the step's rails and undoes the step. The question goes through the queue the edits go through, so the
	 * answer holds every edit sent before it; when one was sent since, the question is asked again.
	 */
	private static void read(ServerPlayerEntity player, Step step, ServerWorld world, int readsLeft) {
		final org.mtr.mapping.holder.World holderWorld = new org.mtr.mapping.holder.World(world);
		if (!Init.hasWorld(holderWorld)) {
			UNDOING.remove(player.getUuid());
			push(player, step);
			player.sendMessage(Text.translatable("message.aurelia_transit_architecture.brush.refused.no_answer").formatted(Formatting.RED), true);
			return;
		}
		final int edits = Init.networkEdits();
		final RailsRequest request = new RailsRequest();
		step.rails.forEach(change -> request.addRailId(railId(change)));
		Init.sendMessageC2S(OperationProcessor.RAILS, new org.mtr.mapping.holder.MinecraftServer(world.getServer()), holderWorld, request, (RailsResponse response) -> {
			if (player.isDisconnected()) {
				return; // forgotten already
			}
			if (edits != Init.networkEdits() && readsLeft > 1) {
				read(player, step, world, readsLeft - 1);
				return;
			}
			UNDOING.remove(player.getUuid());
			if (edits != Init.networkEdits()) {
				push(player, step);
				player.sendMessage(Text.translatable("message.aurelia_transit_architecture.brush.refused.no_answer").formatted(Formatting.RED), true);
				return;
			}
			final Map<String, String> rails = new HashMap<>();
			response.getRails().forEach(rail -> rails.put(rail.getHexId(), RailJson.toText(rail)));
			apply(player, world, plan(step, world::getBlockState, pos -> world.getBlockState(pos).getBlock() instanceof BlockNode, step.rails.stream().map(change -> rails.get(railId(change))).collect(Collectors.toList())));
		}, RailsResponse.class);
	}

	private static String railId(RailChange change) {
		return TwoPositionsBase.getHexId(position(change.before, RailJson.POSITION_1), position(change.before, RailJson.POSITION_2));
	}

	/**
	 * What an undo of {@code step} may put back: only what is still as the step left it. {@code currentRails} matches the
	 * step's rails one for one. A turn (a step with a node) goes back whole or not at all, as its rails were built for its
	 * node angle.
	 */
	static Plan plan(Step step, Function<BlockPos, BlockState> blockNow, Predicate<BlockPos> isNode, List<String> currentRails) {
		final List<BlockChange> blocks = new ArrayList<>();
		for (final BlockChange change : step.blocks) {
			if (unchanged(change.after, blockNow.apply(change.pos))) {
				blocks.add(change);
			}
		}
		final List<String> rails = new ArrayList<>();
		for (int i = 0; i < step.rails.size(); i++) {
			final RailChange change = step.rails.get(i);
			final String current = currentRails.get(i);
			if (current != null && sameRail(current, change.after)
					&& isNode.test(blockPos(change.before, RailJson.POSITION_1))
					&& isNode.test(blockPos(change.before, RailJson.POSITION_2))) {
				rails.add(change.before);
			}
		}
		final int skipped = step.blocks.size() - blocks.size() + step.rails.size() - rails.size();
		if (skipped > 0 && !step.blocks.isEmpty()) {
			return new Plan(new ArrayList<>(), new ArrayList<>(), step.blocks.size() + step.rails.size());
		}
		return new Plan(blocks, rails, skipped);
	}

	/** Whether a node is still as the step left it. Joined or not doesn't count: the rails decide that. */
	private static boolean unchanged(BlockState after, BlockState now) {
		if (after.getBlock() instanceof BlockNode && now.getBlock() == after.getBlock()) {
			return now == after.with(BlockNode.IS_CONNECTED.data, now.get(BlockNode.IS_CONNECTED.data));
		}
		return now == after;
	}

	/** Signal colours don't count: these tools never change them, and MTR keeps a rail's own whatever it is sent. */
	private static boolean sameRail(String rail1, String rail2) {
		final JsonObject json1 = JsonParser.parseString(rail1).getAsJsonObject();
		final JsonObject json2 = JsonParser.parseString(rail2).getAsJsonObject();
		json1.remove("signalColors");
		json2.remove("signalColors");
		return json1.equals(json2);
	}

	private static BlockPos blockPos(String rail, String key) {
		final Position position = position(rail, key);
		return new BlockPos((int) position.getX(), (int) position.getY(), (int) position.getZ());
	}

	private static Position position(String rail, String key) {
		return RailJson.position(JsonParser.parseString(rail).getAsJsonObject(), key);
	}

	private static void apply(ServerPlayerEntity player, ServerWorld world, Plan plan) {
		for (final BlockChange change : plan.blocks) {
			final BlockState now = world.getBlockState(change.pos);
			if (now.getBlock() instanceof BlockNode && change.before.getBlock() instanceof BlockNode) {
				// keep whether it is joined now: the rails decide that, not the old state
				world.setBlockState(change.pos, change.before.with(BlockNode.IS_CONNECTED.data, now.get(BlockNode.IS_CONNECTED.data)), Block.NOTIFY_ALL);
			}
		}
		final org.mtr.mapping.holder.ServerWorld holderWorld = new org.mtr.mapping.holder.ServerWorld(world);
		int restored = 0;
		for (final String text : plan.rails) {
			final Rail rail = RailJson.fromText(text);
			if (rail != null && rail.isValid()) {
				PacketUpdateData.sendDirectlyToServerRail(holderWorld, rail);
				restored++;
			}
		}
		if (plan.skipped > 0) {
			player.sendMessage(Text.translatable("message.aurelia_transit_architecture.track_undo.some", plan.blocks.size(), restored, plan.skipped).formatted(Formatting.GOLD), true);
		} else {
			player.sendMessage(Text.translatable("message.aurelia_transit_architecture.track_undo.done", plan.blocks.size(), restored).formatted(Formatting.GREEN), true);
		}
	}

	public static final class BlockChange {

		public final BlockPos pos;
		public final BlockState before;
		public final BlockState after;

		public BlockChange(BlockPos pos, BlockState before, BlockState after) {
			this.pos = pos.toImmutable();
			this.before = before;
			this.after = after;
		}
	}

	/** A rail before and after a step, kept as the core's own JSON. */
	public static final class RailChange {

		public final String before;
		public final String after;

		private RailChange(String before, String after) {
			this.before = before;
			this.after = after;
		}
	}

	/** What an undo will put back, and how many nodes and rails it leaves as they are. */
	static final class Plan {

		final List<BlockChange> blocks;
		final List<String> rails;
		final int skipped;

		private Plan(List<BlockChange> blocks, List<String> rails, int skipped) {
			this.blocks = blocks;
			this.rails = rails;
			this.skipped = skipped;
		}
	}

	/** One undo step: the node blocks and the rails it changed. */
	public static final class Step {

		public final RegistryKey<World> world;
		public final List<BlockChange> blocks = new ArrayList<>();
		public final List<RailChange> rails = new ArrayList<>();

		public Step(RegistryKey<World> world) {
			this.world = world;
		}

		public Step block(BlockPos pos, BlockState before, BlockState after) {
			blocks.add(new BlockChange(pos, before, after));
			return this;
		}

		public Step rail(Rail before, Rail after) {
			return rail(RailJson.toText(before), RailJson.toText(after));
		}

		Step rail(String before, String after) {
			rails.add(new RailChange(before, after));
			return this;
		}
	}
}
