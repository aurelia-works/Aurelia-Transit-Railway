package com.aureliatransit.architecture.registry;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.block.DeparturesBoardBlock;
import com.aureliatransit.architecture.block.FacingShapedBlock;
import com.aureliatransit.architecture.block.JetBridgeBlock;
import com.aureliatransit.architecture.block.JetBridgeDeckBlock;
import com.aureliatransit.architecture.block.JoiningSeatBlock;
import com.aureliatransit.architecture.block.Placement;
import com.aureliatransit.architecture.block.QueuePostBlock;
import com.aureliatransit.architecture.block.ShapedBlock;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.util.shape.VoxelShape;

import static com.aureliatransit.architecture.util.Shapes.box;
import static com.aureliatransit.architecture.util.Shapes.union;

/**
 * Airport blocks. The departures board and the jet bridge have block entities: the board's rows and the bridge's tunnel
 * are drawn on the client. Everything else is static. The airport generator ({@code PlanAirport}) builds with them.
 */
public final class AirportBlocks {

	private static final String TIP = "tooltip." + AureliaTransitArchitecture.MOD_ID + ".";
	private static final String TIP_GROUND_LIGHT = TIP + "airport_ground_light";
	private static final String TIP_FACES_YOU = TIP + "faces_you";
	private static final String TIP_POINTS_AWAY = TIP + "points_away";
	private static final String TIP_SIT = TIP + "sit";

	/** A check-in counter (front, the passengers' side, facing north) with a screen on a post at its back. */
	private static final VoxelShape DESK = union(box(0, 0, 4, 16, 10, 16), box(7, 10, 13, 9, 14, 15), box(3, 14, 12, 13, 20, 16));
	private static final VoxelShape DESK_COLLISION = box(0, 0, 4, 16, 16, 16);
	private static final VoxelShape BELT = box(0, 0, 0, 16, 7, 16);
	/** A board fixed to a wall or column behind it (south), its face to the north. */
	private static final VoxelShape BOARD = box(0, 2, 13, 16, 14, 16);
	/** The retracted cab: a block at the end of the walkway, facing the aircraft. */
	private static final VoxelShape CAB = box(2, 0, 0, 14, 16, 16);
	/** A windsock on top of its post: the post's head, the swivel and the cone blowing north. */
	private static final VoxelShape SOCK = union(box(7, 0, 12, 9, 15, 14.5), box(4.5, 8, 0, 11.5, 15.5, 12.5));
	private static final VoxelShape FLOODLIGHT = union(box(7, 0, 7, 9, 8, 9), box(2, 8, 2, 14, 16, 14));
	/** A raised edge lamp, about 0.45 m: a short frangible stand, then the lamp housing and its dome lens. */
	private static final VoxelShape EDGE_LAMP = union(box(6.5, 0, 6.5, 9.5, 3.25, 9.5), box(6, 3.25, 6, 10, 7.25, 10));
	/** A walk-through arch, two blocks high: its posts block, the way through between them is open. */
	private static final VoxelShape ARCH = union(box(0, 0, 5, 3, 16, 11), box(13, 0, 5, 16, 16, 11));
	/** The scanner's tunnel along its facing, a belt through it; solid to walk into. */
	private static final VoxelShape SCANNER = box(0, 0, 0, 16, 16, 16);
	private static final VoxelShape TABLE = union(box(0, 13, 1, 16, 14.5, 15), box(1, 0, 3, 15, 13, 13));
	private static final VoxelShape KIOSK = union(box(5, 0, 6, 11, 12, 11), box(2, 12, 4, 14, 16, 12));
	private static final VoxelShape KIOSK_COLLISION = box(2, 0, 4, 14, 16, 12);
	private static final VoxelShape DROP = union(box(0, 0, 0, 16, 7, 11), box(3, 0, 10, 13, 16, 15));
	private static final VoxelShape CAROUSEL = box(0, 0, 0, 16, 7, 16);
	private static final VoxelShape PODIUM = union(box(1, 0, 4, 15, 15, 14), box(4, 15, 11, 12, 16, 13));
	private static final VoxelShape TROLLEY = union(box(3, 0, 1, 13, 2.5, 15), box(3, 2.5, 13, 13, 9, 14), box(2, 9, 1.5, 14, 15, 2.5));
	private static final VoxelShape SEAT = union(box(0, 4.5, 3.5, 16, 8, 12), box(1, 8, 10.5, 15, 15, 12), box(1, 0, 6.5, 15, 4.5, 8.5));
	private static final VoxelShape SEAT_COLLISION = box(0, 0, 3.5, 16, 8, 12);

