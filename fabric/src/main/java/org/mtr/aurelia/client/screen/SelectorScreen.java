package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Route;
import org.mtr.core.data.Station;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongCollection;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongList;
import org.mtr.mod.screen.DashboardListItem;
import org.mtr.mod.screen.DashboardListSelectorScreen;
import org.mtr.mod.screen.LiftStyleSelectorScreen;
import org.mtr.mod.screen.RailStyleSelectorScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * MTR's "available / selected" chooser: everything there is on the left, what is chosen on the right, in order. It changes
 * the same id list MTR's screen changes, and runs the same callback when it closes.
 */
public final class SelectorScreen extends AureliaFrame {

	private final List<DashboardListItem> all;
	private final LongCollection selected;
	private final boolean single;
	private final boolean repeat;
	/** MTR's screen, or one of its subclasses, which knows what a change and closing have to do. */
	private final DashboardListSelectorScreen mtrScreen;
	private PickList<Integer> available;
	private PickList<Integer> chosen;
	private final List<AureliaButton> chosenButtons = new ArrayList<>();
	@Nullable
	private Integer place;

	public SelectorScreen(DashboardListSelectorScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.edit.selector.title" + kind(mtrScreen)), parent);
		all = mtrScreen.atr$allData();
		selected = mtrScreen.atr$selectedIds();
		single = mtrScreen.atr$single();
		repeat = mtrScreen.atr$repeat();
		this.mtrScreen = mtrScreen;
	}

	/** What there is to choose, for the name on the board. */
	private static String kind(DashboardListSelectorScreen mtrScreen) {
		final Object first = mtrScreen.atr$allData().isEmpty() ? null : mtrScreen.atr$allData().get(0).data;
		return mtrScreen instanceof RailStyleSelectorScreen ? ".rail" : mtrScreen instanceof LiftStyleSelectorScreen ? ".lift"
				: first instanceof Route ? ".lines" : first instanceof Station ? ".stations" : "";
	}

	/** A choice between a few things needs a small window. */
	@Override
	protected int maxWidth() {
		return few() ? 300 : super.maxWidth();
	}

	@Override
	protected int maxHeight() {
		return few() ? 190 : super.maxHeight();
	}

