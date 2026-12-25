package com.aureliatransit.architecture.client.interactive;

import com.aureliatransit.architecture.block.InfoDisplayBlock;
import com.aureliatransit.architecture.block.InfoLayout;
import com.aureliatransit.architecture.network.ModPackets;
import com.aureliatransit.architecture.text.AccentPalette;
import com.aureliatransit.architecture.text.ConfigurableTextData;
import com.aureliatransit.architecture.text.PanelLayout;
import com.aureliatransit.architecture.text.TextAlignment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;

import java.util.ArrayList;
import java.util.List;

/**
 * The one text editor for information case, information pillar and timetable case: heading, body rows, alignment and
 * accent, with a live preview drawn by the same layout code the in-world renderer uses. Sent on close.
 */
public class InfoTextEditScreen extends AureliaFrame {

	private static final int PREVIEW_SPACE = 130;

	private final BlockPos pos;
	private final ConfigurableTextData initial;
	private final InfoLayout layout;
	private final List<TextFieldWidget> bodyFields = new ArrayList<>();
	private TextFieldWidget headingField;
	private TextAlignment alignment;
	private AccentPalette accent;
	private PanelLayout.Panel preview = PanelLayout.Panel.EMPTY;
	private boolean previewDirty = true;
	private boolean sent;
	private int previewWidth;

	public InfoTextEditScreen(BlockPos pos, ConfigurableTextData initial, InfoLayout layout) {
		super(Text.translatable(EditorWidgets.KEY + "edit_info"), null);
		this.pos = pos;
		this.initial = initial;
		this.layout = layout;
		this.alignment = initial.alignment();
		this.accent = initial.accent();
	}

	@Override
	protected int maxWidth() {
		return 440;
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_WORLD;
	}

	@Override
	protected void build() {
		final boolean first = headingField == null;
		if (first) {
			headingField = field(Text.translatable(EditorWidgets.KEY + "heading"), ConfigurableTextData.MAX_HEADING, initial.heading());
			for (int i = 0; i < layout.maxBodyLines(); i++) {
				bodyFields.add(field(Text.translatable(EditorWidgets.KEY + "line", i + 1), ConfigurableTextData.MAX_LINE, i < initial.body().size() ? initial.body().get(i) : ""));
			}
		}
		final List<Option> options = new ArrayList<>();
		options.add(Option.widget(() -> Text.translatable(EditorWidgets.KEY + "heading"), headingField).wide());
		for (int i = 0; i < bodyFields.size(); i++) {
			final int index = i;
			options.add(Option.widget(() -> Text.translatable(EditorWidgets.KEY + "line", index + 1), bodyFields.get(i)).wide());
		}
		options.add(Option.heading(EditorWidgets.KEY + "look_heading"));
		options.add(EditorWidgets.choice(List.of(TextAlignment.values()), () -> alignment, EditorWidgets::alignmentLabel, value -> {
			alignment = value;
			previewDirty = true;
		}));
		options.add(EditorWidgets.accentChoice(() -> accent, EditorWidgets::accentLabel, value -> {
			accent = value;
			previewDirty = true;
		}));
		previewWidth = Math.min(PREVIEW_SPACE, body.w() / 3);
		final OptionList list = addDrawableChild(new OptionList(body.left(body.w() - previewWidth - 10), accent()).set(options));
		if (first) {
			setFocused(list);
			list.setFocused(headingField);
		}
		previewDirty = true;
	}

	private TextFieldWidget field(Text name, int maxLength, String value) {
		final TextFieldWidget field = new TextFieldWidget(textRenderer, 0, 0, 100, 18, name);
		field.setMaxLength(maxLength);
		field.setText(value);
		field.setChangedListener(text -> previewDirty = true);
		return field;
	}

	private ConfigurableTextData current() {
		final List<String> body = new ArrayList<>();
		for (final TextFieldWidget field : bodyFields) {
			body.add(field.getText());
		}
		return new ConfigurableTextData(headingField.getText(), body, alignment, accent);
	}

	@Override
	public void tick() {
		if (client != null && client.world != null && !(client.world.getBlockState(pos).getBlock() instanceof InfoDisplayBlock)) {
			sent = true;
			close();
		}
	}

	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		if (previewDirty) {
			previewDirty = false;
			preview = PanelLayout.info(current(), InfoDisplayRenderer.styleOf(layout), layout.width(), layout.height(), s -> textRenderer.getWidth(s));
		}
		final float scale = Math.min(previewWidth / layout.width(), (body.h() - 4F) / layout.height());
		final boolean dark = layout.bodyColor() == 0xFFEDEDE8;
		EditorWidgets.drawPreview(context, textRenderer, preview, body.right() - previewWidth + (previewWidth - Math.round(layout.width() * scale)) / 2, body.y() + 2,
				layout.width(), layout.height(), scale, dark ? 0xFF10141A : 0xFFF2F2EE);
	}

	@Override
	public void removed() {
		if (sent) {
			return;
		}
		sent = true;
		final ConfigurableTextData data = current();
		if (!data.equals(initial)) {
			ClientPlayNetworking.send(ModPackets.UPDATE_INFO_TEXT, ModPackets.writeInfoText(pos, data));
		}
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
