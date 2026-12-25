package com.aureliatransit.architecture.client.timetable;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.timetable.PocketSheet;
import com.aureliatransit.architecture.timetable.PocketTimetableItem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The printed sheet: a paper page in the window, its title on the station board. Long sheets scroll.
 */
public final class PocketTimetableScreen extends AureliaFrame {

	private static final int PAPER = 0xFFF4EFE4;
	private static final int INK = 0xFF1C1A17;
	private static final int FAINT_INK = 0xFF7A6B4C;

	private final PocketSheet.Sheet sheet;

	public PocketTimetableScreen(ItemStack stack) {
		super(Text.translatable("item." + AureliaTransitArchitecture.MOD_ID + ".pocket_timetable"), null);
		this.sheet = PocketTimetableItem.read(stack);
	}

	@Override
	protected Text board() {
		return sheet.title().isEmpty() ? title : Text.literal(sheet.title());
	}

	@Override
	protected int maxWidth() {
		return 260;
	}

	@Override
	protected int maxHeight() {
		// as tall as the sheet, so a short one has no empty paper
		return Math.max(130, 100 + sheet.lines().size() * 14);
	}

	@Override
	protected void build() {
		final List<Option> rows = new ArrayList<>();
		rows.add(Option.info(() -> Text.translatable("screen." + AureliaTransitArchitecture.MOD_ID + ".pocket_" + sheet.kind().name().toLowerCase(Locale.ROOT))).colour(FAINT_INK));
		for (final String line : sheet.lines()) {
			rows.add(Option.info(() -> Text.literal(line)).colour(INK));
		}
		addDrawableChild(new OptionList(body, accent()).face(PAPER).set(rows));
	}

	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		context.fill(body.x(), body.y(), body.right(), body.bottom(), PAPER);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
