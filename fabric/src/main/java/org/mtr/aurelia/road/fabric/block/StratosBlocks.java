/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.fabric.block;

import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.block.enums.Instrument;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.mtr.aurelia.road.fabric.StratosMod;

/**
 * Stratos's own road blocks (task B-1; ADR-0044), named by material, not country: the UK set the Stratos UK palette
 * builds with. Each has an item and a place in the Stratos creative tab; they are mined with a pickaxe like stone, and
 * sound like it. Ids stay in Stratos's {@code stratos:} namespace, so its roads and palettes name them unchanged.
 *
 * <p>Map colours (which the preview draws with too) match the textures' average colours: asphalt and gullies dark grey,
 * flags, kerbs and the concrete barrier light grey, tactile paving buff (white terracotta's) or red. A lighting column's
 * parts are iron grey, its lantern lit. Traffic signals are iron grey too; a vehicle head is always lit, a pedestrian head
 * while it shows a man, a push button's WAIT panel while lit.
 * parts are iron grey, its lantern lit. Street furniture takes its own colour: a cone orange, a bollard and a bin black,
 * a lit bollard white and lit.
 * parts are iron grey, its lantern lit; a Belisha beacon's globe is lit too.
 */
public final class StratosBlocks {
    public static final LayeredBlock ASPHALT = new LayeredBlock(stone(MapColor.GRAY));
    public static final LayeredBlock FOOTWAY_FLAGS = new LayeredBlock(stone(MapColor.LIGHT_GRAY));
    public static final LayeredBlock FOOTWAY_ASPHALT = new LayeredBlock(stone(MapColor.GRAY));
    public static final KerbBlock KERB = new KerbBlock(stone(MapColor.LIGHT_GRAY));
    public static final DroppedKerbBlock DROPPED_KERB = new DroppedKerbBlock(stone(StratosBlocks::droppedKerbColour));
    public static final EdgeBlock GULLY = new EdgeBlock(stone(MapColor.GRAY));
    /** US road signs (Jah 2026-11-30; MUTCD R2-1, a public domain design) on galvanised posts; the speed is in the state. */
    public static final SignBlock.Post US_SIGN_POST = new SignBlock.Post(metal());
    public static final SpeedSignBlock US_SPEED_LIMIT = new SpeedSignBlock(metal());
    /** Precast concrete, lighter than the road; not a full block, so it neither hides nor shades the blocks around it. */
    public static final ConcreteBarrierBlock CONCRETE_BARRIER = new ConcreteBarrierBlock(stone(MapColor.LIGHT_GRAY).nonOpaque());
    public static final LightingColumnBlock LIGHTING_COLUMN = new LightingColumnBlock(steel(0));
    public static final LightingBracketBlock LIGHTING_COLUMN_BRACKET = new LightingBracketBlock(steel(0));
    public static final LightingLanternBlock LIGHTING_LANTERN = new LightingLanternBlock(steel(15));
    /** Traffic signals (traffic lights brief): a pole, the heads and push buttons on it, and the controller's cabinet. */
    public static final SignalPoleBlock SIGNAL_POLE = new SignalPoleBlock(steel(0));
    public static final TrafficSignalBlock TRAFFIC_SIGNAL = new TrafficSignalBlock(steel(0).luminance(state -> 7));
    public static final PedestrianSignalBlock PEDESTRIAN_SIGNAL = new PedestrianSignalBlock(
            steel(0).luminance(state -> state.get(SignalParts.WALK_ASPECT) == SignalParts.WalkAspect.OFF ? 0 : 5));
    public static final PushButtonBlock PUSH_BUTTON = new PushButtonBlock(steel(0).luminance(state -> state.get(PushButtonBlock.WAIT) ? 3 : 0));
    public static final SignalControllerBlock SIGNAL_CONTROLLER = new SignalControllerBlock(steel(0));
    /** The controller's block entity type, registered with the blocks. */
    public static BlockEntityType<SignalControllerBlockEntity> SIGNAL_CONTROLLER_ENTITY;
    /**
     * Street furniture (road furniture brief), each shape its model's body: a 750 mm traffic cone, a steel bollard, a lit
     * keep-left bollard (lit, as its sign is from inside), a litter bin and a bus stop flag on its pole.
     */
    public static final FurnitureBlock TRAFFIC_CONE = new FurnitureBlock(plastic(MapColor.ORANGE),
            new double[] {1, 0, 1, 15, 1.5, 15}, new double[] {4.5, 1.5, 4.5, 11.5, 12, 11.5});
    public static final FurnitureBlock BOLLARD = new FurnitureBlock(steel(0).mapColor(MapColor.BLACK), new double[] {5, 0, 5, 11, 15, 11});
    public static final LitBollardBlock LIT_BOLLARD = new LitBollardBlock(plastic(MapColor.WHITE).luminance(state -> 10),
            new double[] {3.5, 0, 4, 12.5, 19, 12});
    public static final FacingFurnitureBlock LITTER_BIN = new FacingFurnitureBlock(steel(0).mapColor(MapColor.BLACK), new double[] {3.5, 0, 3.5, 12.5, 15, 12.5});
    public static final BusStopFlagBlock BUS_STOP_FLAG = new BusStopFlagBlock(steel(0), new double[] {7, 0, 7, 9, 16, 9},
            new double[] {8, 2, 7.5, 16, 15, 8.5});
    public static final BelishaBeaconBlock BELISHA_BEACON = new BelishaBeaconBlock(steel(0).luminance(BelishaBeaconBlock::light));

