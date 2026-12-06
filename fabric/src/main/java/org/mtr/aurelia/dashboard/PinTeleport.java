package org.mtr.aurelia.dashboard;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import org.mtr.aurelia.Operators;

/**
 * Teleports a player to one of their own map landmarks. The pins live on the player's computer and hold
 * only X and Z, so the client sends those and the server picks the height: the top of the column, or on a world with a
 * roof (the Nether) the highest spot under the roof with ground and two free blocks. The server checks the same rule as
 * {@code /atr_jump}: {@link Operators#isOperator}, operators and the single-player host.
 */
public final class PinTeleport {

	public static final Identifier TELEPORT = new Identifier("mtr", "atr_pin_teleport");
	/** Vanilla's own limit on coordinates. */
	private static final int LIMIT = 30_000_000;

	private PinTeleport() {
	}

	/** Who may teleport to a pin. Change this one line to open it to everyone, or to creative players too. */
	public static boolean isAllowed(ServerPlayerEntity player) {
		return Operators.isOperator(player);
	}

	public static void registerServer() {
		ServerPlayNetworking.registerGlobalReceiver(TELEPORT, (server, player, handler, buf, responseSender) -> {
			final int x = buf.readInt();
			final int z = buf.readInt();
			server.execute(() -> teleport(player, x, z));
		});
	}

	private static void teleport(ServerPlayerEntity player, int x, int z) {
		if (!isAllowed(player) || Math.abs(x) > LIMIT || Math.abs(z) > LIMIT) {
			return;
		}
		final ServerWorld world = player.getServerWorld();
		if (!world.getWorldBorder().contains(x + 0.5, z + 0.5)) {
			player.sendMessage(Text.translatable("gui.aurelia.pin_teleport.no_ground", x, z), true);
			return;
		}
		// loads (or generates) the chunk, the same as a vanilla /tp to an unvisited spot
		world.getChunk(x >> 4, z >> 4);
		final int y = landingY(world, x, z);
		if (y == Integer.MIN_VALUE) {
			player.sendMessage(Text.translatable("gui.aurelia.pin_teleport.no_ground", x, z), true);
			return;
		}
		player.teleport(world, x + 0.5, y, z + 0.5, player.getYaw(), player.getPitch());
	}

	/** The feet height to land at, or {@link Integer#MIN_VALUE} when the column has nowhere to stand (the End's void). */
	private static int landingY(ServerWorld world, int x, int z) {
		final int bottom = world.getBottomY();
		final int start = world.getDimension().hasCeiling()
				? Math.min(world.getTopY(), bottom + world.getDimension().logicalHeight()) - 2
				: world.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z);
		final BlockPos.Mutable pos = new BlockPos.Mutable();
		for (int y = start; y > bottom; y--) {
			if (canStand(world, pos, x, y, z)) {
				return y;
			}
		}
		return Integer.MIN_VALUE;
	}

	/** Ground at {@code y - 1} (a solid block, or water to float on), and room for the feet and head, with no lava. */
	private static boolean canStand(ServerWorld world, BlockPos.Mutable pos, int x, int y, int z) {
		final BlockState floor = world.getBlockState(pos.set(x, y - 1, z));
		final FluidState floorFluid = floor.getFluidState();
		if (floorFluid.isIn(FluidTags.LAVA) || floor.getCollisionShape(world, pos).isEmpty() && !floorFluid.isIn(FluidTags.WATER)) {
			return false;
		}
		return isFree(world, pos.set(x, y, z)) && isFree(world, pos.set(x, y + 1, z));
	}

	private static boolean isFree(ServerWorld world, BlockPos.Mutable pos) {
		final BlockState state = world.getBlockState(pos);
		return state.getCollisionShape(world, pos).isEmpty() && state.getFluidState().isEmpty();
	}
}
