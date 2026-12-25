package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.core.data.Siding;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.mod.client.CustomResourceLoader;

import java.util.List;

/** A train from the side, standing on its siding: every car to scale and in its own colour. */
final class TrainStrip {

	private static final int WINDOW = 0xFF10151E;
	private static final int RAIL = 0xFF7C8594;
	private static final int SLEEPER = 0xFF4A3B2E;

	private TrainStrip() {
	}

	/** The track, from edge to edge of {@code box}, along its bottom. */
	static void track(DrawContext context, Box box) {
		for (int x = box.x() + 1; x < box.right() - 1; x += 5) {
			context.fill(x, box.bottom() - 2, Math.min(box.right(), x + 3), box.bottom(), SLEEPER);
		}
		context.fill(box.x(), box.bottom() - 3, box.right(), box.bottom() - 2, RAIL);
	}

	/** Where car {@code index} of the siding's train stands inside {@code box}, whose width is the length of the siding. */
	static Box car(Siding siding, int index, Box box) {
		final List<VehicleCar> cars = siding.getVehicleCars();
		final double railLength = Math.max(1, siding.getRailLength());
		double from = 0;
		for (int i = 0; i < index; i++) {
			from += cars.get(i).getTotalLength(i == 0, false);
		}
		final double to = from + cars.get(index).getTotalLength(index == 0, index == cars.size() - 1);
		final int left = box.x() + 1 + (int) Math.round(Math.min(1, from / railLength) * (box.w() - 2));
		final int right = box.x() + 1 + (int) Math.round(Math.min(1, to / railLength) * (box.w() - 2));
		return new Box(left, box.y(), Math.max(2, right - left - 1), box.h() - 3);
	}

	/** The siding's whole train on its track. */
	static void train(DrawContext context, Siding siding, Box box) {
		track(context, box);
		final int cars = siding.getVehicleCars().size();
		for (int i = 0; i < cars; i++) {
			body(context, car(siding, i, box), colour(siding.getTransportMode(), siding.getVehicleCars().get(i).getVehicleId()), i == 0, i == cars - 1);
		}
	}

	/** One car: a body with windows, its corner cut away at the end of the train. */
	static void body(DrawContext context, Box at, int colour, boolean first, boolean last) {
		colour = visible(colour);
		final int light = AureliaChrome.mix(colour, 0xFFFFFFFF, 0.45F);
		context.fill(at.x(), at.y() + 1, at.right(), at.bottom(), colour);
		context.fill(at.x() + (first ? 2 : 0), at.y(), at.right() - (last ? 2 : 0), at.y() + 1, light);
		context.fill(at.x(), at.y() + 1, at.x() + 1, at.bottom(), light);
		context.fill(at.right() - 1, at.y() + 1, at.right(), at.bottom(), AureliaChrome.mix(colour, 0xFF000000, 0.35F));
		if (at.h() < 7) {
			return;
		}
		final int top = at.y() + Math.max(2, at.h() / 4);
		final int windowHeight = Math.max(2, at.h() / 4);
		for (int x = at.x() + 3; x + 3 <= at.right() - 2; x += 5) {
			context.fill(x, top, x + 3, top + windowHeight, WINDOW);
		}
		// wheels
		if (at.w() > 10) {
			context.fill(at.x() + 2, at.bottom() - 1, at.x() + 6, at.bottom(), WINDOW);
			context.fill(at.right() - 6, at.bottom() - 1, at.right() - 2, at.bottom(), WINDOW);
		}
	}

	/** A nearly black colour made light enough to stand out from the page behind it. */
	static int visible(int colour) {
		final double light = (colour >> 16 & 0xFF) * 0.3 + (colour >> 8 & 0xFF) * 0.59 + (colour & 0xFF) * 0.11;
		return light >= 70 ? colour : AureliaChrome.mix(colour, 0xFFFFFFFF, (float) ((70 - light) / (255 - light)));
	}

	/** A train's colour from its pack; a train whose pack is gone is grey. */
	static int colour(TransportMode mode, String vehicleId) {
		final int[] colour = {AureliaPalette.CONTROL_BORDER};
		CustomResourceLoader.getVehicleById(mode, vehicleId, details -> colour[0] = 0xFF000000 | details.left().getColor());
		return colour[0];
	}
}
