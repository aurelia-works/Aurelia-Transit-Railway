package org.mtr.atr.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.AureliaClient;
import org.mtr.aurelia.client.map.LineMap;
import org.mtr.aurelia.client.map.MapButton;
import org.mtr.aurelia.client.map.MapPinLayer;
import org.mtr.aurelia.client.map.PinMenu;
import org.mtr.aurelia.dashboard.Dashboard41;
import org.mtr.aurelia.dashboard.DashboardLayout;
import org.mtr.aurelia.dashboard.DashboardMapLayers;
import org.mtr.aurelia.dashboard.DashboardMapState;
import org.mtr.aurelia.dashboard.NetworkPanel;
import org.mtr.aurelia.dashboard.WidgetMapCameraAccess;
import org.mtr.libraries.it.unimi.dsi.fastutil.doubles.DoubleDoubleImmutablePair;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntIntImmutablePair;
import org.mtr.mapping.holder.ClientPlayerEntity;
import org.mtr.mapping.holder.MutableText;
import org.mtr.mapping.holder.World;
import org.mtr.mapping.mapper.ClickableWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.screen.WidgetMap;
import org.mtr.mod.screen.WorldMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Exposes {@link WidgetMap}'s center/zoom for unified dashboard mode switching and shifts top-right cursor coordinates
 * below the unified mode switcher bar so nothing overlaps at {@code 854x480} or {@code 1080p}.
 * <p>
 * The ground under MTR's overlays is ATR's explored map of the whole world ({@link DashboardMapLayers}). MTR's
 * {@link WorldMap}, which only pictures the loaded chunks by reading them block by block on the render thread, now
 * runs only for the "current Y" view, the one thing the explored map does not show.
 */
@Mixin(value = WidgetMap.class, remap = false)
public abstract class DashboardMapMixin extends ClickableWidgetExtension implements WidgetMapCameraAccess {

	@Shadow
	private double scale;

	@Shadow
	private double centerX;

	@Shadow
	private double centerY;

	@Shadow
	private boolean showStations;

	@Shadow
	private IntIntImmutablePair drawArea1;

	@Shadow
	private IntIntImmutablePair drawArea2;

	@Unique
	private final PinMenu atr$pinMenu = new PinMenu();

	/** MTR is editing an area or a route (its own map state is a private enum), so a right-click is MTR's. */
	@Unique
	private boolean atr$editing;

	@Unique
	private boolean atr$editingRoute;

	@Unique
	private Text atr$hint;

	protected DashboardMapMixin(int x, int y, int width, int height) {
		super(x, y, width, height);
	}

	@Override
	public double atr$centerX() {
		return this.centerX;
	}

	@Override
	public double atr$centerZ() {
		return this.centerY;
	}

	@Override
	public double atr$scale() {
		return this.scale;
	}

	@Override
	public void atr$setView(double nextCenterX, double nextCenterZ, double nextScale) {
		final DashboardMapState clamped = new DashboardMapState(nextCenterX, nextCenterZ, nextScale, false);
		this.centerX = clamped.centerX();
		this.centerY = clamped.centerZ();
		this.scale = clamped.scale();
	}

	@Override
	public boolean atr$menuOpen() {
		return this.atr$pinMenu.isOpen();
	}

	/** The panel floats over the map: what is on it is not the map's to take. */
	@Inject(method = "isMouseOver2", at = @At("HEAD"), cancellable = true)
	private void atr$underPanel(double mouseX, double mouseY, CallbackInfoReturnable<Boolean> cir) {
		if (NetworkPanel.covers(mouseX, mouseY)) {
			cir.setReturnValue(false);
		}
	}

	/** MTR's words about what to click. ATR's layout writes them on a plate over the network ({@link DashboardMapLayers}). */
	@Redirect(method = "render", at = @At(value = "INVOKE", target = "Lorg/mtr/mapping/mapper/GraphicsHolder;drawText(Lorg/mtr/mapping/holder/MutableText;IIIZI)V"))
	private void atr$editHint(GraphicsHolder graphicsHolder, MutableText text, int x, int y, int color, boolean shadow, int light) {
		this.atr$hint = text.data;
		if (!Dashboard41.active()) {
			graphicsHolder.drawText(text, x, this.getY2() + DashboardLayout.editHintY(AureliaClient.isMagicLoaded()), color, shadow, light);
		}
	}

	/** {@link LineMap} names the stations, where the name covers nothing. */
	@Inject(method = "drawAreas", at = @At("HEAD"), cancellable = true)
	private void atr$namesFromLineMap(CallbackInfo ci) {
		ci.cancel();
	}

	@ModifyArg(
			method = "drawMousePositionText",
			at = @At(value = "INVOKE", target = "Lorg/mtr/mapping/mapper/GraphicsHolder;drawText(Ljava/lang/String;IIIZI)V"),
			index = 2
	)
	private int atr$offsetMousePositionBelowBar(int y) {
		return this.getY2() + DashboardLayout.MOUSE_COORDS_Y;
	}

	/** ATR's own layout writes them at the foot of the map, on a plate that reads on any ground. */
	@Inject(method = "drawMousePositionText", at = @At("HEAD"), cancellable = true)
	private void atr$noCoordinates(GraphicsHolder graphicsHolder, DoubleDoubleImmutablePair mouseWorldPos, CallbackInfo ci) {
		if (Dashboard41.active()) {
			ci.cancel();
		}
	}

