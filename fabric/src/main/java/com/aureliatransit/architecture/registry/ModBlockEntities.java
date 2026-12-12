package com.aureliatransit.architecture.registry;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.block.ClockBlock;
import com.aureliatransit.architecture.block.DeparturesBoardBlock;
import com.aureliatransit.architecture.block.HologramClockBlock;
import com.aureliatransit.architecture.block.InfoDisplayBlock;
import com.aureliatransit.architecture.block.JetBridgeBlock;
import com.aureliatransit.architecture.block.TextSignBlock;
import com.aureliatransit.architecture.block.entity.BridgeMemberBlockEntity;
import com.aureliatransit.architecture.block.entity.ClockBlockEntity;
import com.aureliatransit.architecture.block.entity.DeparturesBoardBlockEntity;
import com.aureliatransit.architecture.block.entity.HologramClockBlockEntity;
import com.aureliatransit.architecture.block.entity.InfoDisplayBlockEntity;
import com.aureliatransit.architecture.block.entity.JetBridgeBlockEntity;
import com.aureliatransit.architecture.block.elevated.TrainEdgeBlock;
import com.aureliatransit.architecture.block.entity.TextSignBlockEntity;
import com.aureliatransit.architecture.block.entity.TrainEdgeBlockEntity;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;

import java.util.function.Predicate;

public final class ModBlockEntities {

	public static final BlockEntityType<TextSignBlockEntity> TEXT_SIGN = Registry.register(
			Registries.BLOCK_ENTITY_TYPE,
			AureliaTransitArchitecture.id("text_sign"),
			BlockEntityType.Builder.create(TextSignBlockEntity::new, blocks(block -> block instanceof TextSignBlock)).build(null)
	);

	public static final BlockEntityType<InfoDisplayBlockEntity> INFO_DISPLAY = Registry.register(
			Registries.BLOCK_ENTITY_TYPE,
			AureliaTransitArchitecture.id("info_display"),
			BlockEntityType.Builder.create(InfoDisplayBlockEntity::new, blocks(block -> block instanceof InfoDisplayBlock)).build(null)
	);

	public static final BlockEntityType<ClockBlockEntity> CLOCK = Registry.register(
			Registries.BLOCK_ENTITY_TYPE,
			AureliaTransitArchitecture.id("clock"),
			BlockEntityType.Builder.create(ClockBlockEntity::new, blocks(block -> block instanceof ClockBlock)).build(null)
	);

	public static final BlockEntityType<HologramClockBlockEntity> HOLOGRAM_CLOCK = Registry.register(
			Registries.BLOCK_ENTITY_TYPE,
			AureliaTransitArchitecture.id("hologram_clock"),
			BlockEntityType.Builder.create(HologramClockBlockEntity::new, blocks(block -> block instanceof HologramClockBlock)).build(null)
	);

	public static final BlockEntityType<JetBridgeBlockEntity> JET_BRIDGE = Registry.register(
			Registries.BLOCK_ENTITY_TYPE,
			AureliaTransitArchitecture.id("jet_bridge"),
			BlockEntityType.Builder.create(JetBridgeBlockEntity::new, blocks(block -> block instanceof JetBridgeBlock)).build(null)
	);

	public static final BlockEntityType<DeparturesBoardBlockEntity> DEPARTURES_BOARD = Registry.register(
			Registries.BLOCK_ENTITY_TYPE,
			AureliaTransitArchitecture.id("departures_board"),
			BlockEntityType.Builder.create(DeparturesBoardBlockEntity::new, blocks(block -> block instanceof DeparturesBoardBlock)).build(null)
	);

	public static final BlockEntityType<TrainEdgeBlockEntity> TRAIN_EDGE = Registry.register(
			Registries.BLOCK_ENTITY_TYPE,
			AureliaTransitArchitecture.id("train_edge"),
			BlockEntityType.Builder.create(TrainEdgeBlockEntity::new, blocks(block -> block instanceof TrainEdgeBlock)).build(null)
	);

	private ModBlockEntities() {
	}

	public static final BlockEntityType<BridgeMemberBlockEntity> BRIDGE_MEMBER = Registry.register(
			Registries.BLOCK_ENTITY_TYPE,
			AureliaTransitArchitecture.id("bridge_member"),
			// the block has no item, so it is not in ModBlocks.entries(): name it, or the type supports no block and nothing draws
			BlockEntityType.Builder.create(BridgeMemberBlockEntity::new, ElevatedBlocks.BRIDGE_MEMBER).build(null)
	);

	private static Block[] blocks(Predicate<Block> filter) {
		return ModBlocks.entries().stream().map(ModBlocks.Entry::block).filter(filter).toArray(Block[]::new);
	}

	public static void init() {
		// Class loading registers everything above.
	}
}
