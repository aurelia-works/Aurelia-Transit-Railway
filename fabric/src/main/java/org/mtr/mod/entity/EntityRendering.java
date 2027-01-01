package org.mtr.mod.entity;

import org.mtr.mapping.holder.EntityType;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Vector3d;
import org.mtr.mapping.holder.World;
import org.mtr.mapping.mapper.EntityExtension;
import org.mtr.mod.EntityTypes;
import org.mtr.mod.Init;

public class EntityRendering extends EntityExtension {

	/**
	 * Servers number their entities from 1 up. This one is made by the client, and a client keeps one entity per number: with the
	 * next free number it removed the player or animal that the server had given the same one.
	 */
	private static final int CLIENT_ONLY_ID = -0x4D5452;

	public EntityRendering(EntityType<?> type, World world) {
		super(type, world);
		setId(CLIENT_ONLY_ID);
	}

	public EntityRendering(World world) {
		super(EntityTypes.RENDERING.get(), world);
		setId(CLIENT_ONLY_ID);
	}

	@Override
	protected void initDataTracker2() {
	}

	@Override
	public void tick2() {
		if (getEntityWorld2().getIsClientMapped()) {
			update(true);
		} else {
			kill2();
			Init.LOGGER.warn("Killed rendering entity at {}, {}, {} as it should not exist on the server!", getPos2().getXMapped(), getPos2().getYMapped(), getPos2().getZMapped());
		}
	}

	public void update() {
		update(false);
	}

	private void update(boolean skipDistanceCheck) {
		final Vector3d position = MinecraftClient.getInstance().getGameRendererMapped().getCamera().getPos();
		if (skipDistanceCheck || position.squaredDistanceTo(getPos2()) > 1 || MinecraftClient.getInstance().isPaused()) {
			setPosition2(position.getXMapped(), position.getYMapped(), position.getZMapped());
		}
	}
}
