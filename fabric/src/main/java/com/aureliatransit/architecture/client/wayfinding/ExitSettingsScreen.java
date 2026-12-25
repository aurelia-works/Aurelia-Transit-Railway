package com.aureliatransit.architecture.client.wayfinding;

import com.aureliatransit.architecture.client.interactive.EditorWidgets;
import com.aureliatransit.architecture.text.SignArrow;
import com.aureliatransit.architecture.wayfinding.ExitInfo;
import com.aureliatransit.architecture.wayfinding.ExitSetting;
import com.aureliatransit.architecture.wayfinding.WayfindingData;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;

import javax.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Per-exit settings of a station information board's Exits view (A3): the exits on the left, each with its own "leads to"
 * text, arrow and show/hide on the right. The list starts with MTR's exits (their destinations as placeholder) and
 * the stored settings; "Add an exit" adds a manual one. Returns the result to the wayfinding editor, which sends it with
 * the rest of the sign; nothing is sent from here.
 */
public final class ExitSettingsScreen extends AureliaListFrame<Integer> {

	private final BooleanSupplier valid;
	private final Consumer<List<ExitSetting>> onDone;
	private final String[] label = new String[WayfindingData.MAX_EXIT_SETTINGS];
	private final String[] text = new String[WayfindingData.MAX_EXIT_SETTINGS];
	private final String[] hint = new String[WayfindingData.MAX_EXIT_SETTINGS];
	private final SignArrow[] arrow = new SignArrow[WayfindingData.MAX_EXIT_SETTINGS];
	private final boolean[] hidden = new boolean[WayfindingData.MAX_EXIT_SETTINGS];
	private final TextFieldWidget[] labelFields = new TextFieldWidget[WayfindingData.MAX_EXIT_SETTINGS];
	private final TextFieldWidget[] textFields = new TextFieldWidget[WayfindingData.MAX_EXIT_SETTINGS];
	/** How many rows came from MTR; they stay listed also when nothing was set on them. */
	private final int mtrRows;

	public ExitSettingsScreen(Screen parent, List<ExitInfo> mtrExits, List<ExitSetting> settings, BooleanSupplier valid, Consumer<List<ExitSetting>> onDone) {
		super(Text.translatable(EditorWidgets.KEY + "wf_exits"), parent);
		this.valid = valid;
		this.onDone = onDone;
		int row = 0;
		for (final ExitInfo exit : mtrExits) {
			if (row >= label.length) {
				break;
			}
			final ExitSetting setting = find(settings, exit.label());
			label[row] = exit.label();
			hint[row] = String.join(", ", exit.destinations());
			text[row] = setting == null ? "" : setting.text();
			arrow[row] = setting == null ? SignArrow.NONE : setting.arrow();
			hidden[row] = setting != null && setting.hidden();
			row++;
		}
		mtrRows = row;
		for (final ExitSetting setting : settings) {
			if (row < label.length && !contains(row, setting.label())) {
				label[row] = setting.label();
				hint[row] = "";
				text[row] = setting.text();
				arrow[row] = setting.arrow();
				hidden[row] = setting.hidden();
				row++;
			}
		}
		for (; row < label.length; row++) {
			label[row] = "";
			hint[row] = "";
			text[row] = "";
			arrow[row] = SignArrow.NONE;
		}
		picked = 0;
	}

	private static ExitSetting find(List<ExitSetting> settings, String exitLabel) {
		for (final ExitSetting setting : settings) {
			if (setting.label().equalsIgnoreCase(exitLabel.trim())) {
				return setting;
			}
		}
		return null;
	}

	private boolean contains(int rows, String exitLabel) {
		for (int i = 0; i < rows; i++) {
			if (label[i].equalsIgnoreCase(exitLabel.trim())) {
				return true;
			}
		}
		return false;
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_WORLD;
	}

	@Override
	@Nullable
	protected Text searchHint() {
		return null;
	}

	@Override
	protected List<PickList.Row<Integer>> rows() {
		final List<PickList.Row<Integer>> rows = new ArrayList<>();
		for (int i = 0; i < label.length; i++) {
			if (i < mtrRows || !label[i].isEmpty() || !text[i].isEmpty()) {
				final String leads = text[i].isEmpty() ? hint[i] : text[i];
				rows.add(new PickList.Row<>(i, label[i].isEmpty() ? tr("wf_exit_new") : tr("wf_exit_row", label[i]), hidden[i] ? tr("wf_exit_hidden")
						: leads.isEmpty() ? null : Text.literal(leads), 0, hidden[i] ? PickList.State.WARNING : PickList.State.NONE));
			}
		}
		for (int i = mtrRows; i < label.length; i++) {
			if (label[i].isEmpty() && text[i].isEmpty()) {
				rows.add(PickList.Row.of(i, tr("wf_exit_add"), null));
				break;
			}
		}
		return rows;
	}

	@Override
	protected Text emptyText() {
		return Text.empty();
	}

	@Override
	protected Text pickText() {
		return Text.empty();
	}

	@Override
	protected List<Option> options(Integer row) {
		final int i = row;
		if (labelFields[i] == null) {
			labelFields[i] = new TextFieldWidget(textRenderer, 0, 0, 60, 18, tr("wf_exit"));
			labelFields[i].setMaxLength(ExitInfo.MAX_LABEL);
			labelFields[i].setText(label[i]);
			labelFields[i].setChangedListener(value -> {
				label[i] = value;
				refresh();
			});
			textFields[i] = new TextFieldWidget(textRenderer, 0, 0, 150, 18, tr("wf_exit_text"));
			textFields[i].setMaxLength(ExitSetting.MAX_TEXT);
			textFields[i].setText(text[i]);
			if (!hint[i].isEmpty()) {
				// the whole of it is under the field
				textFields[i].setPlaceholder(Text.literal(textRenderer.trimToWidth(hint[i], 90) + "..."));
			}
			textFields[i].setChangedListener(value -> {
				text[i] = value;
				refresh();
			});
		}
		final List<Option> options = new ArrayList<>(List.of(
				Option.widget(() -> tr("wf_exit"), labelFields[i]),
				Option.widget(() -> tr("wf_exit_text"), textFields[i]).wide(),
				EditorWidgets.choice(List.of(SignArrow.values()), () -> arrow[i], EditorWidgets::arrowLabel, value -> arrow[i] = value),
				Option.toggle(tr("wf_exit_on_board"), () -> !hidden[i], () -> {
					hidden[i] = !hidden[i];
					refresh();
				})));
		if (!hint[i].isEmpty()) {
			options.add(2, Option.info(() -> tr("wf_exit_blank", hint[i])).colour(AureliaPalette.TEXT_DIM));
		}
		return options;
	}

	private static Text tr(String key, Object... args) {
		return Text.translatable(EditorWidgets.KEY + key, args);
	}

	@Override
	public void tick() {
		if (!valid.getAsBoolean()) {
			MinecraftClient.getInstance().setScreen(null);
		}
	}

	@Override
	public void close() {
		final List<ExitSetting> out = new ArrayList<>();
		for (int i = 0; i < label.length; i++) {
			final ExitSetting setting = new ExitSetting(label[i], text[i], arrow[i], hidden[i]);
			if (!setting.isEmpty() && !setting.isDefault()) {
				out.add(setting);
			}
		}
		onDone.accept(out);
		super.close();
	}
}
