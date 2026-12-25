package org.mtr.aurelia.client.screen;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.core.data.Siding;
import org.mtr.core.data.VehicleCar;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.resource.VehicleResource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * ATR's train picker for a siding: the trains on the left, the siding's train car by car and a 3D preview on the right.
 * As in MTR 4.1, the cars of one train family (the pack's {@code family:} tag, or else one name) fold under one row, and
 * a press on a car of the train shows it and lets it be taken off. The search also
 * matches the pack's other tags (country, type, doors, brand). Saves the same siding data as MTR's selector, which
 * comes back when the "Train picker" Look switch is off.
 */
public final class TrainPickerScreen extends AureliaFrame {

	/** Families opened in the list, kept while the game runs so the picker reopens the way it was left. */
	private static final Set<String> OPEN_FAMILIES = new HashSet<>();

	private final Siding siding;
	private final List<VehicleResource> allTrains = new ObjectArrayList<>();
	/** Each train's {@code family:} tag; a train without one stands on its own row. */
	private final Map<String, String> familyOfTrain = new HashMap<>();
	/** Each train's tag values in lower case, which the search also looks through. */
	private final Map<String, String> tagTextOfTrain = new HashMap<>();
	private PickList<Object> list;
	private Stage stage;
	private AureliaButton add;
	private AureliaButton fill;
	private AureliaButton clear;
	/** The train looked at, shown in the preview instead of the siding's own. */
	@Nullable
	private VehicleResource looked;

	public TrainPickerScreen(Siding siding, @Nullable Screen previous) {
		super(Text.translatable("gui.aurelia.train_picker.title"), previous);
		this.siding = siding;
		CustomResourceLoader.iterateVehicles(siding.getTransportMode(), allTrains::add);
		readTags(CustomResourceLoader.getVehicleTags(siding.getTransportMode()));
	}

	/** Reads MTR's tag index, tag key to tag value to vehicle ids, once when the picker opens. */
	private void readTags(@Nullable Object2ObjectAVLTreeMap<String, Object2ObjectAVLTreeMap<String, ObjectArrayList<String>>> tags) {
		if (tags == null) {
			return;
		}
		for (final Map.Entry<String, Object2ObjectAVLTreeMap<String, ObjectArrayList<String>>> key : tags.entrySet()) {
			for (final Map.Entry<String, ObjectArrayList<String>> value : key.getValue().entrySet()) {
				final String lowerValue = value.getKey().toLowerCase(Locale.ROOT);
				for (final String vehicleId : value.getValue()) {
					if (key.getKey().equals("family")) {
						familyOfTrain.put(vehicleId, value.getKey());
					}
					tagTextOfTrain.merge(vehicleId, lowerValue, (a, b) -> a + " " + b);
				}
			}
		}
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected Text searchHint() {
		return Text.translatable("gui.aurelia.train_picker.search");
	}

	@Override
	protected void searched(String text) {
		if (list != null) {
			fillList();
		}
	}

	@Override
	protected Text hint() {
		if (fill.isHovered()) {
			return Text.translatable("gui.aurelia.train_picker.repeat.help");
		}
		if (clear.isHovered()) {
			return Text.translatable(stage.pickedCar < 0 ? "gui.aurelia.train_picker.clear.help" : "gui.aurelia.train_picker.take_off.help");
		}
		if (stage.overCar >= 0 || stage.pickedCar >= 0) {
			return Text.translatable(stage.pickedCar < 0 || stage.overCar >= 0 && stage.overCar != stage.pickedCar ? "gui.aurelia.train_picker.car_hint" : "gui.aurelia.train_picker.remove_hint");
		}
		if (looked == null) {
			return Text.translatable(siding.getVehicleCars().isEmpty() ? "gui.aurelia.train_picker.hint_first" : "gui.aurelia.train_picker.hint");
		}
		if (!fits(looked, remainingLength())) {
			return Text.translatable("gui.aurelia.train_picker.hint_too_long");
		}
		final String description = looked.getDescription().getString().replace('|', ' ').replace('\n', ' ').trim();
		return description.isEmpty() ? Text.translatable("gui.aurelia.train_picker.hint_add") : Text.literal(description);
	}

	@Override
	protected void build() {
		final int w = Math.max(120, Math.min(220, body.w() * 2 / 5));
		final Box right = body.afterLeft(w + 6);
		list = addDrawableChild(new PickList<Object>(body.left(w), accent(), value -> {
			looked = value instanceof VehicleResource train ? train : null;
			stage.pickedCar = -1;
		}).onPress(this::pressed));
		stage = addDrawableChild(new Stage(right.top(right.h() - 22)));
		final int third = (right.w() - 6) / 3;
		add = addDrawableChild(new AureliaButton(new Box(right.x(), right.bottom() - 18, third, 18), Text.translatable("gui.aurelia.train_picker.add"), true, () -> add(looked)));
		fill = addDrawableChild(new AureliaButton(new Box(right.x() + third + 3, right.bottom() - 18, third, 18), Text.translatable("gui.aurelia.train_picker.repeat"), false, this::repeat));
		clear = addDrawableChild(new AureliaButton(new Box(right.x() + 2 * (third + 3), right.bottom() - 18, third, 18), Text.translatable("gui.aurelia.train_picker.clear"), false, this::takeOff));
		fillList();
	}

	/** A press on a family opens or shuts it; a second press on a train adds it. */
	private void pressed(Object value, boolean again) {
		if (value instanceof String family) {
			if (!OPEN_FAMILIES.remove(family)) {
				OPEN_FAMILIES.add(family);
			}
			fillList();
		} else if (again) {
			add((VehicleResource) value);
		}
	}

	/**
	 * A search lists every match flat; matching the name, the id or any tag value. Without one, the cars of a family fold
	 * under one row in the order MTR lists them, and a family of one car stays a plain row.
	 */
	private void fillList() {
		final String query = searchText().trim().toLowerCase(Locale.ROOT);
		final double remaining = remainingLength();
		final List<PickList.Row<Object>> rows = new ArrayList<>();
		if (!query.isEmpty()) {
			for (final VehicleResource train : allTrains) {
				if (train.getName().getString().toLowerCase(Locale.ROOT).contains(query) || train.getId().toLowerCase(Locale.ROOT).contains(query) || tagTextOfTrain.getOrDefault(train.getId(), "").contains(query)) {
					rows.add(row(train, "", remaining));
				}
			}
		} else {
			final Map<String, List<VehicleResource>> families = new LinkedHashMap<>();
			for (final VehicleResource train : allTrains) {
				final String family = familyOfTrain.get(train.getId());
				// packs without the tag repeat one name for every kind of car: the name is the family then
				families.computeIfAbsent(family == null ? "\0" + baseName(train) : family, key -> new ObjectArrayList<>()).add(train);
			}
			for (final Map.Entry<String, List<VehicleResource>> entry : families.entrySet()) {
				final List<VehicleResource> trains = entry.getValue();
				if (trains.size() == 1) {
					rows.add(row(trains.get(0), "", remaining));
					continue;
				}
				final String family = entry.getKey();
				final boolean open = OPEN_FAMILIES.contains(family);
				rows.add(new PickList.Row<>(family, Text.literal((open ? "▼ " : "▶ ") + familyLabel(trains, family)), Text.translatable("gui.aurelia.train_picker.kinds", trains.size()), 0xFF000000 | trains.get(0).getColor(), PickList.State.NONE));
				if (open) {
					trains.forEach(train -> rows.add(row(train, "   ", remaining)));
				}
			}
		}
		list.whenEmpty(Text.translatable(allTrains.isEmpty() ? "gui.aurelia.train_picker.nothing" : "gui.aurelia.train_picker.no_match"));
		list.set(rows, list.picked());
		add.active = looked != null && fits(looked, remaining);
	}

	/** "Class 345" from "Class 345 (Forwards)". */
	private static String baseName(VehicleResource train) {
		final String name = train.getName().getString();
		final int kind = name.endsWith(")") ? name.indexOf(" (") : -1;
		return kind > 0 ? name.substring(0, kind) : name;
	}

	private static PickList.Row<Object> row(VehicleResource train, String indent, double remaining) {
		final boolean fits = fits(train, remaining);
		// "SP1900 Cab (Forwards, Normal)" says which kind on the second row, where cars of one name differ
		final String name = train.getName().getString();
		final String base = baseName(train);
		return new PickList.Row<>(train, Text.literal(indent + base),
				Text.literal(indent + (base.length() < name.length() ? name.substring(base.length() + 2, name.length() - 1) + " · " : ""))
						.append(fits ? Text.translatable("gui.aurelia.train_picker.length", metres(train.getLength())) : Text.translatable("gui.aurelia.train_picker.too_long")),
				0xFF000000 | train.getColor(), fits ? PickList.State.NONE : PickList.State.WARNING);
	}

	/**
	 * What the cars' names share, such as "SP1900" from "SP1900 Trailer (Normal)" and "SP1900 Cab (Forwards, Normal)".
	 * Only names that start with the first car's first word count, so "Christmas SP1900 Trailer" does not cut it to
	 * nothing. Falls back to the first car's name.
	 */
	private static String familyLabel(List<VehicleResource> trains, String family) {
		final String first = trains.get(0).getName().getString();
		final int space = first.indexOf(' ');
		final String firstWord = space < 0 ? first : first.substring(0, space);
		String prefix = first;
		for (final VehicleResource train : trains) {
			final String name = train.getName().getString();
			if (name.startsWith(firstWord)) {
				int length = 0;
				while (length < prefix.length() && length < name.length() && prefix.charAt(length) == name.charAt(length)) {
					length++;
				}
				prefix = prefix.substring(0, length);
			}
		}
		final String label = prefix.replaceAll("[\\s(,]+$", "");
		return label.isEmpty() ? (first.isEmpty() ? family : first) : label;
	}

	@Override
	public void tick() {
		super.tick();
		final boolean empty = siding.getVehicleCars().isEmpty();
		add.active = looked != null && fits(looked, remainingLength());
		fill.active = !empty && remainingLength() > 0;
		clear.active = !empty;
		clear.setMessage(Text.translatable(stage.pickedCar >= 0 ? "gui.aurelia.train_picker.take_off" : "gui.aurelia.train_picker.clear"));
	}

	/** Takes the car last pressed off the train, or all of them when none is. */
	private void takeOff() {
		final ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>();
		if (stage.pickedCar >= 0 && stage.pickedCar < siding.getVehicleCars().size()) {
			cars.addAll(siding.getVehicleCars());
			cars.remove(stage.pickedCar);
		}
		stage.pickedCar = -1;
		setCars(cars);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_DELETE && stage.pickedCar >= 0) {
			takeOff();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	private void add(@Nullable VehicleResource train) {
		if (train != null && fits(train, remainingLength())) {
			final ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>(siding.getVehicleCars());
			cars.add(car(train));
			setCars(cars);
		}
	}

	/** Adds the train's cars again and again until the siding is full, as MTR's "duplicate" button does. */
	private void repeat() {
		final ObjectArrayList<VehicleCar> pattern = new ObjectArrayList<>(siding.getVehicleCars());
		while (true) {
			final ObjectArrayList<VehicleCar> current = new ObjectArrayList<>(siding.getVehicleCars());
			final int before = current.size();
			current.addAll(pattern);
			siding.setVehicleCars(current);
			if (siding.getVehicleCars().size() == before) {
				break;
			}
		}
		send();
	}

	private void setCars(ObjectArrayList<VehicleCar> cars) {
		siding.setVehicleCars(cars);
		send();
	}

	private void send() {
		MtrBridge.send(request -> request.addSiding(siding));
		fillList();
	}

	private double remainingLength() {
		final List<VehicleCar> cars = siding.getVehicleCars();
		double remaining = siding.getRailLength();
		for (int i = 0; i < cars.size(); i++) {
			remaining -= cars.get(i).getTotalLength(i == 0, false);
		}
		return remaining;
	}

	/** The same test MTR's selector uses to grey out a train. */
	private static boolean fits(VehicleResource train, double remaining) {
		return train.getCouplingPadding1() + train.getLength() <= remaining;
	}

	private static VehicleCar car(VehicleResource train) {
		return new VehicleCar(train.getId(), train.getLength(), train.getWidth(), train.getBogie1Position(), train.getBogie2Position(), train.getCouplingPadding1(), train.getCouplingPadding2());
	}

	@Nullable
	private VehicleResource resource(String id) {
		for (final VehicleResource train : allTrains) {
			if (train.getId().equals(id)) {
				return train;
			}
		}
		return null;
	}

	private static String metres(double length) {
		return length == Math.rint(length) ? String.valueOf((long) length) : String.format(Locale.ROOT, "%.1f", length);
	}

	/**
	 * The train standing in the siding, car by car and as long as the siding, over a 3D view of it (or of the train looked
	 * at in the list). A press on a car shows that car; a drag on the view turns the train.
	 */
	private final class Stage extends ClickableWidget {

		private static final int STRIP = 26;
		private static final int TOP = 0xFF20262E;
		private static final int BOTTOM = 0xFF101317;

		private final long openedAt = AureliaMotion.now();
		private float dragYaw;
		private boolean turning;
		private int overCar = -1;
		private int pickedCar = -1;

		private Stage(Box box) {
			super(box.x(), box.y(), box.w(), box.h(), Text.translatable("gui.aurelia.train_picker.formation"));
		}

		private int stripY() {
			return getY() + 12;
		}

		/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			final int x = getX();
			final int w = width;
			final List<VehicleCar> cars = siding.getVehicleCars();
			final double railLength = Math.max(1, siding.getRailLength());
			final double used = railLength - remainingLength();
			final Text fit = Text.translatable("gui.aurelia.train_picker.fit", metres(used), metres(railLength));
			final Text count = cars.isEmpty() ? Text.translatable("gui.aurelia.train_picker.formation")
					: cars.size() == 1 ? Text.translatable("gui.aurelia.train_picker.one_car") : Text.translatable("gui.aurelia.train_picker.cars", cars.size());
			context.drawText(textRenderer, fit, x + w - textRenderer.getWidth(fit), getY() + 1, AureliaPalette.TEXT_DIM, false);
			context.drawText(textRenderer, textRenderer.trimToWidth(count.getString(), w - textRenderer.getWidth(fit) - 6), x, getY() + 1, AureliaPalette.TEXT, false);

			final int stripY = stripY();
			context.fillGradient(x, stripY, x + w, stripY + STRIP, 0xFF182136, AureliaPalette.FIELD);
			AureliaChrome.frame(context, x, stripY, w, STRIP, AureliaPalette.LINE);
			overCar = -1;
			pickedCar = Math.min(pickedCar, cars.size() - 1);
			final Box track = new Box(x + 2, stripY + 6, w - 4, STRIP - 9);
			TrainStrip.train(context, siding, track);
			if (cars.isEmpty()) {
				context.drawText(textRenderer, OptionList.fitted(textRenderer, Text.translatable("gui.aurelia.train_picker.empty").getString(), w - 12), x + 6, stripY + 8, AureliaPalette.TEXT_DIM, false);
			}
			for (int i = 0; i < cars.size(); i++) {
				final Box car = TrainStrip.car(siding, i, track);
				final boolean over = mouseX >= car.x() && mouseX <= car.right() && mouseY >= stripY && mouseY < stripY + STRIP;
				if (over) {
					overCar = i;
				}
				if (over || i == pickedCar) {
					AureliaChrome.frame(context, car.x() - 1, car.y() - 2, car.w() + 2, car.h() + 4, i == pickedCar ? AureliaPalette.LINE_BUILD : AureliaPalette.TEXT);
				}
			}
			view(context, x, stripY + STRIP + 4, w, getY() + height - stripY - STRIP - 4, cars);
		}

		private void view(DrawContext context, int x, int y, int w, int h, List<VehicleCar> cars) {
			context.fill(x, y, x + w, y + h, BOTTOM);
			context.fillGradient(x + 1, y + 1, x + w - 1, y + h * 2 / 3, TOP, BOTTOM);
			AureliaChrome.frame(context, x, y, w, h, AureliaPalette.LINE);
			final List<VehicleResource> shown = new ObjectArrayList<>();
			final int oneCar = overCar >= 0 ? overCar : pickedCar;
			final VehicleResource car = oneCar < 0 ? null : resource(cars.get(oneCar).getVehicleId());
			if (car != null) {
				shown.add(car);
			} else if (looked != null) {
				shown.add(looked);
			} else {
				cars.forEach(each -> {
					final VehicleResource resource = resource(each.getVehicleId());
					if (resource != null) {
						shown.add(resource);
					}
				});
			}
			if (shown.isEmpty()) {
				AureliaChrome.wrapped(context, textRenderer, Text.translatable("gui.aurelia.train_picker.look"), x + w / 2, y + h / 2 - 9, w - 12, true, AureliaPalette.TEXT_DIM);
				return;
			}
			final VehicleResource named = car == null ? looked : car;
			if (named != null) {
				context.drawText(textRenderer, OptionList.fitted(textRenderer, (car == null ? "" : oneCar + 1 + ".  ") + named.getName().getString(), w - 8), x + 4, y + 4, AureliaPalette.TEXT, false);
				context.drawText(textRenderer, Text.translatable("gui.aurelia.train_picker.length", metres(named.getLength())), x + 4, y + 15, AureliaPalette.TEXT_DIM, false);
			}
			final float sway = (float) Math.sin((AureliaMotion.now() - openedAt) / 2600.0) * 9;
			final TrainPreview.State state = TrainPreview.draw(context, shown, x + 1, y + 1, w - 2, h - 2, 68 + (turning ? 0 : sway) + dragYaw, 14);
			if (state != TrainPreview.State.DRAWN) {
				context.drawCenteredTextWithShadow(textRenderer, Text.translatable(state == TrainPreview.State.LOADING ? "gui.aurelia.train_picker.loading" : "gui.aurelia.train_picker.no_preview"), x + w / 2, y + h / 2 - 4, AureliaPalette.TEXT_DIM);
			}
		}

		@Override
		public void onClick(double mouseX, double mouseY) {
			final List<VehicleCar> cars = siding.getVehicleCars();
			if (overCar >= 0 && overCar < cars.size()) {
				MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1));
				pickedCar = pickedCar == overCar ? -1 : overCar;
			} else {
				turning = true;
			}
		}

		@Override
		protected void onDrag(double mouseX, double mouseY, double deltaX, double deltaY) {
			if (turning) {
				dragYaw = (float) ((dragYaw + deltaX * 0.9) % 360);
			}
		}

		@Override
		public void onRelease(double mouseX, double mouseY) {
			turning = false;
		}

		/** A press on the view is silent; taking a car off clicks. */
		@Override
		public void playDownSound(net.minecraft.client.sound.SoundManager soundManager) {
		}

		@Override
		protected void appendClickableNarrations(NarrationMessageBuilder builder) {
			builder.put(NarrationPart.TITLE, getMessage());
		}
	}
}
