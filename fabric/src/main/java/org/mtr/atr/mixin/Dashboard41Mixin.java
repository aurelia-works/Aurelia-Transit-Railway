package org.mtr.atr.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ClickableWidget;
import org.mtr.aurelia.dashboard.Dashboard41;
import org.mtr.aurelia.dashboard.Dashboard41Access;
import org.mtr.aurelia.dashboard.DashboardCameraAccess;
import org.mtr.aurelia.dashboard.WidgetMapCameraAccess;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.TextFieldWidgetExtension;
import org.mtr.mapping.mapper.TexturedButtonWidgetExtension;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.IGui;
import org.mtr.mod.screen.DashboardList;
import org.mtr.mod.screen.DashboardListItem;
import org.mtr.mod.screen.DashboardScreen;
import org.mtr.mod.screen.WidgetColorSelector;
import org.mtr.mod.screen.WidgetMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/**
 * Lays MTR's dashboard out the way MTR 4.1 does when the "Dashboard layout" Look switch is on: a thin top bar with the
 * Stations / Routes / Depots tabs (ATR adds Homes and Landmarks) and the map buttons, the list down the left, the map in
 * between, and a bottom bar with the transport modes and the dashboard's other buttons ({@link Dashboard41}). It only moves
 * MTR's widgets after MTR has placed them; MTR's methods are unchanged.
 */
@Mixin(value = DashboardScreen.class, remap = false)
public abstract class Dashboard41Mixin implements Dashboard41Access {

	@Shadow
	@Final
	private WidgetMap widgetMap;
	@Shadow
	@Final
	private DashboardList dashboardList;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonTabStations;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonTabRoutes;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonTabDepots;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonAddStation;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonAddRoute;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonAddDepot;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonDoneEditingStation;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonDoneEditingRoute;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonDoneEditingRouteDestination;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonZoomIn;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonZoomOut;
	@Shadow
	@Final
	private TexturedButtonWidgetExtension buttonMapTopView;
	@Shadow
	@Final
	private TexturedButtonWidgetExtension buttonMapCurrentY;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonRailActions;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonOptions;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonTransportSystemMap;
	@Shadow
	@Final
	private ButtonWidgetExtension buttonResourcePackCreator;
	@Shadow
	@Final
	private TextFieldWidgetExtension textFieldName;
	@Shadow
	@Final
	private TextFieldWidgetExtension textFieldCustomDestination;
	@Shadow
	@Final
	private WidgetColorSelector colorSelector;

	@Shadow
	private void onEdit(DashboardListItem dashboardListItem, int index) {
	}

	@Shadow
	private void onDrawArea(DashboardListItem dashboardListItem, int index) {
	}

	@Shadow
	private void onDelete(DashboardListItem dashboardListItem, int index) {
	}

	/** MTR's private {@code DashboardScreen.COLOR_WIDTH}. */
	@Unique
	private static final int COLOR_WIDTH = 48;

	// No field initialisers: with MAGIC also mixing into DashboardScreen they were left unrun (see AureliaDashboardMixin).
	@Unique
	private int atr$pinTab;
	@Unique
	private int atr$tabsEnd;
	@Unique
	private int atr$bottomRight;

