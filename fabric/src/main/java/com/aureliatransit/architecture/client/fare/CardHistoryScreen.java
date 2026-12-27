package com.aureliatransit.architecture.client.fare;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.fare.CardHistory;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.math.RotationAxis;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;

import java.util.ArrayList;
import java.util.List;

/**
 * The transit card in your hand, how much it spent today, and its journeys newest first: each tap in paired with the tap
 * out after it. The card slides in and catches the light. Scroll for older journeys.
 */
public final class CardHistoryScreen extends AureliaFrame {

	private static final String KEY = "screen." + AureliaTransitArchitecture.MOD_ID + ".card_history";
	private static final int CARD_WIDTH = 128;
	private static final int CARD_HEIGHT = 80;
	private static final int CARD_TOP = 0xFF0B3D91;
	private static final int CARD_BOTTOM = 0xFF00A3A1;
	private static final long CARD_MILLIS = 620;
	private static final long SHINE_START = 700;
	private static final long SHINE_MILLIS = 650;
	/** After this long without a tap out, a journey shows as not tapped out instead of travelling. */
	private static final long TRAVELLING_MILLIS = 3 * 3_600_000L;
	/** Below this the balance shows red: MTR's base fare is $2 plus $1 a zone, so a longer trip may not fit. */
	private static final int LOW_BALANCE = 5;

	private final ItemStack stack;
	private final long opened = AureliaMotion.now();
	private List<CardHistory.Tap> taps = List.of();
	private List<Journey> journeys = List.of();
	/** Where the card and, under or beside it, the figures go. */
	private Box cardBox;
	private Box statsBox;

	/** One trip: where it started (null when the tap in is no longer on the card), where it ended (null while travelling). */
	private record Journey(CardHistory.Tap in, CardHistory.Tap out) {

		long at() {
			return out != null ? out.epochMillis() : in.epochMillis();
		}
	}

	public CardHistoryScreen(ItemStack stack) {
		super(Text.translatable(KEY), null);
		this.stack = stack;
	}

	/** Pairs each tap in with the tap out after it, newest journey first. */
	private static List<Journey> journeys(List<CardHistory.Tap> taps) {
		final List<Journey> journeys = new ArrayList<>();
		CardHistory.Tap open = null;
		for (final CardHistory.Tap tap : taps) {
			if (tap.entry()) {
				if (open != null) {
					journeys.add(new Journey(open, null));
				}
				open = tap;
			} else {
				journeys.add(new Journey(open, tap));
				open = null;
			}
		}
		if (open != null) {
			journeys.add(new Journey(open, null));
		}
		java.util.Collections.reverse(journeys);
		return journeys;
	}

	@Override
	protected int maxWidth() {
		return 440;
	}

	@Override
	protected int maxHeight() {
		return 260;
	}

	@Override
	protected Text hint() {
		return Text.translatable(KEY + ".kept", CardHistory.MAX);
	}