	public static final Block RUNWAY_EDGE_LIGHT = ModBlocks.register("runway_edge_light", BlockFamily.AIRPORT, RenderKind.SOLID,
			new Block(ModBlocks.paving(MapColor.BLACK).luminance(state -> 15)), TIP_GROUND_LIGHT);
	public static final Block RUNWAY_THRESHOLD_LIGHT = ModBlocks.register("runway_threshold_light", BlockFamily.AIRPORT, RenderKind.SOLID,
			new Block(ModBlocks.paving(MapColor.BLACK).luminance(state -> 15)), TIP_GROUND_LIGHT);
	/** The red row across a runway's far end, flush like the threshold row; a lit redstone lamp went dark on the first update. */
	public static final Block RUNWAY_END_LIGHT = ModBlocks.register("runway_end_light", BlockFamily.AIRPORT, RenderKind.SOLID,
			new Block(ModBlocks.paving(MapColor.BLACK).luminance(state -> 15)), TIP_GROUND_LIGHT);
	/**
	 * A full-size runway's in-pavement centreline light, white (also the touchdown zone's barrettes and an approach light where it
	 * crosses pavement), and its red twin for the centreline's end zones and the CAT II/III side barrettes.
	 */
	public static final Block RUNWAY_CENTRELINE_LIGHT = ModBlocks.register("runway_centreline_light", BlockFamily.AIRPORT, RenderKind.SOLID,
			new Block(ModBlocks.paving(MapColor.BLACK).luminance(state -> 15)), TIP_GROUND_LIGHT);
	public static final Block RUNWAY_CENTRELINE_LIGHT_RED = ModBlocks.register("runway_centreline_light_red", BlockFamily.AIRPORT, RenderKind.SOLID,
			new Block(ModBlocks.paving(MapColor.BLACK).luminance(state -> 15)), TIP_GROUND_LIGHT);
	public static final Block TAXIWAY_EDGE_LIGHT = ModBlocks.register("taxiway_edge_light", BlockFamily.AIRPORT, RenderKind.SOLID,
			new Block(ModBlocks.paving(MapColor.GRAY).luminance(state -> 12)), TIP_GROUND_LIGHT);
	/** The runway's white edge light as it stands at a real airport: a lamp on a short post beside the pavement's edge. */
	public static final Block RUNWAY_EDGE_LAMP = ModBlocks.register("runway_edge_lamp", BlockFamily.AIRPORT, RenderKind.SOLID,
			new ShapedBlock(ModBlocks.metal().luminance(state -> 15), EDGE_LAMP));
	/** The taxiway's blue edge light on its post. */
	public static final Block TAXIWAY_EDGE_LAMP = ModBlocks.register("taxiway_edge_lamp", BlockFamily.AIRPORT, RenderKind.SOLID,
			new ShapedBlock(ModBlocks.metal().luminance(state -> 12), EDGE_LAMP));
	public static final Block APRON_FLOODLIGHT = ModBlocks.register("apron_floodlight", BlockFamily.AIRPORT, RenderKind.SOLID,
			new ShapedBlock(ModBlocks.metal().luminance(state -> 15), FLOODLIGHT));
	public static final Block CHECK_IN_DESK = ModBlocks.register("check_in_desk", BlockFamily.AIRPORT, RenderKind.CUTOUT,
			new FacingShapedBlock(ModBlocks.metal().luminance(state -> 4), Placement.TOWARD_PLAYER, DESK, DESK_COLLISION));
	public static final Block BAGGAGE_BELT = ModBlocks.register("baggage_belt", BlockFamily.AIRPORT, RenderKind.SOLID,
			new ShapedBlock(ModBlocks.metal(), BELT));
	public static final Block DEPARTURES_BOARD = ModBlocks.register("departures_board", BlockFamily.AIRPORT, RenderKind.CUTOUT,
			new DeparturesBoardBlock(ModBlocks.metal().luminance(state -> 10), Placement.TOWARD_PLAYER, BOARD), TIP + "departures_board");
	public static final Block JET_BRIDGE = ModBlocks.register("jet_bridge", BlockFamily.AIRPORT, RenderKind.SOLID,
			new JetBridgeBlock(ModBlocks.metal(), Placement.AWAY_FROM_PLAYER, CAB), TIP + "jet_bridge");
	/** Laid and lifted by a docked jet bridge, never by hand: no item, unbreakable, invisible. */
	public static final Block JET_BRIDGE_DECK = ModBlocks.registerWithoutItem("jet_bridge_deck",
			new JetBridgeDeckBlock(AbstractBlock.Settings.create().strength(-1f, 3600000f).dropsNothing().noBlockBreakParticles().nonOpaque()
					.allowsSpawning((state, world, pos, type) -> false).pistonBehavior(PistonBehavior.BLOCK)));
	public static final Block WINDSOCK = ModBlocks.register("windsock", BlockFamily.AIRPORT, RenderKind.CUTOUT,
			new FacingShapedBlock(ModBlocks.metal(), Placement.AWAY_FROM_PLAYER, SOCK));
	public static final Block TERMINAL_TERRAZZO = ModBlocks.register("terminal_terrazzo", BlockFamily.AIRPORT, RenderKind.SOLID,
			new Block(ModBlocks.paving(MapColor.OFF_WHITE)));
	public static final Block SECURITY_ARCH = ModBlocks.register("security_arch", BlockFamily.AIRPORT, RenderKind.CUTOUT,
			new FacingShapedBlock(ModBlocks.metal().nonOpaque(), Placement.AWAY_FROM_PLAYER, ARCH), TIP_POINTS_AWAY);
	public static final Block XRAY_SCANNER = ModBlocks.register("xray_scanner", BlockFamily.AIRPORT, RenderKind.CUTOUT,
			new FacingShapedBlock(ModBlocks.metal(), Placement.AWAY_FROM_PLAYER, SCANNER), TIP_POINTS_AWAY);
	public static final Block SECURITY_DESK = ModBlocks.register("security_desk", BlockFamily.AIRPORT, RenderKind.SOLID,
			new ShapedBlock(ModBlocks.metal(), TABLE));
	public static final Block QUEUE_POST = ModBlocks.register("queue_post", BlockFamily.AIRPORT, RenderKind.CUTOUT,
			new QueuePostBlock(ModBlocks.metal().nonOpaque()));
	public static final Block SELF_CHECK_IN_KIOSK = ModBlocks.register("self_check_in_kiosk", BlockFamily.AIRPORT, RenderKind.CUTOUT,
			new FacingShapedBlock(ModBlocks.metal().luminance(state -> 6), Placement.TOWARD_PLAYER, KIOSK, KIOSK_COLLISION), TIP_FACES_YOU);
	public static final Block BAG_DROP = ModBlocks.register("bag_drop", BlockFamily.AIRPORT, RenderKind.CUTOUT,
			new FacingShapedBlock(ModBlocks.metal().luminance(state -> 4), Placement.TOWARD_PLAYER, DROP), TIP_FACES_YOU);
	public static final Block BAGGAGE_CAROUSEL = ModBlocks.register("baggage_carousel", BlockFamily.AIRPORT, RenderKind.SOLID,
			new FacingShapedBlock(ModBlocks.metal(), Placement.TOWARD_PLAYER, CAROUSEL), TIP_FACES_YOU);
	public static final Block BAGGAGE_CAROUSEL_CORNER = ModBlocks.register("baggage_carousel_corner", BlockFamily.AIRPORT, RenderKind.SOLID,
			new FacingShapedBlock(ModBlocks.metal(), Placement.TOWARD_PLAYER, CAROUSEL), TIP_FACES_YOU);
	public static final Block GATE_DESK = ModBlocks.register("gate_desk", BlockFamily.AIRPORT, RenderKind.CUTOUT,
			new FacingShapedBlock(ModBlocks.metal().luminance(state -> 4), Placement.TOWARD_PLAYER, PODIUM), TIP_FACES_YOU);
	public static final Block LUGGAGE_TROLLEY = ModBlocks.register("luggage_trolley", BlockFamily.AIRPORT, RenderKind.CUTOUT,
			new FacingShapedBlock(ModBlocks.metal().nonOpaque(), Placement.TOWARD_PLAYER, TROLLEY), TIP_FACES_YOU);
	public static final Block AIRPORT_SEAT = ModBlocks.register("airport_seat", BlockFamily.AIRPORT, RenderKind.CUTOUT,
			new JoiningSeatBlock(ModBlocks.metal().nonOpaque(), Placement.TOWARD_PLAYER, SEAT, SEAT_COLLISION, 1, 8, 7, true), TIP_FACES_YOU, TIP_SIT);

	private AirportBlocks() {
	}

	public static void init() {
		// Class loading registers everything above.
	}
}