	@Inject(method = "init2", at = @At("TAIL"))
	private void atr$layout41(CallbackInfo ci) {
		if (!Dashboard41.active()) {
			atr$pinTab = Dashboard41.PINS_NONE;
			dashboardList.setChromeHidden(false);
			Dashboard41.nameBottom(buttonTransportSystemMap, buttonRailActions, buttonResourcePackCreator, buttonOptions);
			return;
		}
		final MinecraftClient client = MinecraftClient.getInstance();
		final int width = client.getWindow().getScaledWidth();
		final int height = client.getWindow().getScaledHeight();
		final int bar = Dashboard41.BAR;
		final int panel = IGui.PANEL_WIDTH;

		widgetMap.setPositionAndSize(panel, bar, width - panel, height - bar * 2);

		// top bar: MTR's tabs, the map buttons at the right
		int x = 0;
		x = atr$tab(buttonTabStations, x);
		x = atr$tab(buttonTabRoutes, x);
		x = atr$tab(buttonTabDepots, x);
		atr$tabsEnd = x;
		IDrawing.setPositionAndWidth(buttonMapCurrentY, width - bar * 4, 0, bar);
		IDrawing.setPositionAndWidth(buttonMapTopView, width - bar * 3, 0, bar);
		IDrawing.setPositionAndWidth(buttonZoomIn, width - bar * 2, 0, bar);
		IDrawing.setPositionAndWidth(buttonZoomOut, width - bar, 0, bar);

		// the list's own buttons sit at the bottom of the left panel, above the bottom bar
		final int panelBottom = height - bar * 2;
		for (final ButtonWidgetExtension button : new ButtonWidgetExtension[]{buttonAddStation, buttonAddRoute, buttonAddDepot, buttonDoneEditingStation, buttonDoneEditingRoute, buttonDoneEditingRouteDestination}) {
			IDrawing.setPositionAndWidth(button, 0, panelBottom, panel);
		}
		final int fieldY = panelBottom - IGui.SQUARE_SIZE - IGui.TEXT_FIELD_PADDING / 2;
		IDrawing.setPositionAndWidth(textFieldName, IGui.TEXT_FIELD_PADDING / 2, fieldY, panel - COLOR_WIDTH - IGui.TEXT_FIELD_PADDING);
		IDrawing.setPositionAndWidth(textFieldCustomDestination, IGui.TEXT_FIELD_PADDING / 2, fieldY, panel - IGui.TEXT_FIELD_PADDING);
		IDrawing.setPositionAndWidth(colorSelector, panel - COLOR_WIDTH + IGui.TEXT_FIELD_PADDING / 2, fieldY, COLOR_WIDTH - IGui.TEXT_FIELD_PADDING);

		// bottom bar, right to left: Options, the resource pack creator, operations, the system map
		final ButtonWidgetExtension[] bottom = {buttonTransportSystemMap, buttonRailActions, buttonResourcePackCreator, buttonOptions};
		final int[] widths = Dashboard41.fitBottom(width, bottom);
		int right = width;
		for (int i = bottom.length - 1; i >= 0; i--) {
			right -= widths[i];
			IDrawing.setPositionAndWidth(bottom[i], right, height - bar, widths[i]);
		}
		atr$bottomRight = right;
		atr$fitList();
	}

	@Unique
	private int atr$tab(ButtonWidgetExtension tab, int x) {
		final int tabWidth = Dashboard41.labelWidth(tab);
		IDrawing.setPositionAndWidth(tab, x, 0, tabWidth);
		return x + tabWidth;
	}

	/** MTR sizes the list for its own bottom row on every tab change; the bottom bar takes one more row. */
	@Inject(method = "toggleButtons", at = @At("TAIL"))
	private void atr$fitListAfterToggle(CallbackInfo ci) {
		atr$fitList();
	}

	@Unique
	private void atr$fitList() {
		if (Dashboard41.active()) {
			// MTR's own sum from toggleButtons, less one bar; worked out again so calling this twice is harmless
			final int height = MinecraftClient.getInstance().getWindow().getScaledHeight();
			final boolean fields = textFieldName.visible || textFieldCustomDestination.visible;
			dashboardList.setChromeHidden(!atr$editing());
			dashboardList.height = Math.max(IGui.SQUARE_SIZE, height - IGui.SQUARE_SIZE * 2 - (fields ? IGui.SQUARE_SIZE + IGui.TEXT_FIELD_PADDING : 0) - Dashboard41.BAR);
		}
		if (atr$pinTab != Dashboard41.PINS_NONE) {
			buttonAddStation.visible = false;
			buttonAddRoute.visible = false;
			buttonAddDepot.visible = false;
		}
	}

	/** The bars and the mode title, drawn over the map with the left panel, under the buttons. */
	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lorg/mtr/mapping/mapper/GuiDrawing;finishDrawingRectangle()V", shift = At.Shift.AFTER))
	private void atr$drawBars(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if (Dashboard41.active()) {
			final DrawContext context = ((GraphicsHolderDrawContext) (Object) graphicsHolder).atr$getDrawContext();
			Dashboard41.drawBars(context, (DashboardScreen) (Object) this, atr$tabsEnd);
		}
	}

