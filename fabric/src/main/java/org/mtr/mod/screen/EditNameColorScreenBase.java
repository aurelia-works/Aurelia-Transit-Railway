package org.mtr.mod.screen;

import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUi;
import org.mtr.core.data.NameColorDataBase;
import org.mtr.core.tool.Utilities;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MutableText;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mapping.mapper.ScreenExtension;
import org.mtr.mapping.mapper.TextFieldWidgetExtension;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.IGui;
import org.mtr.mod.generated.lang.TranslationProvider;

public abstract class EditNameColorScreenBase<T extends NameColorDataBase> extends MTRScreenBase implements Utilities, IGui {

	protected int headerY;
	private int nameStart;
	private int colorStart;
	private int colorEnd;

	protected final T data;
	private final MutableText nameText;
	private final MutableText colorText;

	private final TextFieldWidgetExtension textFieldName;
	private final WidgetColorSelector colorSelector;

	public EditNameColorScreenBase(T data, TranslationProvider.TranslationHolder nameKey, TranslationProvider.TranslationHolder colorKey, ScreenExtension previousScreenExtension) {
		super(previousScreenExtension);
		this.data = data;
		nameText = nameKey.getMutableText();
		colorText = colorKey.getMutableText();

		textFieldName = new TextFieldWidgetExtension(0, 0, 0, SQUARE_SIZE, 1024, TextCase.DEFAULT, null, null);
		colorSelector = new WidgetColorSelector(this, true, () -> {
		});
	}

	@Override
	public void tick2() {
		textFieldName.tick2();
	}

	@Override
	public void onClose2() {
		super.onClose2();
		saveData();
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}

	protected void setPositionsAndInit(int nameStart, int colorStart, int colorEnd) {
		this.nameStart = nameStart;
		this.colorStart = colorStart;
		this.colorEnd = colorEnd;

		super.init2();
		final int yStart = headerY + SQUARE_SIZE + TEXT_FIELD_PADDING / 2;
		IDrawing.setPositionAndWidth(textFieldName, nameStart + TEXT_FIELD_PADDING / 2, yStart, colorStart - nameStart - TEXT_FIELD_PADDING);
		IDrawing.setPositionAndWidth(colorSelector, colorStart + TEXT_FIELD_PADDING / 2, yStart, colorEnd - colorStart - TEXT_FIELD_PADDING);

		textFieldName.setText2(data.getName());
		colorSelector.setColor(data.getColor());

		addChild(new ClickableWidget(textFieldName));
		addChild(new ClickableWidget(colorSelector));
	}

	protected void renderTextFields(GraphicsHolder graphicsHolder) {
		final boolean styled = AureliaUi.active();
		if (styled) {
			final GuiDrawing header = new GuiDrawing(graphicsHolder);
			header.beginDrawingRectangle();
			header.drawRectangle(nameStart, headerY, colorEnd, headerY + SQUARE_SIZE, AureliaPalette.RAISED);
			header.drawRectangle(nameStart, headerY, nameStart + 2, headerY + SQUARE_SIZE, AureliaPalette.ACCENT_LIGHT);
			header.finishDrawingRectangle();
		}
		graphicsHolder.drawCenteredText(nameText, (nameStart + colorStart) / 2, headerY + TEXT_PADDING, styled ? AureliaPalette.TEXT : ARGB_WHITE);
		graphicsHolder.drawCenteredText(colorText, (colorStart + colorEnd) / 2, headerY + TEXT_PADDING, styled ? AureliaPalette.TEXT : ARGB_WHITE);
	}

	protected void saveData() {
		data.setName(textFieldName.getText2());
		data.setColor(colorSelector.getColor());
	}
}
