package org.mtr.aurelia.linebuilder;

import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.mod.Init;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.packet.PacketDeleteData;
import org.mtr.mod.packet.PacketUpdateData;
import org.mtr.mod.servlet.MapLayerServlet;

/** Gives every player in a world what changed in MTR's data, as MTR's own edits do. */
final class ClientNetwork {

	private ClientNetwork() {
	}

	static void send(ServerWorld world, LineData.Changed changed) {
		final org.mtr.mapping.holder.ServerWorld mtrWorld = new org.mtr.mapping.holder.ServerWorld(world);
		for (final ServerPlayerEntity player : world.getPlayers()) {
			final org.mtr.mapping.holder.ServerPlayerEntity mtrPlayer = new org.mtr.mapping.holder.ServerPlayerEntity(player);
			changed.deletes().forEach(content -> Init.REGISTRY.sendPacketToClient(mtrPlayer, PacketDeleteData.answer(content)));
			changed.updates().forEach(content -> Init.REGISTRY.sendPacketToClient(mtrPlayer, PacketUpdateData.answer(content)));
		}
		MapLayerServlet.networkChanged(mtrWorld);
		// an empty edit, so that a track tool's undo sees that the network changed
		Init.sendMessageC2S("update_data", null, new org.mtr.mapping.holder.World(world), new UpdateDataRequest(new MinecraftClientData()), null, null);
	}
}
