package org.mtr.mod.render;

import com.logisticscraft.occlusionculling.OcclusionCullingInstance;
import com.logisticscraft.occlusionculling.util.Vec3d;
import org.mtr.aurelia.client.RailAdviceClient;
import org.mtr.aurelia.render.FarView;
import org.mtr.aurelia.render.NodeSections;
import org.mtr.aurelia.render.ViewCulling;
import org.mtr.aurelia.render.rail.FarRailDrawCache;
import org.mtr.aurelia.render.rail.RailCellSkip;
import org.mtr.aurelia.render.rail.RailDrawCache;
import org.mtr.core.data.Rail;
import org.mtr.core.data.RailMath;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.booleans.BooleanArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.doubles.DoubleDoubleImmutablePair;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArraySet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.Items;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.block.BlockSignalLightBase;
import org.mtr.mod.block.BlockSignalSemaphoreBase;
import org.mtr.mod.block.PlatformHelper;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.config.Client;
import org.mtr.mod.config.Config;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.RailType;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.item.ItemBlockClickingBase;
import org.mtr.mod.item.ItemBrush;
import org.mtr.mod.item.ItemNodeModifierBase;
import org.mtr.mod.item.ItemRailModifier;
import org.mtr.mod.model.ModelSmallCube;
import org.mtr.mod.packet.PacketUpdateLastRailStyles;
import org.mtr.mod.resource.OptimizedModelWrapper;
import org.mtr.mod.resource.RailResource;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

public class RenderRails implements IGui {

	private static final Identifier IRON_BLOCK_TEXTURE = new Identifier("textures/block/iron_block.png");
	private static final Identifier METAL_TEXTURE = new Identifier(Init.MOD_ID, "textures/block/metal.png");
	private static final Identifier RAIL_PREVIEW_TEXTURE = new Identifier(Init.MOD_ID, "textures/block/rail_preview.png");
	/**
	 * The first node clicked with a rail connector and its block, kept while it is loaded: past the client's render distance its
	 * chunk unloads and reads as air, which used to make the ghost rail vanish about 150 blocks out though the server still joins it.
	 */
	private static long rememberedNodePos = Long.MIN_VALUE;
	private static BlockState rememberedNodeState;
	private static final Identifier RAIL_TEXTURE = new Identifier("textures/block/rail.png");
	private static final Identifier WOOL_TEXTURE = new Identifier("textures/block/white_wool.png");
	private static final Identifier ONE_WAY_RAIL_ARROW_TEXTURE = new Identifier(Init.MOD_ID, "textures/block/one_way_rail_arrow.png");
	private static final int INVALID_NODE_CHECK_RADIUS = 16;
	private static final double LIGHT_REFERENCE_OFFSET = 0.1;
	/** Sits the far quad just above the near 2D rail where the two overlap, so they do not z-fight. */
	private static final float FAR_VIEW_Y_OFFSET = 0.0015F;
	private static final ModelSmallCube MODEL_SMALL_CUBE = new ModelSmallCube(new Identifier(Init.MOD_ID, "textures/block/white.png"));
	/**
	 * Start of the rail being drawn when rail LOD is on, null when off. Set before MTR's rail lambdas run (render thread) so they capture nothing new.
	 */
	@Nullable
	private static Vector railLodStart;
	/**
	 * Cells of the rail style being drawn that {@link RailDrawCache} already drew from vertex buffers, null when none. Set around
	 * MTR's rail lambdas (render thread) so they capture nothing new.
	 */
	@Nullable
	private static RailCellSkip railDrawSkip;
	/** The rails that flash this frame: the one being built or under the brush. */
	private static final ObjectArrayList<Rail> FLASHING_RAILS = new ObjectArrayList<>();

