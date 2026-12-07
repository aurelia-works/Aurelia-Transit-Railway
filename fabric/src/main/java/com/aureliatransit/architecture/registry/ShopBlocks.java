package com.aureliatransit.architecture.registry;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.block.FacingShapedBlock;
import com.aureliatransit.architecture.block.Placement;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.sound.BlockSoundGroup;

import static com.aureliatransit.architecture.util.Shapes.box;
import static com.aureliatransit.architecture.util.Shapes.union;

/**
 * The fittings of the station generator's shop units, in place of the barrels, hay bales and concrete they used to be:
 * a shelf unit for each kind of shop, a lit fascia in each shop colour and a wash basin for the toilets. All static
 * models; nothing ticks. The textures and models are drawn by {@code tools/shop_units.py}.
 */
public final class ShopBlocks {

	private static final String TIP = "tooltip." + AureliaTransitArchitecture.MOD_ID + ".";
	private static final String PROP = TIP + "prop_only";
	private static final String FACES_YOU = TIP + "faces_you";

	/** Shelving against a shop's back wall, its stock facing the shop floor. */
	public static final Block SHOP_SHELF_COFFEE = shelf("coffee");
	public static final Block SHOP_SHELF_BAKERY = shelf("bakery");
	public static final Block SHOP_SHELF_NEWS = shelf("news");
	public static final Block SHOP_SHELF_FLOWERS = shelf("flowers");
	public static final Block SHOP_SHELF_SNACKS = shelf("snacks");
	/** A ticket office's binders and forms. */
	public static final Block SHOP_SHELF_FILES = shelf("files");

	/** The lit sign box along the top of a shop's front, under its name. */
	public static final Block SHOP_FASCIA_GREEN = fascia("green", MapColor.GREEN);
	public static final Block SHOP_FASCIA_ORANGE = fascia("orange", MapColor.ORANGE);
	public static final Block SHOP_FASCIA_BLUE = fascia("blue", MapColor.BLUE);
	public static final Block SHOP_FASCIA_PINK = fascia("pink", MapColor.PINK);
	public static final Block SHOP_FASCIA_YELLOW = fascia("yellow", MapColor.YELLOW);
	public static final Block SHOP_FASCIA_RED = fascia("red", MapColor.RED);

	/** A basin on a pedestal against the toilet wall, its tap at the back. */
	public static final Block WASH_BASIN = ModBlocks.register("wash_basin", BlockFamily.STATION_EQUIPMENT, RenderKind.CUTOUT,
			new FacingShapedBlock(AbstractBlock.Settings.create().mapColor(MapColor.WHITE).strength(1.5F, 6.0F)
					.sounds(BlockSoundGroup.STONE).nonOpaque(), Placement.TOWARD_PLAYER,
					union(box(1, 10, 5, 15, 13, 16), box(5, 0, 9, 11, 10, 15))), FACES_YOU, PROP);

	private ShopBlocks() {
	}

	private static Block shelf(String stock) {
		return ModBlocks.register("shop_shelf_" + stock, BlockFamily.STATION_EQUIPMENT, RenderKind.CUTOUT,
				new FacingShapedBlock(ModBlocks.metal(), Placement.TOWARD_PLAYER, box(0, 0, 4, 16, 16, 16)), FACES_YOU, PROP);
	}

	private static Block fascia(String colour, MapColor mapColor) {
		return ModBlocks.register("shop_fascia_" + colour, BlockFamily.STATION_EQUIPMENT, RenderKind.SOLID,
				new Block(ModBlocks.metalSolid().mapColor(mapColor)));
	}

	public static void init() {
		// Class loading registers everything above.
	}
}