	@Unique
	private LineMap.View atr$view() {
		return new LineMap.View(this.getX2(), this.getY2(), this.width, this.height, this.centerX, this.centerY, this.scale, Dashboard41.active() ? Dashboard41.panelBox(this.width, this.height).right() : 0, Dashboard41.active() ? MapButton.SIZE + Dashboard41.MARGIN : 0);
	}

	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lorg/mtr/mod/screen/WorldMap;forEachTile(Ljava/util/function/Consumer;)V"))
	private void atr$drawExploredGround(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		final DrawContext context = ((GraphicsHolderDrawContext) (Object) graphicsHolder).atr$getDrawContext();
		DashboardMapLayers.ground(context, this.atr$view());
	}

	@Redirect(method = "render", at = @At(value = "INVOKE", target = "Lorg/mtr/mod/screen/WorldMap;tick(Lorg/mtr/mapping/holder/World;Lorg/mtr/mapping/holder/ClientPlayerEntity;F)V"))
	private void atr$scanOnlyForCurrentY(WorldMap map, World world, ClientPlayerEntity player, float delta) {
		if (map.isMapOverlayMode(WorldMap.MapOverlayMode.CURRENT_Y)) {
			map.tick(world, player, delta);
		}
	}

	@Redirect(method = "setMapOverlayMode", at = @At(value = "INVOKE", target = "Lorg/mtr/mod/screen/WorldMap;updateMap(Lorg/mtr/mapping/holder/World;Lorg/mtr/mapping/holder/ClientPlayerEntity;)V"))
	private void atr$rescanOnlyForCurrentY(WorldMap map, World world, ClientPlayerEntity player) {
		if (map.isMapOverlayMode(WorldMap.MapOverlayMode.CURRENT_Y)) {
			map.updateMap(world, player);
		} else {
			map.disposeImages();
		}
	}

	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lorg/mtr/mod/screen/WidgetMap;drawMousePositionText(Lorg/mtr/mapping/mapper/GraphicsHolder;Lorg/mtr/libraries/it/unimi/dsi/fastutil/doubles/DoubleDoubleImmutablePair;)V"))
	private void atr$drawNetwork(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		final DrawContext context = ((GraphicsHolderDrawContext) (Object) graphicsHolder).atr$getDrawContext();
		final LineMap.View view = this.atr$view();
		// under MTR's other layout nobody else reads the network for the map
		if (!Dashboard41.active()) {
			NetworkPanel.readForMap();
		}
		DashboardMapLayers.network(context, view, this.showStations, !this.atr$editing ? null : Dashboard41.active() ? this.atr$hint : Text.empty(), mouseX, mouseY);
		if (this.atr$editing && !this.atr$editingRoute && this.drawArea1 != null && this.drawArea2 != null) {
			DashboardMapLayers.drawn(context, view, this.drawArea1.leftInt(), this.drawArea1.rightInt(), this.drawArea2.leftInt(), this.drawArea2.rightInt());
		}
		if (Dashboard41.active()) {
			DashboardMapLayers.coordinates(context, view, mouseX, mouseY);
		}
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void atr$drawPinMenu(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if (this.atr$pinMenu.isOpen()) {
			final DrawContext context = ((GraphicsHolderDrawContext) (Object) graphicsHolder).atr$getDrawContext();
			final MinecraftClient client = MinecraftClient.getInstance();
			this.atr$pinMenu.render(context, mouseX, mouseY, client.getWindow().getScaledWidth(), client.getWindow().getScaledHeight());
		}
	}

	@Inject(method = {"startEditingArea", "startEditingRoute"}, at = @At("HEAD"))
	private void atr$startEditing(CallbackInfo ci) {
		this.atr$editing = true;
		this.atr$pinMenu.close();
	}

	@Inject(method = "startEditingRoute", at = @At("HEAD"))
	private void atr$startEditingRoute(CallbackInfo ci) {
		this.atr$editingRoute = true;
	}

	@Inject(method = "startEditingArea", at = @At("HEAD"))
	private void atr$startEditingArea(CallbackInfo ci) {
		this.atr$editingRoute = false;
	}

	@Inject(method = "stopEditing", at = @At("HEAD"))
	private void atr$stopEditing(CallbackInfo ci) {
		this.atr$editing = false;
	}

	/** Right-click opens the home and landmark menu, except while MTR edits an area or route; while it is open, a click goes to it and nowhere else. */
	@Inject(method = "mouseClicked2", at = @At("HEAD"), cancellable = true)
	private void atr$pinMenuClick(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
		if (this.atr$editing) {
			if (Dashboard41.active() && this.atr$editingRoute && this.scale < DashboardMapLayers.PLATFORMS_FROM && this.isMouseOver2(mouseX, mouseY)) {
				// too far out to aim at a platform: the click moves in on the station ({@code NetworkPanel})
				cir.setReturnValue(true);
			}
			return;
		}
		if (this.atr$pinMenu.click(mouseX, mouseY)) {
			cir.setReturnValue(true);
		} else if (button == 1 && this.isMouseOver2(mouseX, mouseY)) {
			final int worldX = (int) Math.floor((mouseX - this.getX2() - this.width / 2.0) / this.scale + this.centerX);
			final int worldZ = (int) Math.floor((mouseY - this.getY2() - this.height / 2.0) / this.scale + this.centerY);
			this.atr$pinMenu.open((int) mouseX, (int) mouseY, worldX, worldZ, MapPinLayer.hit(mouseX, mouseY, this.getX2(), this.getY2(), this.width, this.height, this.centerX, this.centerY, this.scale));
			cir.setReturnValue(true);
		} else if (button == 0 && Dashboard41.active() && this.scale < DashboardMapLayers.PLATFORMS_FROM && this.isMouseOver2(mouseX, mouseY)) {
			// a platform is smaller than the pointer here: the click is for the station or line ({@code NetworkPanel}), not for its editor
			cir.setReturnValue(true);
		}
	}
}