	public static void render() {
		final MinecraftClient minecraftClient = MinecraftClient.getInstance();
		final ClientWorld clientWorld = minecraftClient.getWorldMapped();
		final ClientPlayerEntity clientPlayerEntity = minecraftClient.getPlayerMapped();

		if (clientWorld == null || clientPlayerEntity == null) {
			return;
		}

		RailDrawCache.beginPass(clientWorld);

		final ObjectArrayList<Function<OcclusionCullingInstance, Runnable>> cullingTasks = new ObjectArrayList<>();
		final Vector3d cameraPosition = minecraftClient.getGameRendererMapped().getCamera().getPos();
		final Vec3d camera = new Vec3d(cameraPosition.getXMapped(), cameraPosition.getYMapped(), cameraPosition.getZMapped());
		final boolean holdingRailRelated = isHoldingRailRelated(clientPlayerEntity);

		// Finding visible rails
		final ObjectArrayList<Rail> railsToRender = new ObjectArrayList<>();
		MinecraftClientData.getInstance().railWrapperList.values().forEach(railWrapper -> {
			cullingTasks.add(occlusionCullingInstance -> {
				final boolean shouldRender = occlusionCullingInstance.isAABBVisible(railWrapper.startVector, railWrapper.endVector, camera);
				return () -> railWrapper.shouldRender = shouldRender;
			});
			if (railWrapper.shouldRender) {
				railsToRender.add(railWrapper.getRail());
			}
		});
		// "Skip off-screen trains and tracks" (a new method, so MTR's lambda above keeps its code)
		dropOffScreenRails(railsToRender);

		// Ghost rails (when holding brush)
		final ObjectArraySet<Rail> hoverRails = new ObjectArraySet<>();
		if (clientPlayerEntity.isHolding(Items.BRUSH.get())) {
			final ObjectObjectImmutablePair<Rail, BlockPos> railAndBlockPos = MinecraftClientData.getInstance().getFacingRailAndBlockPos(false);
			if (railAndBlockPos != null) {
				final Rail rail = railAndBlockPos.left();
				final BlockPos blockPos = railAndBlockPos.right();
				if (clientPlayerEntity.isSneaking()) {
					if (PacketUpdateLastRailStyles.CLIENT_CACHE.canApplyStylesToRail(clientPlayerEntity.getUuid(), rail, false)) {
						final Rail newRail = PacketUpdateLastRailStyles.CLIENT_CACHE.getRailWithLastStyles(clientPlayerEntity.getUuid(), rail);
						hoverRails.add(newRail);
						railsToRender.remove(rail);
						railsToRender.add(newRail);
						final DoubleDoubleImmutablePair railRadii = newRail.railMath.getHorizontalRadii();
						renderRailStats(blockPos, null, newRail.railMath.getLength(), railRadii.leftDouble(), railRadii.rightDouble());
					}
				} else {
					hoverRails.add(rail);
					final DoubleDoubleImmutablePair railRadii = rail.railMath.getHorizontalRadii();
					renderRailStats(blockPos, null, rail.railMath.getLength(), railRadii.leftDouble(), railRadii.rightDouble());
				}
			}
		}

		// Ghost rail (when building rail)
		final ItemStack itemStack = getStackInHand();
		final Item item = itemStack.getItem();
		if (item.data instanceof ItemRailModifier) {
			final HitResult hitResult = minecraftClient.getCrosshairTargetMapped();
			if (hitResult != null) {
				final Vector3d hitPos = hitResult.getPos();
				final BlockPos posStart = Init.newBlockPos(hitPos.getXMapped(), hitPos.getYMapped(), hitPos.getZMapped());
				final CompoundTag compoundTag = itemStack.getOrCreateTag();

				if (compoundTag.contains(ItemBlockClickingBase.TAG_POS)) {
					final BlockPos posEnd = BlockPos.fromLong(compoundTag.getLong(ItemBlockClickingBase.TAG_POS));
					final BlockState blockStateEnd = rememberedNode(posEnd, clientWorld.getBlockState(posEnd), clientWorld.getChunkManager().isChunkLoaded(posEnd.getX() >> 4, posEnd.getZ() >> 4));

					if (blockStateEnd.getBlock().data instanceof BlockNode && ((BlockNode) blockStateEnd.getBlock().data).transportMode == ItemNodeModifierBase.getTransportMode(compoundTag)) {
						final BlockState blockStateStart = clientWorld.getBlockState(posStart);
						final float angleEnd = BlockNode.getAngle(blockStateEnd);
						final ObjectObjectImmutablePair<Angle, Angle> angles = Rail.getAngles(
								Init.blockPosToPosition(posStart), blockStateStart.getBlock().data instanceof BlockNode ? BlockNode.getAngle(blockStateStart) : blockStateEnd.getBlock().data instanceof BlockNode.BlockContinuousMovementNode ? angleEnd : EntityHelper.getYaw(new Entity(clientPlayerEntity.data)) + 90,
								Init.blockPosToPosition(posEnd), angleEnd
						);

						// a cable car node the click would place is the first node's block, which decides whether both ends are stations
						final BlockState blockStateNew = blockStateStart.getBlock().data instanceof BlockNode || !(blockStateEnd.getBlock().data instanceof BlockNode.BlockContinuousMovementNode) ? blockStateStart : blockStateEnd;
						final Rail rail = ((ItemRailModifier) item.data).createRail(clientPlayerEntity.getUuid(), ItemNodeModifierBase.getTransportMode(compoundTag), blockStateNew, blockStateEnd, posStart, posEnd, angles.left(), angles.right());
						if (rail != null) {
							final Rail newRail = PacketUpdateLastRailStyles.CLIENT_CACHE.getRailWithLastStyles(clientPlayerEntity.getUuid(), rail);
							railsToRender.add(newRail);
							hoverRails.add(newRail);
							final double railLength = newRail.railMath.getLength();
							final DoubleDoubleImmutablePair railRadii = newRail.railMath.getHorizontalRadii();
							renderRailStats(posStart, posEnd, railLength, railRadii.leftDouble(), railRadii.rightDouble());
							renderRailStats(posEnd, posStart, railLength, railRadii.rightDouble(), railRadii.leftDouble());
						}
						RailAdviceClient.advise((ItemRailModifier) item.data, rail, ItemNodeModifierBase.getTransportMode(compoundTag), blockStateEnd, posEnd, blockStateStart, posStart, clientWorld, clientPlayerEntity);
					}
				}
			}
		}

		FLASHING_RAILS.clear();
		FLASHING_RAILS.addAll(hoverRails);
		railsToRender.forEach(rail -> {
			final RenderState renderState = holdingRailRelated ? hoverRails.contains(rail) ? RenderState.FLASHING : RenderState.COLORED : RenderState.NORMAL;
			switch (rail.getTransportMode()) {
				case TRAIN:
					renderRailStandard(clientWorld, rail, renderState, 1);
					if (renderState.hasColor) {
						renderRailOneWayArrows(rail, 0.25F);
						renderSignalsStandard(clientWorld, rail);
					}
					break;
				case BOAT:
					renderRailStandard(clientWorld, rail, renderState, 0.5F);
					if (renderState.hasColor) {
						renderRailOneWayArrows(rail, 0.25F);
						renderSignalsStandard(clientWorld, rail);
					}
					break;
				case CABLE_CAR:
					if (rail.isPlatform() || rail.isSiding() || rail.getSpeedLimitKilometersPerHour(false) == RailType.CABLE_CAR_STATION.speedLimit || rail.getSpeedLimitKilometersPerHour(true) == RailType.CABLE_CAR_STATION.speedLimit) {
						renderRailStandard(clientWorld, rail, 0.25F + SMALL_OFFSET, renderState, 0.25F, METAL_TEXTURE, 0.25F, 0, 0.75F, 1);
					}
					if (renderState.hasColor && !rail.isPlatform() && !rail.isSiding()) {
						renderRailOneWayArrows(rail, 0.5F + SMALL_OFFSET);
					}
					MainRenderer.scheduleRender(QueuedRenderLayer.LINES, (graphicsHolder, offset) -> renderWithinRenderDistance(rail, (blockPos, x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> graphicsHolder.drawLineInWorld(
							(float) (x1 - offset.getXMapped()),
							(float) (y1 - offset.getYMapped() + 0.5),
							(float) (z1 - offset.getZMapped()),
							(float) (x3 - offset.getXMapped()),
							(float) (y2 - offset.getYMapped() + 0.5),
							(float) (z3 - offset.getZMapped()),
							holdingRailRelated ? RailType.getRailColor(rail) : ARGB_BLACK
					), 0.5, 0, 0));
					break;
				case AIRPLANE:
					renderRailStandard(clientWorld, rail, 0.0625F + SMALL_OFFSET, renderState, 0.25F, IRON_BLOCK_TEXTURE, 0.25F, 0, 0.75F, 1);
					if (renderState.hasColor) {
						renderRailOneWayArrows(rail, 0.25F);
						renderSignalsStandard(clientWorld, rail);
					}
					break;
			}
		});

		renderFarRails(holdingRailRelated);

		if (holdingRailRelated) {
			// Render nodes
			MinecraftClientData.getInstance().positionsToRail.keySet().forEach(position -> {
				final BlockPos blockPos = Init.positionToBlockPos(position);
				renderNode(clientWorld.getBlockState(blockPos), blockPos, () -> true, GraphicsHolder.getDefaultLight());
			});

			// Render nodes with the connected block state but isn't actually connected
			final BlockPos center = clientPlayerEntity.getBlockPos();
			final NodeSections nodeSections = new NodeSections(clientWorld.data, center.getX(), center.getY(), center.getZ(), INVALID_NODE_CHECK_RADIUS);
			for (int x = -INVALID_NODE_CHECK_RADIUS; x <= INVALID_NODE_CHECK_RADIUS; x++) {
				for (int y = -INVALID_NODE_CHECK_RADIUS; y <= INVALID_NODE_CHECK_RADIUS; y++) {
					for (int z = -INVALID_NODE_CHECK_RADIUS; z <= INVALID_NODE_CHECK_RADIUS; z++) {
						final int skip = nodeSections.blocksToSkip(center.getX() + x, center.getY() + y, center.getZ() + z);
						if (skip >= 0) {
							z += skip;
							continue;
						}
						final BlockPos blockPos = center.add(x, y, z);
						final BlockState blockState = clientWorld.getBlockState(blockPos);
						renderNode(blockState, blockPos, () -> blockState.get(new Property<>(BlockNode.IS_CONNECTED.data)) && !MinecraftClientData.getInstance().positionsToRail.containsKey(Init.blockPosToPosition(blockPos)), MainRenderer.getFlashingLight());
					}
				}
			}
		}

		if (!MainRenderer.renderingShadows()) {
			MainRenderer.WORKER_THREAD.scheduleMTRRails(occlusionCullingInstance -> {
				final ObjectArrayList<Runnable> tasks = new ObjectArrayList<>();
				cullingTasks.forEach(occlusionCullingInstanceRunnableFunction -> tasks.add(occlusionCullingInstanceRunnableFunction.apply(occlusionCullingInstance)));
				minecraftClient.execute(() -> tasks.forEach(Runnable::run));
			});
		}
	}

	public static boolean isHoldingRailRelated(ClientPlayerEntity clientPlayerEntity) {
		return PlayerHelper.isHolding(new PlayerEntity(clientPlayerEntity.data),
				item -> item.data instanceof ItemNodeModifierBase || item.data instanceof ItemBrush ||
						Block.getBlockFromItem(item).data instanceof BlockSignalLightBase ||
						Block.getBlockFromItem(item).data instanceof BlockNode ||
						Block.getBlockFromItem(item).data instanceof BlockSignalSemaphoreBase ||
						Block.getBlockFromItem(item).data instanceof PlatformHelper
		);
	}

	private static void renderRailOneWayArrows(Rail rail, float yOffset) {
		final long speedLimit1 = rail.getSpeedLimitKilometersPerHour(false);
		final long speedLimit2 = rail.getSpeedLimitKilometersPerHour(true);

		// Render one-way rail arrows
		if (speedLimit1 == 0 || speedLimit2 == 0) {
			renderWithinRenderDistance(rail, (blockPos, x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> MainRenderer.scheduleRender(ONE_WAY_RAIL_ARROW_TEXTURE, false, QueuedRenderLayer.EXTERIOR, (graphicsHolder, offset) -> {
				IDrawing.drawTexture(graphicsHolder, x1, y1 + yOffset + 0.125, z1, x2, y1 + yOffset + 0.125 + SMALL_OFFSET, z2, x3, y2 + yOffset + 0.125, z3, x4, y2 + yOffset + 0.125 + SMALL_OFFSET, z4, offset, 0, speedLimit1 == 0 ? 0.25F : 0.75F, 1, speedLimit1 == 0 ? 0.75F : 0.25F, Direction.UP, ARGB_WHITE, GraphicsHolder.getDefaultLight());
				IDrawing.drawTexture(graphicsHolder, x2, y1 + yOffset + 0.125 + SMALL_OFFSET, z2, x1, y1 + yOffset + 0.125, z1, x4, y2 + yOffset + 0.125 + SMALL_OFFSET, z4, x3, y2 + yOffset + 0.125, z3, offset, 0, speedLimit1 == 0 ? 0.25F : 0.75F, 1, speedLimit1 == 0 ? 0.75F : 0.25F, Direction.UP, ARGB_WHITE, GraphicsHolder.getDefaultLight());
			}), 1, -1, 1);
		}
	}

	private static void renderRailStandard(ClientWorld clientWorld, Rail rail, RenderState renderState, float railWidth) {
		renderRailStandard(clientWorld, rail, 0.065625F, renderState, railWidth, renderState.hasColor ? RAIL_PREVIEW_TEXTURE : RAIL_TEXTURE, -1, -1, -1, -1);
	}

	private static void renderRailStandard(ClientWorld clientWorld, Rail rail, float yOffset, RenderState renderState, float railWidth, Identifier defaultTexture, float u1, float v1, float u2, float v2) {
		// Render rail models
		final boolean[] renderType = {false, false}; // render default rail, rendered something
		for (final String style : rail.getStyles()) {
			final String newStyle;
			if (OptimizedRenderer.hasOptimizedRendering() && Config.getClient().getDefaultRail3D() && rail.getTransportMode() == TransportMode.TRAIN) {
				newStyle = style.equals(CustomResourceLoader.DEFAULT_RAIL_ID) ? rail.isSiding() ? CustomResourceLoader.DEFAULT_RAIL_3D_SIDING_ID : CustomResourceLoader.DEFAULT_RAIL_3D_ID : style;
			} else {
				newStyle = style;
			}

			if (newStyle.equals(CustomResourceLoader.DEFAULT_RAIL_ID)) {
				renderType[0] = true;
			} else {
				final boolean flip = newStyle.endsWith("_2");
				// Cheap shadows simplify rails in the shadow pass even with rail LOD off
				railLodStart = Config.getClient().getRailLod() || Config.getClient().getCheapShadows() && MainRenderer.renderingShadows() ? rail.railMath.getPosition(0, false) : null;
				// Cells already built into vertex buffers are drawn from there; the per-frame path below draws the rest
				railDrawSkip = renderState == RenderState.FLASHING ? null : RailDrawCache.drawModel(clientWorld, rail, newStyle, flip);
				if (railDrawSkip != null && RailDrawCache.drewModel()) {
					renderType[1] = true;
				}
				try {
					if (railDrawSkip != RailCellSkip.ALL) {
						CustomResourceLoader.getRailById(RailResource.getIdWithoutDirection(newStyle), railResource -> renderWithinRenderDistance(rail, (blockPos, x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> {
							if (railLodStart != null && renderRailLodPiece(clientWorld, railResource, flip, renderType, blockPos, x1, z1, x3, z3, y1, y2)) {
								return;
							}
							final int light = LightmapTextureManager.pack(clientWorld.getLightLevel(LightType.getBlockMapped(), blockPos), clientWorld.getLightLevel(LightType.getSkyMapped(), blockPos));
							final double differenceX = x3 - x1;
							final double differenceZ = z3 - z1;
							final double yaw = Math.atan2(differenceZ, differenceX);
							final double pitch = Math.atan2(y2 - y1, Math.sqrt(differenceX * differenceX + differenceZ * differenceZ));
							final StoredMatrixTransformations storedMatrixTransformations = new StoredMatrixTransformations((x1 + x3) / 2, (y1 + y2) / 2 + railResource.getModelYOffset(), (z1 + z3) / 2);
							storedMatrixTransformations.add(graphicsHolder -> {
								graphicsHolder.rotateYRadians((float) (Math.PI / 2 - yaw + (flip ? Math.PI : 0)));
								graphicsHolder.rotateXRadians((float) (Math.PI - pitch * (flip ? -1 : 1)));
								graphicsHolder.rotateZDegrees((float) ((x1 * z1) % 10) / 100);
							});
							railResource.render(storedMatrixTransformations, light);
							renderType[1] = true;
						}, railResource.getRepeatInterval(), 0, 0));
					}
				} finally {
					railDrawSkip = null;
				}
			}
		}

		// Render default rail or coloured rail
		if (renderType[0] || renderState.hasColor) {
			final int color = renderState.hasColor ? renderState == RenderState.FLASHING ? MainRenderer.getFlashingColor(RailType.getRailColor(rail), 1) : RailType.getRailColor(rail) : ARGB_WHITE;

			final Identifier texture = renderType[1] && !renderType[0] ? IRON_BLOCK_TEXTURE : defaultTexture;
			// The flat rail and its colour come from vertex buffers where RailDrawCache has them; flashes and other texture coordinates stay here.
			// Buffers are drawn after everything else, so a rail that may lie under a flashing one stays here too, or it would cover the flash.
			railDrawSkip = renderState == RenderState.FLASHING || mayTouchFlashingRail(rail) || u1 >= 0 || v1 >= 0 || u2 >= 0 || v2 >= 0 ? null : RailDrawCache.drawFlat(clientWorld, rail, texture, yOffset, railWidth, 0.5, color, renderState.hasColor);
			try {
				if (railDrawSkip != RailCellSkip.ALL) {
					renderWithinRenderDistance(rail, (blockPos, x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> {
						final float textureOffset = (((int) (x1 + z1)) % 4) * 0.25F;
						final int light = renderState == RenderState.FLASHING || renderState == RenderState.COLORED ? GraphicsHolder.getDefaultLight() : LightmapTextureManager.pack(clientWorld.getLightLevel(LightType.getBlockMapped(), blockPos), clientWorld.getLightLevel(LightType.getSkyMapped(), blockPos));
						MainRenderer.scheduleRender(texture, false, QueuedRenderLayer.EXTERIOR, (graphicsHolder, offset) -> {
							IDrawing.drawTexture(graphicsHolder, x1, y1 + yOffset, z1, x2, y1 + yOffset + SMALL_OFFSET, z2, x3, y2 + yOffset, z3, x4, y2 + yOffset + SMALL_OFFSET, z4, offset, u1 < 0 ? 0 : u1, v1 < 0 ? 0.1875F + textureOffset : v1, u2 < 0 ? 1 : u2, v2 < 0 ? 0.3125F + textureOffset : v2, Direction.UP, color, light);
							IDrawing.drawTexture(graphicsHolder, x2, y1 + yOffset + SMALL_OFFSET, z2, x1, y1 + yOffset, z1, x4, y2 + yOffset + SMALL_OFFSET, z4, x3, y2 + yOffset, z3, offset, u1 < 0 ? 0 : u1, v1 < 0 ? 0.1875F + textureOffset : v1, u2 < 0 ? 1 : u2, v2 < 0 ? 0.3125F + textureOffset : v2, Direction.UP, color, light);
						});
					}, 0.5, -railWidth, railWidth);
				}
			} finally {
				railDrawSkip = null;
			}
		}
	}

	private static void renderSignalsStandard(ClientWorld clientWorld, Rail rail) {
		final IntArrayList colors = new IntArrayList(rail.getSignalColors());
		Collections.sort(colors);
		final float width = 1F / 16;
		final LongArrayList preBlockedSignalColors = MinecraftClientData.getInstance().railIdToPreBlockedSignalColors.getOrDefault(rail.getHexId(), new LongArrayList());
		final LongArrayList currentlyBlockedSignalColors = MinecraftClientData.getInstance().railIdToCurrentlyBlockedSignalColors.getOrDefault(rail.getHexId(), new LongArrayList());

		for (int i = 0; i < colors.size(); i++) {
			final int rawColor = colors.getInt(i);
			final boolean preBlocked = preBlockedSignalColors.contains(rawColor);
			final boolean currentlyBlocked = currentlyBlockedSignalColors.contains(rawColor);
			final boolean shouldFlash = preBlocked || currentlyBlocked;
			final int color = shouldFlash ? MainRenderer.getFlashingColor(rawColor, currentlyBlocked ? 1 : 4) : ARGB_BLACK | rawColor;
			final float u1 = width * i + 1 - width * colors.size() / 2;
			final float u2 = u1 + width;

			renderWithinRenderDistance(rail, (blockPos, x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> {
				final int light = shouldFlash ? GraphicsHolder.getDefaultLight() : LightmapTextureManager.pack(clientWorld.getLightLevel(LightType.getBlockMapped(), blockPos), clientWorld.getLightLevel(LightType.getSkyMapped(), blockPos));
				MainRenderer.scheduleRender(WOOL_TEXTURE, false, shouldFlash ? QueuedRenderLayer.EXTERIOR : QueuedRenderLayer.LIGHT, (graphicsHolder, offset) -> {
					IDrawing.drawTexture(graphicsHolder, x1, y1 + 0.125, z1, x2, y1 + 0.125 + SMALL_OFFSET, z2, x3, y2 + 0.125, z3, x4, y2 + 0.125 + SMALL_OFFSET, z4, offset, u1, 0, u2, 1, Direction.UP, color, light);
					IDrawing.drawTexture(graphicsHolder, x4, y2 + 0.125 + SMALL_OFFSET, z4, x3, y2 + 0.125, z3, x2, y1 + 0.125 + SMALL_OFFSET, z2, x1, y1 + 0.125, z1, offset, u1, 0, u2, 1, Direction.UP, color, light);
				});
			}, 1, u1 - 1, u2 - 1);
		}
	}

	private static void renderWithinRenderDistance(Rail rail, RenderRailWithBlockPos callback, double interval, float offsetRadius1, float offsetRadius2) {
		final Camera camera = MinecraftClient.getInstance().getGameRendererMapped().getCamera();
		final Vector3d cameraPosition = camera.getPos();
		final int minecraftRenderDistance = MinecraftClientHelper.getRenderDistance() * 16;
		// The setting (or the far land's distance with Far tracks: Auto) can shorten the normal pass too, so a low value also saves the near rail cost
		final int railViewBlocks = FarView.railViewBlocks();
		final int renderDistance = railViewBlocks > 0 ? Math.min(minecraftRenderDistance, railViewBlocks) : minecraftRenderDistance;

		// Leaves out the pieces RailDrawCache drew from vertex buffers, and counts the rest for the perf numbers (same type, so
		// MTR's lambda below keeps its signature)
		final RenderRailWithBlockPos pieceCallback = new CountPieces(railDrawSkip == null ? callback : new SkipCachedCells(callback, railDrawSkip));

		rail.railMath.render((x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> {
			final BlockPos blockPos = Init.newBlockPos(x1, y1 + LIGHT_REFERENCE_OFFSET, z1);
			// Minecraft does not have vertical render distance, no need to compare the Y-axis. Direct maths: this runs for
			// every piece of every visible rail, and two Vector3d allocations per piece showed up in a frame profile.
			final double differenceX = x1 - cameraPosition.getXMapped();
			final double differenceZ = z1 - cameraPosition.getZMapped();
			final double distanceToCamera = Math.sqrt(differenceX * differenceX + differenceZ * differenceZ);
			if (distanceToCamera <= renderDistance) {
				if (distanceToCamera < 32) {
					pieceCallback.renderRail(blockPos, x1, z1, x2, z2, x3, z3, x4, z4, y1, y2);
				} else if (pieceInView(camera, x1, z1, x2, z2, x3, z3, x4, z4, y1, y2)) {
					pieceCallback.renderRail(blockPos, x1, z1, x2, z2, x3, z3, x4, z4, y1, y2);
				}
			}
		}, interval, offsetRadius1, offsetRadius2);
	}

	private static void renderNode(BlockState blockState, BlockPos blockPos, BooleanSupplier shouldRender, int light) {
		if (blockState.getBlock().data instanceof BlockNode && shouldRender.getAsBoolean()) {
			final StoredMatrixTransformations storedMatrixTransformations = new StoredMatrixTransformations(blockPos.getX() + 0.5, blockPos.getY(), blockPos.getZ() + 0.5);
			storedMatrixTransformations.add(graphicsHolder -> {
				graphicsHolder.rotateYDegrees((blockState.get(new Property<>(BlockNode.FACING.data)) ? -90 : 0) + (blockState.get(new Property<>(BlockNode.IS_45.data)) ? -45 : 0) + (blockState.get(new Property<>(BlockNode.IS_22_5.data)) ? -22.5F : 0));
				graphicsHolder.scale(4, 0.5F, 0.5F);
				graphicsHolder.translate(-0.5, 0, -0.5);
			});
			MODEL_SMALL_CUBE.render(storedMatrixTransformations, light);
		}
	}

	private static void renderRailStats(BlockPos renderPos, @Nullable BlockPos otherPos, double railLength, double closerRadius, double otherRadius) {
		if (railLength > 0) {
			final String textXYZOffsetLabel = otherPos == null ? null : TranslationProvider.GUI_MTR_RAIL_XYZ_OFFSET.getString();
			final String textXYZOffset = otherPos == null ? null : String.format("(%s, %s, %s)", renderPos.getX() - otherPos.getX(), renderPos.getY() - otherPos.getY(), renderPos.getZ() - otherPos.getZ());

			final String textXZRadiusLabel;
			final String textXZRadius;
			final double roundedCloserRadius = Utilities.round(closerRadius, 3);
			final double roundedOtherRadius = Utilities.round(otherRadius, 3);
			if (roundedCloserRadius == 0 || roundedOtherRadius == 0 || roundedCloserRadius == roundedOtherRadius) {
				if (roundedCloserRadius == 0 && roundedOtherRadius == 0) {
					textXZRadiusLabel = null;
					textXZRadius = null;
				} else {
					textXZRadiusLabel = TranslationProvider.GUI_MTR_RAIL_XZ_RADIUS.getString();
					textXZRadius = String.valueOf(roundedCloserRadius == 0 ? roundedOtherRadius : roundedCloserRadius);
				}
			} else {
				textXZRadiusLabel = TranslationProvider.GUI_MTR_RAIL_XZ_RADII.getString();
				textXZRadius = String.format("%s, %s", roundedCloserRadius, roundedOtherRadius);
			}

			final String textLengthLabel = TranslationProvider.GUI_MTR_RAIL_XZ_LENGTH.getString();
			final String textLength = String.valueOf(Utilities.round(railLength, 3));

			final double textOffset = otherPos == null ? 0.5 : 1;

			MainRenderer.scheduleRender(QueuedRenderLayer.TEXT, (graphicsHolder, offset) -> {
				graphicsHolder.push();
				graphicsHolder.translate(renderPos.getX() - offset.getXMapped() + 0.5, renderPos.getY() - offset.getYMapped() + textOffset, renderPos.getZ() - offset.getZMapped() + 0.5);
				InitClient.transformToFacePlayer(graphicsHolder, renderPos.getX() + 0.5, renderPos.getY() + textOffset, renderPos.getZ() + 0.5);
				graphicsHolder.rotateZDegrees(180);
				graphicsHolder.scale(1 / 32F, 1 / 32F, -1 / 32F);
				int line = 0;
				if (otherPos != null) {
					line = renderRailStat(graphicsHolder, textXYZOffsetLabel, textXYZOffset, line);
				}
				if (textXZRadius != null) {
					line = renderRailStat(graphicsHolder, textXZRadiusLabel, textXZRadius, line);
				}
				renderRailStat(graphicsHolder, textLengthLabel, textLength, line);
				graphicsHolder.pop();
			});
		}
	}

	private static int renderRailStat(GraphicsHolder graphicsHolder, String title, String data, int line) {
		int newLine = line - 9;
		graphicsHolder.drawText(data, -GraphicsHolder.getTextWidth(data) / 2, newLine, ARGB_WHITE, true, GraphicsHolder.getDefaultLight());
		graphicsHolder.push();
		graphicsHolder.scale(0.5F, 0.5F, 0.5F);
		newLine -= 5;
		graphicsHolder.drawText(title, -GraphicsHolder.getTextWidth(title) / 2, newLine * 2, ARGB_WHITE, true, GraphicsHolder.getDefaultLight());
		graphicsHolder.pop();
		return newLine - 1;
	}

	private static ItemStack getStackInHand() {
		final ClientPlayerEntity clientPlayerEntity = MinecraftClient.getInstance().getPlayerMapped();
		if (clientPlayerEntity != null) {
			try {
				return clientPlayerEntity.getStackInHand(clientPlayerEntity.getActiveHand());
			} catch (Exception ignored) {
			}
		}
		return ItemStack.getEmptyMapped();
	}

	// The rail LOD code below comes after every MTR 4.0.5 method: add-ons hook its numbered lambdas (lambda$renderRailStandard$16 and so on)

	/**
	 * Rail LOD (ported from Aurelia Transit Utilities 1.4.0). Returns true when the piece was drawn simplified or skipped on purpose and the full 3D piece must not be drawn.
	 */
	private static boolean renderRailLodPiece(ClientWorld clientWorld, RailResource railResource, boolean flip, boolean[] renderType, BlockPos blockPos, double x1, double z1, double x3, double z3, double y1, double y2) {
		final boolean cheapShadowPass = Config.getClient().getCheapShadows() && MainRenderer.renderingShadows();
		final int simpleChunks = Config.getClient().getRailLod() ? Config.getClient().getRailSimpleChunks() : 0;
		final int farChunks = Config.getClient().getRailLod() ? Config.getClient().getRailFarChunks() : 0;
		if (simpleChunks <= 0 && farChunks <= 0 && !cheapShadowPass) {
			return false;
		}
		final Vector3d cameraPosition = MinecraftClient.getInstance().getGameRendererMapped().getCamera().getPos();
		final RailLod.Tier tier = RailLod.tier(Math.hypot(x1 - cameraPosition.getXMapped(), z1 - cameraPosition.getZMapped()), simpleChunks, farChunks, cheapShadowPass);
		if (tier == RailLod.Tier.FULL) {
			return false;
		}
		final OptimizedModelWrapper optimizedModel = railResource.getOptimizedModel();
		final float height = optimizedModel == null ? Float.NaN : optimizedModel.getHeight();
		if (Float.isNaN(height)) {
			// Not loaded yet (or not an OBJ model): leave it to the full path
			return false;
		}
		final boolean tall = RailLod.isTall(height);
		if (tier == RailLod.Tier.SIMPLE) {
			if (tall) {
				return false;
			}
			renderRailLodStrip(clientWorld, blockPos, x1, z1, x3, z3, y1, y2);
			return true;
		}
		final double interval = railResource.getRepeatInterval();
		final int step = RailLod.farStep(interval, tall);
		if (step > 1 && !RailLod.drawsFarPiece(RailLod.pieceIndex(Math.hypot(x1 - railLodStart.x, z1 - railLodStart.z), interval), step)) {
			return true;
		}
		// This piece stands for the next `step` pieces: extend it along its own direction
		final double endX = x1 + (x3 - x1) * step;
		final double endZ = z1 + (z3 - z1) * step;
		final double endY = y1 + (y2 - y1) * step;
		if (tall) {
			if (step == 1) {
				return false;
			}
			final double differenceX = endX - x1;
			final double differenceZ = endZ - z1;
			final double yaw = Math.atan2(differenceZ, differenceX);
			final double pitch = Math.atan2(endY - y1, Math.sqrt(differenceX * differenceX + differenceZ * differenceZ));
			final StoredMatrixTransformations storedMatrixTransformations = new StoredMatrixTransformations((x1 + endX) / 2, (y1 + endY) / 2 + railResource.getModelYOffset(), (z1 + endZ) / 2);
			storedMatrixTransformations.add(graphicsHolder -> {
				graphicsHolder.rotateYRadians((float) (Math.PI / 2 - yaw + (flip ? Math.PI : 0)));
				graphicsHolder.rotateXRadians((float) (Math.PI - pitch * (flip ? -1 : 1)));
				graphicsHolder.rotateZDegrees((float) ((x1 * z1) % 10) / 100);
				graphicsHolder.scale(1, 1, step);
			});
			railResource.render(storedMatrixTransformations, getRailLight(clientWorld, blockPos));
			renderType[1] = true;
		} else {
			renderRailLodStrip(clientWorld, blockPos, x1, z1, endX, endZ, y1, endY);
		}
		return true;
	}

	/**
	 * Same quads as the 2D rail in {@link #renderRailStandard(ClientWorld, Rail, float, RenderState, float, Identifier, float, float, float, float)}
	 */
	private static void renderRailLodStrip(ClientWorld clientWorld, BlockPos blockPos, double x1, double z1, double x3, double z3, double y1, double y2) {
		final double differenceX = x3 - x1;
		final double differenceZ = z3 - z1;
		final double length = Math.hypot(differenceX, differenceZ);
		if (length < 1E-6) {
			return;
		}
		final double offsetX = -differenceZ / length;
		final double offsetZ = differenceX / length;
		final double ax = x1 - offsetX, az = z1 - offsetZ;
		final double bx = x1 + offsetX, bz = z1 + offsetZ;
		final double cx = x3 + offsetX, cz = z3 + offsetZ;
		final double dx = x3 - offsetX, dz = z3 - offsetZ;
		final double yStart = y1 + 0.065625;
		final double yEnd = y2 + 0.065625;
		final float textureOffset = (((int) (x1 + z1)) % 4) * 0.25F;
		final float v1 = 0.1875F + textureOffset;
		final float v2 = 0.3125F + textureOffset;
		final int light = getRailLight(clientWorld, blockPos);
		MainRenderer.scheduleRender(RAIL_TEXTURE, false, QueuedRenderLayer.EXTERIOR, (graphicsHolder, offset) -> {
			IDrawing.drawTexture(graphicsHolder, ax, yStart, az, bx, yStart + SMALL_OFFSET, bz, cx, yEnd, cz, dx, yEnd + SMALL_OFFSET, dz, offset, 0, v1, 1, v2, Direction.UP, -1, light);
			IDrawing.drawTexture(graphicsHolder, bx, yStart + SMALL_OFFSET, bz, ax, yStart, az, dx, yEnd + SMALL_OFFSET, dz, cx, yEnd, cz, offset, 0, v1, 1, v2, Direction.UP, -1, light);
		});
	}

	private static int getRailLight(ClientWorld clientWorld, BlockPos blockPos) {
		return LightmapTextureManager.pack(clientWorld.getLightLevel(LightType.getBlockMapped(), blockPos), clientWorld.getLightLevel(LightType.getSkyMapped(), blockPos));
	}

	private enum RenderState {
		NORMAL(false), COLORED(true), FLASHING(true);

		private final boolean hasColor;

		RenderState(boolean hasColor) {
			this.hasColor = hasColor;
		}
	}

	@FunctionalInterface
	private interface RenderRailWithBlockPos {
		void renderRail(BlockPos blockPos, double x1, double z1, double x2, double z2, double x3, double z3, double x4, double z4, double y1, double y2);
	}

	/** A rail piece callback that leaves out the cells {@link RailDrawCache} drew. A class, not a lambda, so MTR's lambdas keep their numbers. */
	private static final class SkipCachedCells implements RenderRailWithBlockPos {

		private final RenderRailWithBlockPos callback;
		private final RailCellSkip skip;

		private SkipCachedCells(RenderRailWithBlockPos callback, RailCellSkip skip) {
			this.callback = callback;
			this.skip = skip;
		}

		@Override
		public void renderRail(BlockPos blockPos, double x1, double z1, double x2, double z2, double x3, double z3, double x4, double z4, double y1, double y2) {
			if (!skip.skips(x1, z1)) {
				callback.renderRail(blockPos, x1, z1, x2, z2, x3, z3, x4, z4, y1, y2);
			}
		}
	}

	/** A whole rail outside the view ("Skip off-screen trains and tracks"); false whenever that culling does not apply. */
	private static boolean railOffScreen(MinecraftClientData.RailWrapper railWrapper) {
		return ViewCulling.railOffScreen(railWrapper.startVector.x, railWrapper.startVector.y, railWrapper.startVector.z, railWrapper.endVector.x, railWrapper.endVector.y, railWrapper.endVector.z);
	}

	/** Whether a rail comes near enough to a flashing one to lie under it. */
	private static boolean mayTouchFlashingRail(Rail rail) {
		for (int i = 0; i < FLASHING_RAILS.size(); i++) {
			final RailMath flashing = FLASHING_RAILS.get(i).railMath;
			final RailMath railMath = rail.railMath;
			if (railMath.minX <= flashing.maxX + 1 && railMath.maxX + 1 >= flashing.minX && railMath.minZ <= flashing.maxZ + 1 && railMath.maxZ + 1 >= flashing.minZ && railMath.minY <= flashing.maxY + 1 && railMath.maxY + 1 >= flashing.minY) {
				return true;
			}
		}
		return false;
	}

	/** Takes the rails wholly outside the view out of the list; does nothing when that culling does not apply. */
	private static void dropOffScreenRails(ObjectArrayList<Rail> rails) {
		if (!ViewCulling.active()) {
			return;
		}
		for (int i = rails.size() - 1; i >= 0; i--) {
			final Rail rail = rails.get(i);
			if (ViewCulling.railOffScreen(rail.railMath.minX, rail.railMath.minY, rail.railMath.minZ, rail.railMath.maxX, rail.railMath.maxY, rail.railMath.maxZ)) {
				rails.remove(i);
			}
		}
	}

	/**
	 * Whether a rail piece 32 blocks or more from the camera is drawn. With off-screen culling it is tested against the view
	 * frustum; otherwise (switch off, or a shadow pass) MTR's own test is kept: the piece's start is in front of the camera.
	 */
	private static boolean pieceInView(Camera camera, double x1, double z1, double x2, double z2, double x3, double z3, double x4, double z4, double y1, double y2) {
		if (railDrawSkip != null && railDrawSkip.skips(x1, z1)) {
			return false;
		}
		if (ViewCulling.active()) {
			return !ViewCulling.railPieceOffScreen(x1, z1, x2, z2, x3, z3, x4, z4, y1, y2);
		}
		final Vector3d rotatedVector = new Vector3d(x1, y1, z1).subtract(camera.getPos()).rotateY((float) Math.toRadians(camera.getYaw())).rotateX((float) Math.toRadians(camera.getPitch()));
		return rotatedVector.getZMapped() > 0;
	}

	/** Counts the rail pieces handed on for drawing ({@link MtrFrameStats#railPiece()}). */
	private static final class CountPieces implements RenderRailWithBlockPos {

		private final RenderRailWithBlockPos callback;

		private CountPieces(RenderRailWithBlockPos callback) {
			this.callback = callback;
		}

		@Override
		public void renderRail(BlockPos blockPos, double x1, double z1, double x2, double z2, double x3, double z3, double x4, double z4, double y1, double y2) {
			MtrFrameStats.INSTANCE.railPiece();
			callback.renderRail(blockPos, x1, z1, x2, z2, x3, z3, x4, z4, y1, y2);
		}
	}

	/**
	 * Rails past Minecraft's render distance up to the player's rail view distance, as flat textured quads that keep the
	 * 2D rail's width, texture and colour: no rail model is requested. The pass reaches {@link RailLod#FAR_VIEW_OVERLAP}
	 * blocks back into Minecraft's distance, so the switch to the cheap shape does not pop and the boundary has no gap.
	 * Render thread only.
	 */
	private static void renderFarRails(boolean holdingRailRelated) {
		final Client client = Config.getClient();
		// With Far tracks: Auto and a far land mod, the far land's distance (at most FarView.MAX_BLOCKS); else the slider
		final int railViewChunks = FarView.railViewChunks();
		if (!client.getFarDetail() || railViewChunks <= 0 || MainRenderer.renderingShadows()) {
			return;
		}
		final int minecraftChunks = MinecraftClientHelper.getRenderDistance();
		if (railViewChunks <= minecraftChunks) {
			return;
		}
		final ClientWorld clientWorld = MinecraftClient.getInstance().getWorldMapped();
		if (clientWorld == null) {
			return;
		}
		final Camera camera = MinecraftClient.getInstance().getGameRendererMapped().getCamera();
		final Vector3d cameraPosition = camera.getPos();
		final double yawRadians = Math.toRadians(camera.getYaw());
		final double forwardX = -Math.sin(yawRadians);
		final double forwardZ = Math.cos(yawRadians);
		final double nearDistance = minecraftChunks * 16.0 - RailLod.FAR_VIEW_OVERLAP;
		final double farDistance = railViewChunks * 16.0;
		// Far pieces can be outside the loaded chunks, where there is no light data; use the camera's light there
		final int cameraLight = getRailLight(clientWorld, Init.newBlockPos(cameraPosition.getXMapped(), cameraPosition.getYMapped(), cameraPosition.getZMapped()));
		final ObjectArrayList<Rail> farRails = new ObjectArrayList<>();
		final DoubleArrayList farRailNearest = new DoubleArrayList();
		final BooleanArrayList farRailOnScreen = new BooleanArrayList();
		MinecraftClientData.getInstance().railWrapperList.values().forEach(railWrapper -> {
			final double nearest = RailLod.boxDistance(cameraPosition.getXMapped(), cameraPosition.getZMapped(), railWrapper.startVector.x, railWrapper.startVector.z, railWrapper.endVector.x, railWrapper.endVector.z);
			final double farthest = RailLod.farthestBoxDistance(cameraPosition.getXMapped(), cameraPosition.getZMapped(), railWrapper.startVector.x, railWrapper.startVector.z, railWrapper.endVector.x, railWrapper.endVector.z);
			// Off-screen rails are kept too: the cache stores whole areas, so turning the camera does not change what an area holds
			if (nearest <= farDistance && farthest > nearDistance) {
				farRails.add(railWrapper.getRail());
				farRailNearest.add(nearest);
				farRailOnScreen.add(!railOffScreen(railWrapper));
			}
		});
		// Coloured rails (while a rail-related item is held) stay on the per-frame path
		final boolean cached = !holdingRailRelated && FarRailDrawCache.begin(clientWorld, cameraPosition, forwardX, forwardZ, minecraftChunks, nearDistance, farDistance, cameraLight);
		final ObjectArrayList<Rail> drawnRails = new ObjectArrayList<>();
		final ObjectArrayList<FarRailDrawCache.Strip> drawnStrips = new ObjectArrayList<>();
		final DoubleArrayList drawnIntervals = new DoubleArrayList();
		for (int i = 0; i < farRails.size(); i++) {
			final Rail rail = farRails.get(i);
			final boolean onScreen = farRailOnScreen.getBoolean(i);
			if (!RailLod.drawnInFarView(!rail.getStyles().isEmpty(), holdingRailRelated) || !onScreen && !cached) {
				continue;
			}
			final Identifier texture;
			final float halfWidth;
			final float yOffset;
			final float u1;
			final float v1;
			final float u2;
			final float v2;
			final boolean scrollV;
			// Same width, texture and vertical offset as the 2D rail each transport mode falls back to
			switch (rail.getTransportMode()) {
				case CABLE_CAR:
					texture = METAL_TEXTURE;
					halfWidth = 0.25F;
					yOffset = 0.25F + SMALL_OFFSET;
					u1 = 0.25F;
					v1 = 0;
					u2 = 0.75F;
					v2 = 1;
					scrollV = false;
					break;
				case AIRPLANE:
					texture = IRON_BLOCK_TEXTURE;
					halfWidth = 0.25F;
					yOffset = 0.0625F + SMALL_OFFSET;
					u1 = 0.25F;
					v1 = 0;
					u2 = 0.75F;
					v2 = 1;
					scrollV = false;
					break;
				case BOAT:
					texture = RAIL_TEXTURE;
					halfWidth = 0.5F;
					yOffset = 0.065625F;
					u1 = 0;
					v1 = 0.1875F;
					u2 = 1;
					v2 = 0.3125F;
					scrollV = true;
					break;
				default:
					texture = RAIL_TEXTURE;
					halfWidth = 1;
					yOffset = 0.065625F;
					u1 = 0;
					v1 = 0.1875F;
					u2 = 1;
					v2 = 0.3125F;
					scrollV = true;
			}
			// Past the old far limit (64 chunks) a rail is drawn with wider spacing: at that distance a piece is a few pixels
			final double interval = farRailNearest.getDouble(i) > FarView.OLD_MAX_BLOCKS ? RailLod.FAR_VIEW_INTERVAL_BEYOND : RailLod.FAR_VIEW_INTERVAL;
			final FarRailDrawCache.Strip strip = new FarRailDrawCache.Strip(texture, halfWidth, yOffset + (double) FAR_VIEW_Y_OFFSET, u1, v1, u2, v2, scrollV);
			if (cached) {
				FarRailDrawCache.offer(rail, interval, strip);
			}
			if (!onScreen) {
				continue;
			}
			drawnRails.add(rail);
			drawnStrips.add(strip);
			drawnIntervals.add(interval);
		}

		// What the cache draws from its buffers (or knows is not drawn) is left out of the per-frame drawing
		final FarRailDrawCache.Frame cacheFrame = cached ? FarRailDrawCache.finish() : null;
		for (int i = 0; i < drawnRails.size(); i++) {
			final Rail rail = drawnRails.get(i);
			if (cacheFrame != null && cacheFrame.skipsAll(rail)) {
				continue;
			}
			final FarRailDrawCache.Strip strip = drawnStrips.get(i);
			final double interval = drawnIntervals.getDouble(i);
			MainRenderer.scheduleRender(strip.texture(), false, QueuedRenderLayer.EXTERIOR, (graphicsHolder, offset) -> renderFarRailPieces(graphicsHolder, offset, clientWorld, rail, cameraPosition, forwardX, forwardZ, cameraLight, minecraftChunks, railViewChunks, strip, holdingRailRelated, interval, cacheFrame));
		}
	}

	private static void renderFarRailPieces(GraphicsHolder graphicsHolder, Vector3d offset, ClientWorld clientWorld, Rail rail, Vector3d cameraPosition, double forwardX, double forwardZ, int cameraLight, int minecraftChunks, int railViewChunks, FarRailDrawCache.Strip strip, boolean holdingRailRelated, double interval, @Nullable FarRailDrawCache.Frame cacheFrame) {
		final int color = holdingRailRelated ? RailType.getRailColor(rail) : ARGB_WHITE;
		final float u1 = strip.u1();
		final float u2 = strip.u2();
		rail.railMath.render((x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> {
			if (cacheFrame != null && cacheFrame.skips(x1, z1)) {
				return;
			}
			final double differenceX = x1 - cameraPosition.getXMapped();
			final double differenceZ = z1 - cameraPosition.getZMapped();
			if (differenceX * forwardX + differenceZ * forwardZ > 0 && RailLod.inFarView(Math.sqrt(differenceX * differenceX + differenceZ * differenceZ), minecraftChunks, railViewChunks, true, RailLod.FAR_VIEW_OVERLAP)) {
				final float textureOffset = strip.scrollV() ? Math.floorMod((int) (x1 + z1), 4) * 0.25F : 0;
				final float vStart = strip.v1() + textureOffset;
				final float vEnd = strip.v2() + textureOffset;
				final double yStart = y1 + strip.yOffset();
				final double yEnd = y2 + strip.yOffset();
				final BlockPos blockPos = Init.newBlockPos(x1, y1 + LIGHT_REFERENCE_OFFSET, z1);
				MtrFrameStats.INSTANCE.railPiece();
				final int light = clientWorld.getChunkManager().isChunkLoaded(blockPos.getX() >> 4, blockPos.getZ() >> 4) ? getRailLight(clientWorld, blockPos) : cameraLight;
				IDrawing.drawTexture(graphicsHolder, x1, yStart, z1, x2, yStart + SMALL_OFFSET, z2, x3, yEnd, z3, x4, yEnd + SMALL_OFFSET, z4, offset, u1, vStart, u2, vEnd, Direction.UP, color, light);
				IDrawing.drawTexture(graphicsHolder, x2, yStart + SMALL_OFFSET, z2, x1, yStart, z1, x4, yEnd + SMALL_OFFSET, z4, x3, yEnd, z3, offset, u1, vStart, u2, vEnd, Direction.UP, color, light);
			}
		}, interval, -strip.halfWidth(), strip.halfWidth());
	}

	/** The node at {@code pos}: the loaded block when it is a node; while its chunk is not loaded, the node remembered there. */
	private static BlockState rememberedNode(BlockPos pos, BlockState loaded, boolean chunkLoaded) {
		if (loaded.getBlock().data instanceof BlockNode) {
			rememberedNodePos = pos.asLong();
			rememberedNodeState = loaded;
			return loaded;
		}
		if (chunkLoaded) {
			// broken or replaced
			rememberedNodeState = null;
		}
		return rememberedNodePos == pos.asLong() && rememberedNodeState != null && loaded.isAir() ? rememberedNodeState : loaded;
	}
}