	/** ATR's list ({@code NetworkPanel}) takes the place of MTR's, except while MTR edits an area or a line. */
	@Redirect(method = "render", at = @At(value = "INVOKE", target = "Lorg/mtr/mod/screen/DashboardList;render(Lorg/mtr/mapping/mapper/GraphicsHolder;)V"))
	private void atr$listOrPins(DashboardList list, GraphicsHolder graphicsHolder, GraphicsHolder same, int mouseX, int mouseY, float delta) {
		if (!Dashboard41.active() || atr$editing()) {
			list.render(graphicsHolder);
		}
	}

	/** Picking Stations, Routes or Depots closes Homes or Landmarks. */
	@Inject(method = "onSelectTab", at = @At("HEAD"))
	private void atr$closePins(CallbackInfo ci) {
		atr$pinTab = Dashboard41.PINS_NONE;
	}

	@Unique
	private boolean atr$editing() {
		return ((DashboardCameraAccess) (Object) this).atr$isEditing();
	}

	@Override
	public int atr$pinTab() {
		return atr$pinTab;
	}

	@Override
	public void atr$setPinTab(int pinTab) {
		atr$pinTab = pinTab;
		if (pinTab != Dashboard41.PINS_NONE) {
			// none of MTR's tabs is the open one now
			buttonTabStations.active = true;
			buttonTabRoutes.active = true;
			buttonTabDepots.active = true;
		}
		atr$fitList();
	}

	@Override
	public int atr$tabsEnd() {
		return atr$tabsEnd;
	}

	@Override
	public void atr$placeTopTabs(ClickableWidget homes, ClickableWidget landmarks) {
		final int width = MinecraftClient.getInstance().getWindow().getScaledWidth();
		final int bar = Dashboard41.BAR;
		final ClickableWidget[] tabs = {buttonTabStations, buttonTabRoutes, buttonTabDepots, homes, landmarks};
		final boolean roomy = Dashboard41.topFits(width, tabs);
		if (!roomy) {
			// a small window: zoom goes to the corner of the map, so every tab keeps its whole name
			final int mapBottom = MinecraftClient.getInstance().getWindow().getScaledHeight() - bar;
			IDrawing.setPositionAndWidth(buttonMapCurrentY, width - bar * 2, 0, bar);
			IDrawing.setPositionAndWidth(buttonMapTopView, width - bar, 0, bar);
			IDrawing.setPositionAndWidth(buttonZoomIn, width - bar, mapBottom - bar * 2, bar);
			IDrawing.setPositionAndWidth(buttonZoomOut, width - bar, mapBottom - bar, bar);
		}
		atr$tabsEnd = Dashboard41.placeTop(width, roomy ? 4 : 2, tabs);
	}

	@Override
	public int atr$bottomRight() {
		return atr$bottomRight;
	}

	@Override
	public int atr$openTab() {
		if (atr$pinTab != Dashboard41.PINS_NONE) {
			return atr$pinTab == Dashboard41.PINS_HOMES ? Dashboard41.TAB_HOMES : Dashboard41.TAB_LANDMARKS;
		}
		// MTR greys out the button of the open tab
		return !buttonTabRoutes.active ? Dashboard41.TAB_ROUTES : !buttonTabDepots.active ? Dashboard41.TAB_DEPOTS : Dashboard41.TAB_STATIONS;
	}

	@Override
	public ClickableWidget atr$openTabButton() {
		return switch (atr$openTab()) {
			case Dashboard41.TAB_STATIONS -> buttonTabStations;
			case Dashboard41.TAB_ROUTES -> buttonTabRoutes;
			case Dashboard41.TAB_DEPOTS -> buttonTabDepots;
			default -> null;
		};
	}

	@Override
	public boolean atr$hasAddButton() {
		return buttonAddStation.visible || buttonAddRoute.visible || buttonAddDepot.visible;
	}

	@Override
	public WidgetMapCameraAccess atr$camera() {
		return (WidgetMapCameraAccess) (Object) widgetMap;
	}

	@Override
	public boolean atr$mapMenuOpen() {
		return atr$camera().atr$menuOpen();
	}

	@Override
	public Consumer<DashboardListItem> atr$edit() {
		return item -> onEdit(item, 0);
	}

	@Override
	public Consumer<DashboardListItem> atr$redraw() {
		return item -> onDrawArea(item, 0);
	}

	@Override
	public Consumer<DashboardListItem> atr$delete() {
		return item -> onDelete(item, 0);
	}

	@Override
	public DashboardList atr$dashboardList() {
		return dashboardList;
	}
}
