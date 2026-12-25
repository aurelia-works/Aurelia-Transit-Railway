package org.mtr.aurelia.client.screen;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.map.LineMap;
import org.mtr.aurelia.client.map.MapView;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUi;
import org.mtr.core.data.Route;
import org.mtr.mod.packet.PacketFetchNetworkData;

import java.util.HashSet;
import java.util.Set;

/** The player's railway at a glance, at the top of the panel's Home: its lines on a small map and how much there is of it. Pressed, it opens the real map. */
final class NetworkCard extends ButtonWidget {

	private static final int HEIGHT = 84;
	private static final int READ_MILLIS = 2000;

	private final LineMap map = new LineMap();
	private final Text action;
	private long readAt = Long.MIN_VALUE / 2;
	private Text counts = Text.empty();

	NetworkCard(Text action, Runnable press) {
		super(0, 0, 100, HEIGHT, action, button -> press.run(), DEFAULT_NARRATION_SUPPLIER);
		this.action = action;
	}

	private void read() {
		if (AureliaMotion.now() - readAt < READ_MILLIS) {
			return;
		}
		readAt = AureliaMotion.now();
		final var data = MtrBridge.dashboardData();
		map.read(data, null);
		// the two directions of a line have one name and one colour
		final Set<String> lines = new HashSet<>();
		for (final Route route : data.routes) {
			lines.add(route.getName() + route.getColor());
		}
		counts = Text.translatable("gui.aurelia.home.network", lines.size(), data.stations.size(), data.depots.size());
	}

	/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
	protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		renderButton(context, mouseX, mouseY, delta);
	}

	protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
		read();
		final TextRenderer font = AureliaFont.ui();
		final int x = getX();
		final int y = getY();
		final int foot = 20;
		context.enableScissor(x, y, x + width, y + height);
		final double[] box = map.bounds();
		if (box == null) {
			context.fill(x, y, x + width, y + height, AureliaPalette.FIELD);
			context.drawCenteredTextWithShadow(font, Text.translatable(PacketFetchNetworkData.ensureLoaded() ? "gui.aurelia.home.network.none" : "gui.aurelia.home.loading"), x + width / 2, y + (height - foot) / 2 - 4, AureliaPalette.TEXT_DIM);
		} else {
			final int mapHeight = height - foot;
			final double scale = Math.min(4, Math.min((width - 24) / Math.max(1, box[2] - box[0]), (mapHeight - 16) / Math.max(1, box[3] - box[1])));
			final LineMap.View view = new LineMap.View(x, y, width, mapHeight, (box[0] + box[2]) / 2, (box[1] + box[3]) / 2, scale);
			MapView.sheet(context, view);
			map.draw(context, view, 0, 0, -1, -1, LineMap.Detail.PICTURE);
		}
		context.fill(x, y + height - foot, x + width, y + height, isHovered() ? AureliaPalette.RAISED_HOVER : AureliaPalette.RAISED);
		final int go = font.getWidth(action);
		final boolean both = go + font.getWidth(counts) + 28 <= width;
		context.drawText(font, action, x + 8, y + height - foot + 6, AureliaPalette.TEXT, false);
		if (both) {
			context.drawText(font, counts, x + width - 8 - font.getWidth(counts), y + height - foot + 6, AureliaPalette.TEXT_DIM, false);
		}
		context.disableScissor();
		if (isHovered() || isFocused() && AureliaUi.keyboardNavigation()) {
			AureliaChrome.frame(context, x, y, width, height, AureliaPalette.ACCENT_LIGHT);
		}
	}
}