    /** The blocks by name, in the creative tab's order. */
    private static final List<Named> BLOCKS = List.of(
            new Named("asphalt", ASPHALT),
            new Named("footway_flags", FOOTWAY_FLAGS),
            new Named("footway_asphalt", FOOTWAY_ASPHALT),
            new Named("kerb", KERB),
            new Named("dropped_kerb", DROPPED_KERB),
            new Named("gully", GULLY),
            new Named("us_sign_post", US_SIGN_POST),
            new Named("us_speed_limit", US_SPEED_LIMIT),
            new Named("concrete_barrier", CONCRETE_BARRIER),
            new Named("lighting_column", LIGHTING_COLUMN),
            new Named("lighting_column_bracket", LIGHTING_COLUMN_BRACKET),
            new Named("lighting_lantern", LIGHTING_LANTERN),
            new Named("signal_pole", SIGNAL_POLE),
            new Named("traffic_signal", TRAFFIC_SIGNAL),
            new Named("pedestrian_signal", PEDESTRIAN_SIGNAL),
            new Named("push_button", PUSH_BUTTON),
            new Named("signal_controller", SIGNAL_CONTROLLER),
            new Named("traffic_cone", TRAFFIC_CONE),
            new Named("bollard", BOLLARD),
            new Named("lit_bollard", LIT_BOLLARD),
            new Named("litter_bin", LITTER_BIN),
            new Named("bus_stop_flag", BUS_STOP_FLAG),
            new Named("belisha_beacon", BELISHA_BEACON));

    private record Named(String name, Block block) {
    }

    private StratosBlocks() {
    }

    /** Registers the blocks, their items and the Stratos creative tab. Called once, before the palettes are read. */
    public static void register() {
        for (Named named : BLOCKS) {
            Identifier id = new Identifier(StratosMod.MOD_ID, named.name());
            Registry.register(Registries.BLOCK, id, named.block());
            Item item = named.block() == DROPPED_KERB ? new DroppedKerbItem(DROPPED_KERB, new Item.Settings()) : new BlockItem(named.block(), new Item.Settings());
            Registry.register(Registries.ITEM, id, item);
        }
        SIGNAL_CONTROLLER_ENTITY = Registry.register(Registries.BLOCK_ENTITY_TYPE, new Identifier(StratosMod.MOD_ID, "signal_controller"),
                BlockEntityType.Builder.create(SignalControllerBlockEntity::new, SIGNAL_CONTROLLER).build(null));
        ItemGroup tab = FabricItemGroup.builder()
                .displayName(Text.translatable("itemGroup.stratos.road_blocks"))
                .icon(() -> new ItemStack(ASPHALT))
                .entries((context, entries) -> {
                    for (Named named : BLOCKS) {
                        entries.add(named.block());
                        if (named.block() == DROPPED_KERB) {
                            entries.add(DroppedKerbItem.red());
                        }
                    }
                })
                .build();
        Registry.register(Registries.ITEM_GROUP, new Identifier(StratosMod.MOD_ID, "road_blocks"), tab);
    }

    private static MapColor droppedKerbColour(BlockState state) {
        return state.get(DroppedKerbBlock.COLOUR) == TactileColour.RED ? MapColor.RED : MapColor.TERRACOTTA_WHITE;
    }

    private static AbstractBlock.Settings stone(MapColor colour) {
        return stone(state -> colour);
    }

    /** A sign or its post: thin metal, a pickaxe to drop it. */
    private static AbstractBlock.Settings metal() {
        return AbstractBlock.Settings.create().mapColor(MapColor.IRON_GRAY).requiresTool().strength(1.0F, 3.0F).sounds(BlockSoundGroup.METAL).nonOpaque();
    }

    /** Moulded plastic, a cone's or a lit bollard's shell: anything drops it, and it is soon broken. */
    private static AbstractBlock.Settings plastic(MapColor colour) {
        return AbstractBlock.Settings.create().mapColor(colour).strength(0.8F).sounds(BlockSoundGroup.WOOD).nonOpaque();
    }

    /** Like stone: a pickaxe to drop anything, its strength and sounds. */
    private static AbstractBlock.Settings stone(Function<BlockState, MapColor> colour) {
        return AbstractBlock.Settings.create()
                .mapColor(colour)
                .instrument(Instrument.BASEDRUM)
                .requiresTool()
                .strength(1.5F, 6.0F)
                .sounds(BlockSoundGroup.STONE);
    }

    /** Like a lighting column's galvanised steel: a pickaxe to drop anything, iron's strength and metal's sounds; {@code light} as a lantern gives. */
    private static AbstractBlock.Settings steel(int light) {
        return AbstractBlock.Settings.create()
                .mapColor(MapColor.IRON_GRAY)
                .requiresTool()
                .strength(5.0F, 6.0F)
                .sounds(BlockSoundGroup.METAL)
                .nonOpaque()
                .luminance(state -> light);
    }
}