	private boolean few() {
		return single && all.size() <= 5;
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected Text searchHint() {
		return Text.translatable("gui.aurelia.kit.search");
	}

	@Override
	protected void searched(String text) {
		fill();
	}

	@Override
	protected Text hint() {
		return Text.translatable(single ? "gui.aurelia.edit.selector.hint_one" : repeat ? "gui.aurelia.edit.selector.hint_repeat" : "gui.aurelia.edit.selector.hint");
	}

	@Override
	protected void build() {
		// gives MTR's screen, which is never shown, what closing it needs
		mtrScreen.init(client, width, height);
		chosenButtons.clear();
		// with one to choose there is one list, and the chosen one is marked in it
		if (single) {
			chosen = null;
			available = addDrawableChild(new PickList<Integer>(body, accent(), value -> {
			}).onPress((value, again) -> add(value)).whenEmpty(Text.translatable("gui.aurelia.edit.selector.nothing")));
			fill();
			return;
		}
		final int w = (body.w() - 6) / 2;
		final Box right = body.afterLeft(w + 6);
		available = addDrawableChild(new PickList<Integer>(body.left(w), accent(), value -> {
		}).onPress((value, again) -> add(value)).whenEmpty(Text.translatable("gui.aurelia.edit.selector.nothing")));
		chosen = addDrawableChild(new PickList<Integer>(right.top(right.h() - 22), accent(), value -> {
			place = value;
			updateButtons();
		}).whenEmpty(Text.translatable("gui.aurelia.edit.selector.none_chosen")));
		final boolean ordered = selected instanceof LongList;
		final int count = ordered ? 3 : 1;
		final int buttonWidth = (right.w() - (count - 1) * 3) / count;
		if (ordered) {
			chosenButtons.add(button(right, 0, buttonWidth, "gui.aurelia.edit.up", () -> move(-1)));
			chosenButtons.add(button(right, 1, buttonWidth, "gui.aurelia.edit.down", () -> move(1)));
		}
		chosenButtons.add(button(right, count - 1, buttonWidth, "gui.aurelia.edit.remove", this::remove));
		fill();
	}

	private AureliaButton button(Box right, int column, int w, String key, Runnable press) {
		return addDrawableChild(new AureliaButton(new Box(right.x() + column * (w + 3), right.bottom() - 18, w, 18), Text.translatable(key), false, press));
	}

	private void fill() {
		if (available == null) {
			return;
		}
		final String search = searchText().toLowerCase(Locale.ROOT).strip();
		final List<PickList.Row<Integer>> left = new ArrayList<>();
		if (!single) {
			left.add(PickList.Row.heading(Text.translatable("gui.mtr.available")));
		}
		for (int i = 0; i < all.size(); i++) {
			final DashboardListItem item = all.get(i);
			if ((single || repeat || !selected.contains(item.id)) && MtrBridge.displayName(item.getName(false)).toLowerCase(Locale.ROOT).contains(search)) {
				left.add(row(i, item, ""));
			}
		}
		if (single) {
			Integer current = null;
			for (int i = 0; i < all.size() && current == null; i++) {
				current = selected.contains(all.get(i).id) ? i : null;
			}
			available.set(left, current);
			return;
		}
		available.set(left, null);
		final List<PickList.Row<Integer>> right = new ArrayList<>();
		right.add(PickList.Row.heading(Text.translatable("gui.mtr.selected")));
		int at = 0;
		for (final long id : selected) {
			for (final DashboardListItem item : all) {
				if (item.id == id) {
					right.add(row(at, item, (at + 1) + ". "));
					break;
				}
			}
			at++;
		}
		if (place != null && place >= selected.size()) {
			place = null;
		}
		chosen.set(at == 0 ? List.of() : right, place);
		updateButtons();
	}

	/** A line, station or depot reads as it does in every list; anything else by its name, "name|more" on two rows. */
	private static PickList.Row<Integer> row(int value, DashboardListItem item, String before) {
		final PickList.Row<?> known = item.data instanceof Route route ? NetworkRows.route(route)
				: item.data instanceof Station station ? NetworkRows.station(station)
				: item.data instanceof Depot depot ? NetworkRows.depot(depot) : null;
		if (known != null) {
			return new PickList.Row<>(value, Text.literal(before + known.title().getString()), known.detail(), known.colour(), PickList.State.NONE);
		}
		final String[] parts = item.getName(true).split("\\|", 2);
		final int colour = item.getColor(true) & 0xFFFFFF;
		return new PickList.Row<>(value, Text.literal(before + parts[0]), parts.length > 1 ? Text.literal(MtrBridge.displayName(parts[1])) : null, colour == 0 ? 0 : 0xFF000000 | colour, PickList.State.NONE);
	}

	private void updateButtons() {
		for (int i = 0; i < chosenButtons.size(); i++) {
			final int to = place == null ? -1 : place + (chosenButtons.size() == 1 || i == 2 ? 0 : i == 0 ? -1 : 1);
			chosenButtons.get(i).active = to >= 0 && to < selected.size();
		}
	}

	private void add(int index) {
		if (single) {
			selected.clear();
		}
		selected.add(all.get(index).id);
		place = selected.size() - 1;
		changed();
	}

	private void move(int by) {
		final LongList ids = (LongList) selected;
		final long id = ids.removeLong(place);
		ids.add(place + by, id);
		place += by;
		changed();
	}

	private void remove() {
		if (selected instanceof LongList ids) {
			ids.removeLong(place);
		} else {
			int at = 0;
			for (final long id : selected) {
				if (at++ == place) {
					selected.rem(id);
					break;
				}
			}
		}
		changed();
	}

	private void changed() {
		mtrScreen.atr$changed();
		fill();
	}

	@Override
	public void close() {
		mtrScreen.onClose2();
	}
}
