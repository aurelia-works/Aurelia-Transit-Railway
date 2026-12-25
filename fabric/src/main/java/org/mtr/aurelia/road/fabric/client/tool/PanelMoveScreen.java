package org.mtr.aurelia.road.fabric.client.tool;

import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaFont;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.road.tool.PanelPlace;

/**
 * Moving the tool panel (2026-11-26), like Xaero's HUD editor: the panel shows where it is, the player drags it with the
 * left button, a right click puts it back at the top right, and Esc or Done keeps the place. Opened from the hub's
 * Settings. With no tool in hand an outline of the panel's size stands in for it.
 */
public final class PanelMoveScreen extends Screen {
    /** The stand-in outline's height while no panel is drawn: about a road tool's panel. */
    private static final int STAND_IN_HEIGHT = 120;
    /** The edge drawn round the panel: the colour of the building line. */
    private static final int OUTLINE = AureliaPalette.LINE_BUILD;

    private final Screen parent;
    /** Where the press landed inside the panel, while dragging. */
    private int grabX;
    private int grabY;
    private boolean dragging;

    public PanelMoveScreen(Screen parent) {
        super(Text.translatable("stratos.panel_move.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int y = this.height / 2 + 14;
        addDrawableChild(new AureliaButton(new org.mtr.aurelia.client.ui.Box(this.width / 2 - 84, y, 82, 18), Text.translatable("stratos.panel_move.reset"), false,
                () -> ToolHud.setPlace(PanelPlace.DEFAULT)));
        addDrawableChild(new AureliaButton(new org.mtr.aurelia.client.ui.Box(this.width / 2 + 2, y, 82, 18), ScreenTexts.DONE, true, this::close));
    }

    @Override
    public void render(DrawContext graphics, int mouseX, int mouseY, float delta) {
        ToolHud.Box box = panel();
        if (ToolHud.panelBox().isEmpty()) {
            graphics.fill(box.x(), box.y(), box.x() + box.width(), box.bottom(), 0x66000000);
        }
        graphics.drawBorder(box.x() - 1, box.y() - 1, box.width() + 2, box.height() + 2, OUTLINE);
        Text help = Text.translatable("stratos.panel_move.help");
        int textWidth = AureliaFont.ui().getWidth(help);
        int y = this.height / 2;
        AureliaChrome.panel(graphics, (this.width - textWidth) / 2 - 7, y - 5, textWidth + 14, 18, AureliaPalette.SURFACE);
        graphics.drawTextWithShadow(AureliaFont.ui(), help, (this.width - textWidth) / 2, y, AureliaPalette.TEXT);
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        ToolHud.Box box = panel();
        if (button == 1) {
            ToolHud.setPlace(PanelPlace.DEFAULT);
            return true;
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0 && mouseX >= box.x() && mouseX < box.x() + box.width() && mouseY >= box.y() && mouseY < box.bottom()) {
            this.grabX = (int) mouseX - box.x();
            this.grabY = (int) mouseY - box.y();
            this.dragging = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (this.dragging && button == 0) {
            ToolHud.setPlace(PanelPlace.at((int) mouseX - this.grabX, (int) mouseY - this.grabY, this.width, this.height));
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        this.dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void close() {
        if (this.client != null) {
            this.client.setScreen(this.parent);
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    /** Where the panel is now: where the last frame drew it, or the stand-in's place. */
    private ToolHud.Box panel() {
        return ToolHud.panelBox().orElseGet(() -> {
            PanelPlace place = ToolHud.place();
            int x = place.moved() ? place.left(this.width, ToolHud.WIDTH, ToolHud.MARGIN) : this.width - ToolHud.MARGIN - ToolHud.WIDTH;
            int y = place.moved() ? place.top(this.height, STAND_IN_HEIGHT, ToolHud.MARGIN, this.height - ToolHud.HOTBAR) : ToolHud.MARGIN;
            return new ToolHud.Box(x, y, ToolHud.WIDTH, STAND_IN_HEIGHT);
        });
    }
}
