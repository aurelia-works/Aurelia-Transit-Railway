package org.mtr.aurelia.track;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.packet.PacketUpdateData;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The last {@value #MAX_STEPS} track tool changes of each player (track rotator, and the brush), kept on the server for
 * this session only. One step is one click: the node blocks it turned and every rail it rebuilt, as they were before.
 * Undoing a step puts those node blocks and rails back exactly; a node that is no longer there is left alone, and so is
 * its rail.
 */
public final class TrackUndo {

	public static final int MAX_STEPS = 20;
	private static final Map<UUID, Deque<Step>> STEPS = new ConcurrentHashMap<>();

	private TrackUndo() {
	}

	public static void push(ServerPlayerEntity player, Step step) {
		if (step.blocks.isEmpty() && step.railsBefore.isEmpty()) {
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
	}

	/** Undoes the player's last step; tells them on the action bar. Server thread. */
	public static void undo(ServerPlayerEntity player) {
		final Step step = pop(player);
		if (step == null) {
			player.sendMessage(Text.translatable("message.aurelia_transit_architecture.track_undo.nothing").formatted(Formatting.GRAY), true);
			return;
		}
		final ServerWorld world = player.getServer() == null ? null : player.getServer().getWorld(step.world);
		if (world == null) {
			player.sendMessage(Text.translatable("message.aurelia_transit_architecture.track_undo.other_world").formatted(Formatting.RED), true);
			return;
		}

		int restored = 0;
		for (final BlockChange change : step.blocks) {
			final BlockState now = world.getBlockState(change.pos);
			if (now.getBlock() instanceof BlockNode && change.before.getBlock() instanceof BlockNode) {
				// keep whether it is joined now: the rails decide that, not the old state
				world.setBlockState(change.pos, change.before.with(BlockNode.IS_CONNECTED.data, now.get(BlockNode.IS_CONNECTED.data)), Block.NOTIFY_ALL);
			}
		}
		final org.mtr.mapping.holder.ServerWorld holderWorld = new org.mtr.mapping.holder.ServerWorld(world);
		for (final String text : step.railsBefore) {
			final Rail rail = RailJson.fromText(text);
			if (rail != null && rail.isValid() && isNode(world, RailJson.position1(rail)) && isNode(world, RailJson.position2(rail))) {
				PacketUpdateData.sendDirectlyToServerRail(holderWorld, rail);
				restored++;
			}
		}
		player.sendMessage(Text.translatable("message.aurelia_transit_architecture.track_undo.done", step.blocks.size(), restored).formatted(Formatting.GREEN), true);
	}

	private static boolean isNode(ServerWorld world, Position position) {
		return world.getBlockState(Init.positionToBlockPos(position).data).getBlock() instanceof BlockNode;
	}

	public static final class BlockChange {

		public final BlockPos pos;
		public final BlockState before;

		public BlockChange(BlockPos pos, BlockState before) {
			this.pos = pos.toImmutable();
			this.before = before;
		}
	}

	/** One undo step: the node blocks and the rails as they were, rails kept as the core's own JSON. */
	public static final class Step {

		public final RegistryKey<World> world;
		public final List<BlockChange> blocks = new ArrayList<>();
		public final List<String> railsBefore = new ArrayList<>();

		public Step(RegistryKey<World> world) {
			this.world = world;
		}

		public Step block(BlockPos pos, BlockState before) {
			blocks.add(new BlockChange(pos, before));
			return this;
		}

		public Step rail(Rail before) {
			railsBefore.add(RailJson.toText(before));
			return this;
		}
	}
}
