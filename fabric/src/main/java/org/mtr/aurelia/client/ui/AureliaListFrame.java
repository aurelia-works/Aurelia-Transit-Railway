package org.mtr.aurelia.client.ui;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A screen about one of many things: a searchable list on the left, and what can be done with the picked one on the right.
 * A screen says which rows there are and which options a row has; answers and errors go to {@link #say}.
 *
 * @param <T> what is in the list; it is compared with {@code equals}
 */
public abstract class AureliaListFrame<T> extends AureliaFrame {

	private static final int GAP = 6;

	protected PickList<T> list;
	protected OptionList details;
	@Nullable
	protected T picked;
	private Text said = Text.empty();
	private PickList.State mood = PickList.State.NONE;

	protected AureliaListFrame(Text title, @Nullable Screen parent) {
		super(title, parent);
	}

	/** The list, in the order to show it. */
	protected abstract List<PickList.Row<T>> rows();

	/** What {@link #picked} says and what can be done with it. */
	protected abstract List<Option> options(T picked);

	/** Why the list is empty and what to do about it. */
	protected abstract Text emptyText();

	/** What to do first, while nothing is picked. */
	protected abstract Text pickText();

	/** The player picked another row: {@link #picked} is the new one. */
	protected void pickedAnother(@Nullable T before) {
	}

	/** Room over the options for something of the screen's own. */
	protected int detailTop(Box detail) {
		return 0;
	}

	/** Adds what goes into that room. */
	protected void buildDetail(Box top) {
	}

	/** What to show picked when the screen opens, so the player lands on an answer; null to let them choose. */
	@Nullable
	protected T pickAtStart() {
		return null;
	}

	/** Adds the buttons at the bottom, the most important first. */
	protected void buildFooter() {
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
		list.search(text);
	}

	@Override
	protected final void build() {
		final int w = Math.max(110, Math.min(230, body.w() * 2 / 5));
		list = addDrawableChild(new PickList<T>(body.left(w), accent(), this::pick).whenEmpty(emptyText()));
		list.search(searchText());
		final Box detail = body.afterLeft(w + GAP);
		final int top = detailTop(detail);
		buildDetail(detail.top(Math.max(0, top - 4)));
		details = addDrawableChild(new OptionList(detail.afterTop(top), accent()).whenEmpty(pickText()));
		buildFooter();
		if (picked == null) {
			final T first = pickAtStart();
			if (first != null) {
				picked = first;
				pickedAnother(null);
			}
		}
		refresh();
	}

	/** Reads only the rows again, for a list that changes while its options read their own live values. Does nothing before the list is there. */
	protected final void refreshList() {
		if (list != null) {
			list.set(rows(), picked);
		}
	}

	/** Reads the rows and the options again; what is picked stays picked. */
	protected final void refresh() {
		list.set(rows(), picked);
		refreshDetails();
	}

	protected final void refreshDetails() {
		details.set(picked == null ? List.of() : options(picked));
	}

	/** Picks a row as if the player had. */
	protected final void pick(@Nullable T value) {
		final T before = picked;
		picked = value;
		if (before == null ? value != null : !before.equals(value)) {
			say(Text.empty(), PickList.State.NONE);
			pickedAnother(before);
			details.toTop();
		}
		refresh();
	}

	/** Shows an answer at the bottom, until the next one or until another row is picked. */
	protected final void say(Text text, PickList.State mood) {
		said = text;
		this.mood = mood;
	}

	@Override
	protected Text hint() {
		return said;
	}

	@Override
	protected int hintColour() {
		return mood == PickList.State.NONE ? AureliaPalette.TEXT_DIM : mood.colour;
	}
}