	@Override
	protected void build() {
		taps = CardHistory.read(stack);
		journeys = journeys(taps);
		final Box list;
		if (body.w() >= 360) {
			final Box side = body.left(CARD_WIDTH + 4);
			cardBox = side.top(CARD_HEIGHT);
			statsBox = side.afterTop(CARD_HEIGHT + 8);
			list = body.afterLeft(CARD_WIDTH + 12);
		} else {
			final Box upper = body.top(CARD_HEIGHT);
			cardBox = upper.left(CARD_WIDTH);
			statsBox = upper.afterLeft(CARD_WIDTH + 12);
			list = body.afterTop(CARD_HEIGHT + 6);
		}
		final long now = System.currentTimeMillis();
		addDrawableChild(new OptionList(list, accent())
				.whenEmpty(Text.translatable(KEY + ".empty").append("\n").append(Text.translatable(KEY + ".empty_hint")))
				.set(journeys.stream().map(journey -> row(journey, now)).toList()));
	}

	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		card(context, cardBox.x(), cardBox.y(), journeys.isEmpty());
		stats(context, statsBox.x(), statsBox.y() + 2, System.currentTimeMillis());
	}

	/** The card itself: a blue-to-teal wave, a chip, the contactless mark, the name and a card number of its own. */
	private void card(DrawContext context, int x, int y, boolean blank) {
		final float in = AureliaMotion.easeOutBack(AureliaMotion.progress(opened + 120, CARD_MILLIS));
		final var matrices = context.getMatrices();
		matrices.push();
		matrices.translate(x + CARD_WIDTH / 2F, y + CARD_HEIGHT / 2F + (1 - in) * 28, 0);
		matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((1 - in) * -7));
		matrices.translate(-CARD_WIDTH / 2F, -CARD_HEIGHT / 2F, 0);

		AureliaChrome.shadow(context, 0, 0, CARD_WIDTH, CARD_HEIGHT, 7);
		// the face, shaded corner to corner a few pixels at a time
		final int r = 7;
		for (int row = 0; row < CARD_HEIGHT; row++) {
			final int edge = Math.min(row, CARD_HEIGHT - 1 - row);
			int inset = 0;
			if (edge < r) {
				final double dy = r - edge - 0.5;
				inset = (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
			}
			for (int col = inset; col < CARD_WIDTH - inset; col += 4) {
				final float t = (col + row * 1.6F) / (CARD_WIDTH + CARD_HEIGHT * 1.6F);
				context.fill(col, row, Math.min(col + 4, CARD_WIDTH - inset), row + 1, AureliaChrome.mix(CARD_TOP, CARD_BOTTOM, t));
			}
		}
		// two soft bands across the face, like the waves printed on a real card
		for (int i = 0; i < CARD_WIDTH; i += 2) {
			final int wave = (int) Math.round(Math.sin(i / 18.0) * 5);
			context.fill(i, 46 + wave, i + 2, 52 + wave, 0x14FFFFFF);
			context.fill(i, 56 + wave, i + 2, 59 + wave, 0x0EFFFFFF);
		}
		context.drawText(textRenderer, "AURELIA", 9, 8, 0xFFFFFFFF, false);
		context.drawText(textRenderer, "TRANSIT", 9 + textRenderer.getWidth("AURELIA "), 8, 0xB3FFFFFF, false);
		chip(context, 10, 24);
		contactless(context, CARD_WIDTH - 16, 30);
		final String name = client == null || client.player == null ? "" : client.player.getName().getString();
		context.drawText(textRenderer, name.toUpperCase(java.util.Locale.ROOT), 10, CARD_HEIGHT - 22, 0xE6FFFFFF, false);
		context.drawText(textRenderer, "•••• " + number(), 10, CARD_HEIGHT - 12, 0x99FFFFFF, false);
		if (blank) {
			context.drawText(textRenderer, "NEW", CARD_WIDTH - 10 - textRenderer.getWidth("NEW"), CARD_HEIGHT - 12, 0x99FFFFFF, false);
		}
		shine(context);
		matrices.pop();
	}

	/** A band of light that passes over the card once it has landed. */
	private void shine(DrawContext context) {
		final float t = AureliaMotion.progress(opened + SHINE_START, SHINE_MILLIS);
		if (t <= 0 || t >= 1) {
			return;
		}
		final float centre = -30 + (CARD_WIDTH + 60) * AureliaMotion.easeInOut(t);
		for (int row = 2; row < CARD_HEIGHT - 2; row++) {
			final int x = Math.round(centre - row * 0.5F);
			final int x1 = Math.max(2, x - 9);
			final int x2 = Math.min(CARD_WIDTH - 2, x + 9);
			if (x2 > x1) {
				context.fill(x1, row, x2, row + 1, 0x1CFFFFFF);
				context.fill(Math.max(x1, x - 3), row, Math.min(x2, x + 3), row + 1, 0x18FFFFFF);
			}
		}
	}

	private static void chip(DrawContext context, int x, int y) {
		AureliaChrome.rounded(context, x, y, 18, 14, 3, 0xFFE3C27A);
		context.fill(x + 1, y + 4, x + 17, y + 5, 0xFFB8954D);
		context.fill(x + 1, y + 9, x + 17, y + 10, 0xFFB8954D);
		context.fill(x + 6, y + 1, x + 7, y + 13, 0xFFB8954D);
		context.fill(x + 11, y + 1, x + 12, y + 13, 0xFFB8954D);
	}

	/** Three arcs opening to the right. */
	private static void contactless(DrawContext context, int cx, int cy) {
		for (int r = 3; r <= 9; r += 3) {
			for (int deg = -50; deg <= 50; deg += 6) {
				final double a = Math.toRadians(deg);
				final int px = cx + (int) Math.round(r * Math.cos(a));
				final int py = cy + (int) Math.round(r * Math.sin(a));
				context.fill(px, py, px + 1, py + 1, 0xCCFFFFFF);
			}
		}
	}

	/** Four digits that stay the same for one player's cards. */
	private String number() {
		final int hash = client == null || client.player == null ? 0 : client.player.getUuid().hashCode();
		return String.format("%04d", Math.floorMod(hash, 10_000));
	}

	/** Balance big, then today's spend and the journey count side by side; a low balance turns red with a nudge to top up. */
	private void stats(DrawContext context, int x, int y, long now) {
		final Integer balance = CardBalanceClient.recent();
		final boolean low = balance != null && balance < LOW_BALANCE;
		context.drawText(textRenderer, Text.translatable(KEY + ".balance"), x, y, AureliaPalette.TEXT_DIM, false);
		final Text shown = balance == null ? Text.literal("-") : Text.literal((balance < 0 ? "-" : "") + Text.translatable(KEY + ".fare", Math.abs(balance)).getString());
		final var matrices = context.getMatrices();
		matrices.push();
		matrices.translate(x, y + 12, 0);
		matrices.scale(2, 2, 1);
		context.drawText(textRenderer, shown, 0, 0, low ? AureliaPalette.WARN : AureliaPalette.FG, false);
		matrices.pop();
		if (low) {
			final Text topUp = Text.translatable(KEY + ".top_up");
			final int px = x + 2 * textRenderer.getWidth(shown) + 6;
			final int pw = textRenderer.getWidth(topUp) + 8;
			AureliaChrome.rounded(context, px, y + 14, pw, 12, 6, AureliaChrome.fade(AureliaPalette.WARN, 0.18F));
			context.drawText(textRenderer, topUp, px + 4, y + 16, AureliaPalette.WARN, false);
		}
		context.drawText(textRenderer, Text.translatable(KEY + ".spent_today"), x, y + 40, AureliaPalette.TEXT_DIM, false);
		context.drawText(textRenderer, Text.translatable(KEY + ".fare", CardHistory.spentToday(stack, now)), x, y + 52, AureliaPalette.FG, false);
		context.drawText(textRenderer, Text.translatable(KEY + ".journeys"), x + 76, y + 40, AureliaPalette.TEXT_DIM, false);
		context.drawText(textRenderer, Integer.toString(journeys.size()), x + 76, y + 52, AureliaPalette.FG, false);
	}

	/** One journey: where it started and ended, then its fare and how long ago. */
	private static Option row(Journey journey, long now) {
		final boolean travelling = journey.out() == null && now - journey.in().epochMillis() < TRAVELLING_MILLIS;
		final Text from = journey.in() == null ? Text.translatable(KEY + ".unknown_start") : Text.literal(journey.in().station());
		final Text to = journey.out() != null ? Text.literal(journey.out().station()) : Text.translatable(KEY + (travelling ? ".travelling" : ".no_tap_out"));
		final net.minecraft.text.MutableText line = from.copy().append(" → ").append(to).append("\n");
		if (journey.out() != null) {
			line.append(Text.translatable(KEY + ".fare", journey.out().fare())).append(" · ");
		}
		line.append(ago(now - journey.at()));
		return Option.info(() -> line).colour(travelling ? AureliaPalette.ACCENT_LIGHT : AureliaPalette.TEXT);
	}

	private static Text ago(long millis) {
		final long minutes = Math.max(0, millis) / 60_000L;
		if (minutes < 1) {
			return Text.translatable(KEY + ".just_now");
		}
		if (minutes < 60) {
			return Text.translatable(KEY + ".minutes_ago", minutes);
		}
		if (minutes < 48 * 60) {
			return Text.translatable(KEY + ".hours_ago", minutes / 60);
		}
		return Text.translatable(KEY + ".days_ago", minutes / (24 * 60));
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
