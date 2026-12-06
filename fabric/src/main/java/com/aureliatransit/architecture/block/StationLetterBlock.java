package com.aureliatransit.architecture.block;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.station.LetterGlyphs;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.StringIdentifiable;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import static com.aureliatransit.architecture.util.Shapes.box;

/**
 * One raised letter for a station's name on its facade, fixed flat to the wall like the letters on a British station front.
 * One block carries every character as its {@link #LETTER} state; the brush steps to the next one, sneaking to the one
 * before. The glyphs are Alphaes Letters' (Apache License 2.0, Copyright 2022, Ortodontalio), see {@link LetterGlyphs}.
 * No block entity and no ticking: the letter is a block state and a static model.
 */
public class StationLetterBlock extends FacingShapedBlock {

	public static final EnumProperty<Letter> LETTER = EnumProperty.of("letter", Letter.class);

	private static final String MESSAGE = "message." + AureliaTransitArchitecture.MOD_ID + ".station_letter";

	public StationLetterBlock(Settings settings) {
		super(settings, Placement.TOWARD_PLAYER, box(1, 1, 14, 15, 14, 16));
		setDefaultState(getDefaultState().with(LETTER, Letter.A));
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
		super.appendProperties(builder);
		builder.add(LETTER);
	}

	@Override
	public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
		if (hand != Hand.MAIN_HAND || !MtrBrush.held(player, hand) || !player.canModifyBlocks()) {
			return ActionResult.PASS;
		}
		if (!world.isClient) {
			final Letter[] all = Letter.values();
			final Letter letter = all[Math.floorMod(state.get(LETTER).ordinal() + (player.isSneaking() ? -1 : 1), all.length)];
			world.setBlockState(pos, state.with(LETTER, letter), Block.NOTIFY_ALL);
			player.sendMessage(Text.translatable(MESSAGE, LetterGlyphs.shown(letter.asString())), true);
		}
		return ActionResult.success(world.isClient);
	}

	/** The characters, named by {@link LetterGlyphs#NAMES} in the same order. */
	public enum Letter implements StringIdentifiable {
		A, B, C, D, E, F, G, H, I, J, K, L, M, N, O, P, Q, R, S, T, U, V, W, X, Y, Z,
		DIGIT_0, DIGIT_1, DIGIT_2, DIGIT_3, DIGIT_4, DIGIT_5, DIGIT_6, DIGIT_7, DIGIT_8, DIGIT_9,
		APOSTROPHE, DASH, DOT, AMPERSAND;

		static {
			if (values().length != LetterGlyphs.NAMES.size()) {
				throw new IllegalStateException("station letters: " + values().length + " states, " + LetterGlyphs.NAMES.size() + " glyphs");
			}
		}

		@Override
		public String asString() {
			return LetterGlyphs.NAMES.get(ordinal());
		}
	}
}
