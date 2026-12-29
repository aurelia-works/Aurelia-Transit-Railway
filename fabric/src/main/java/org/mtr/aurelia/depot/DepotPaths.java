package org.mtr.aurelia.depot;

import org.mtr.core.operation.DepotOperationByIds;
import org.mtr.core.serializer.SerializedDataBase;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.World;
import org.mtr.mod.Init;

import javax.annotation.Nullable;

/** Asks MTR to work out the paths of a depot's vehicles. */
public final class DepotPaths {

	private DepotPaths() {
	}

	/** Runs {@code asked} on the server thread once MTR has the request. */
	public static void generate(MinecraftServer server, @Nullable World world, long depotId, Runnable asked) {
		final DepotOperationByIds generate = new DepotOperationByIds();
		generate.addDepotId(depotId);
		// MTR answers without data and sends clients the paths by itself; asking for any narrower type drops the answer
		Init.sendMessageC2S(OperationProcessor.GENERATE_BY_DEPOT_IDS, server, world, generate, response -> asked.run(), SerializedDataBase.class);
	}
}
