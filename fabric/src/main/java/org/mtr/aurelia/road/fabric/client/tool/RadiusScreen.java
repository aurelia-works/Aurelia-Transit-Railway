/*
 * Derived from Stratos, (c) 2026 IndusGaming. All Rights Reserved.
 * Used with permission — see NOTICE.md.
 */
package org.mtr.aurelia.road.fabric.client.tool;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.road.road.tool.RoadSettings;

/**
 * The window the End key opens (R-4): type Two radii's radius, in blocks, and Enter sets it. A value outside
 * {@link RoadSettings#MIN_RADIUS}..{@link RoadSettings#MAX_RADIUS} says so and keeps the window open.
 */
public final class RadiusScreen extends AureliaFrame {
    private TextFieldWidget field;
    private Text problem = Text.empty();

    public RadiusScreen() {
        super(Text.translatable("stratos.radius.title"), null);
    }

    @Override
    protected int maxWidth() {
        return 260;
    }

    @Override
    protected int maxHeight() {
        return 160;
    }

    @Override
    protected int accent() {
        return AureliaPalette.LINE_BUILD;
    }

    @Override
    protected Text closeText() {
        return Text.translatable("stratos.radius.cancel");
    }

    @Override
    protected Text hint() {
        return this.problem;
    }

    @Override
    protected int hintColour() {
        return AureliaPalette.DANGER;
    }

    @Override
    protected void build() {
        if (this.field == null) {
            this.field = new TextFieldWidget(this.textRenderer, 0, 0, 100, 18, Text.translatable("stratos.radius.title"));
            this.field.setTextPredicate(text -> text.matches("[0-9]{0,6}(\\.[0-9]?)?"));
            this.field.setText(RoadSettings.format(StratosTools.roadSettings().radius()));
        }
        OptionList list = addDrawableChild(new OptionList(this.body, accent()).set(List.of(
                Option.info(() -> Text.translatable("stratos.radius.help", format(RoadSettings.MIN_RADIUS), format(RoadSettings.MAX_RADIUS)))
                        .colour(AureliaPalette.TEXT_DIM),
                Option.widget(() -> Text.translatable("stratos.radius.blocks"), this.field))));
        foot(Text.translatable("stratos.radius.set"), true, this::set);
        setFocused(list);
        list.setFocused(this.field);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            set();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    void set() {
        double value;
        try {
            value = Double.parseDouble(this.field.getText());
        } catch (NumberFormatException e) {
            value = Double.NaN;
        }
        if (!StratosTools.roadSettings().setRadius(value)) {
            this.problem = Text.translatable("stratos.radius.invalid", format(RoadSettings.MIN_RADIUS), format(RoadSettings.MAX_RADIUS));
            return;
        }
        StratosTools.session().settingsChanged();
        close();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static String format(double value) {
        return value >= 1 ? String.format(Locale.ROOT, "%,.0f", value) : RoadSettings.format(value);
    }
}
