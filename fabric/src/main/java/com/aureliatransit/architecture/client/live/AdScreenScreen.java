package com.aureliatransit.architecture.client.live;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.ui.AureliaPalette;
import com.aureliatransit.architecture.live.AdScreenBlockEntity;
import com.aureliatransit.architecture.live.AdScreenConfig;
import com.aureliatransit.architecture.live.LiveSystems;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import org.mtr.atr.compat.ClientCompat;

/**
 * Editor of an ad screen: the slides (web links, or pictures picked in the file browser or dragged onto the window),
 * picture size in blocks, seconds per slide, glow, and this client's "web pictures" switch. Saved when it closes.
 */
final class AdScreenScreen extends Screen {

	private static final int[] SIZES = {1, 2, 3, 4, 5, 6, 8, 10, 12, 16};
	private static final int[] SECONDS = {3, 5, 8, 10, 15, 20, 30, 60};
	private static final int ROWS = 6;
	private static final int PANEL = 320;

	private final BlockPos pos;
	private final AdScreenBlockEntity screen;
	private final List<String> slides;
	private int pictureWidth;
	private int pictureHeight;
	private int seconds;
	private boolean glow;
	private int page;
	private Text status = Text.empty();
	private TextFieldWidget linkField;
	private final List<ClickableWidget> rowWidgets = new ArrayList<>();
	private boolean saved;
	private boolean editable;

	AdScreenScreen(BlockPos pos, AdScreenBlockEntity screen) {
		super(tr("title"));
		this.pos = pos;
		this.screen = screen;
		final AdScreenConfig config = screen.config();
		this.slides = new ArrayList<>(config.slides());
		this.pictureWidth = config.width();
		this.pictureHeight = config.height();
		this.seconds = config.seconds();
		this.glow = config.glow();
	}

	private static Text tr(String key, Object... args) {
		return Text.translatable("screen." + AureliaTransitArchitecture.MOD_ID + ".ad_screen_" + key, args);
	}

	private int left() {
		return width / 2 - PANEL / 2;
	}

	private int top() {
		return Math.max(24, height / 2 - 118);
	}

	@Override
	protected void init() {
		final int x = left();
		int y = top();
		editable = ClientOperators.isOperator(client);
		addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, button -> close()).dimensions(width / 2 - 100, height - 28, 200, 20).build());
		if (!editable) {
			addWebToggle(width / 2 - PANEL / 4, height / 2);
			return;
		}
		final int quarter = PANEL / 4;
		addDrawableChild(ButtonWidget.builder(tr("width", pictureWidth), button -> {
			pictureWidth = next(SIZES, pictureWidth);
			button.setMessage(tr("width", pictureWidth));
		}).dimensions(x, y, quarter - 2, 20).build());
		addDrawableChild(ButtonWidget.builder(tr("height", pictureHeight), button -> {
			pictureHeight = next(SIZES, pictureHeight);
			button.setMessage(tr("height", pictureHeight));
		}).dimensions(x + quarter, y, quarter - 2, 20).build());
		addDrawableChild(ButtonWidget.builder(tr("seconds", seconds), button -> {
			seconds = next(SECONDS, seconds);
			button.setMessage(tr("seconds", seconds));
		}).dimensions(x + quarter * 2, y, quarter - 2, 20).build());
		addDrawableChild(ButtonWidget.builder(onOff("glow", glow), button -> {
			glow = !glow;
			button.setMessage(onOff("glow", glow));
		}).dimensions(x + quarter * 3, y, quarter, 20).build());
		y += 26;

		linkField = addDrawableChild(new TextFieldWidget(textRenderer, x, y, PANEL - 64, 20, tr("link")));
		linkField.setMaxLength(AdScreenConfig.MAX_LINK);
		linkField.setPlaceholder(tr("link_hint"));
		addDrawableChild(ButtonWidget.builder(tr("add"), button -> addLink()).dimensions(x + PANEL - 60, y, 60, 20).build());
		y += 24;
		addDrawableChild(ButtonWidget.builder(tr("choose"), button -> chooseFiles()).dimensions(x, y, PANEL / 2 - 2, 20).build());
		addWebToggle(x + PANEL / 2, y);
		refreshRows();
	}

	private void addWebToggle(int x, int y) {
		addDrawableChild(ButtonWidget.builder(onOff("web", AdImageCache.webPictures()), button -> {
			AdImageCache.setWebPictures(!AdImageCache.webPictures());
			button.setMessage(onOff("web", AdImageCache.webPictures()));
		}).dimensions(x, y, PANEL / 2, 20).build());
	}

	private int rowsTop() {
		return top() + 26 + 24 + 24 + 16;
	}

	private void refreshRows() {
		for (final ClickableWidget widget : rowWidgets) {
			remove(widget);
		}
		rowWidgets.clear();
		final int pages = Math.max(1, (slides.size() + ROWS - 1) / ROWS);
		page = Math.max(0, Math.min(page, pages - 1));
		final int x = left();
		final int y = rowsTop();
		for (int i = 0; i < ROWS; i++) {
			final int index = page * ROWS + i;
			if (index >= slides.size()) {
				break;
			}
			final int rowY = y + i * 20;
			final ButtonWidget up = ButtonWidget.builder(Text.literal("↑"), button -> {
				final String moved = slides.remove(index);
				slides.add(index - 1, moved);
				refreshRows();
			}).dimensions(x + PANEL - 42, rowY, 20, 18).build();
			up.active = index > 0;
			rowWidgets.add(addDrawableChild(up));
			rowWidgets.add(addDrawableChild(ButtonWidget.builder(Text.literal("✕"), button -> {
				slides.remove(index);
				refreshRows();
			}).dimensions(x + PANEL - 20, rowY, 20, 18).build()));
		}
		final int pagerY = y + ROWS * 20 + 2;
		final ButtonWidget back = ButtonWidget.builder(Text.literal("<"), button -> {
			page--;
			refreshRows();
		}).dimensions(x, pagerY, 30, 18).build();
		back.active = page > 0;
		rowWidgets.add(addDrawableChild(back));
		final ButtonWidget forward = ButtonWidget.builder(Text.literal(">"), button -> {
			page++;
			refreshRows();
		}).dimensions(x + PANEL - 30, pagerY, 30, 18).build();
		forward.active = page < pages - 1;
		rowWidgets.add(addDrawableChild(forward));
	}

	private void addLink() {
		final String link = linkField.getText().trim();
		if (!AdScreenConfig.validSlide(link) || link.startsWith(AdScreenConfig.UPLOAD)) {
			status = tr("bad_link");
			return;
		}
		if (addSlide(link)) {
			linkField.setText("");
		}
	}

	private boolean addSlide(String slide) {
		if (slides.size() >= AdScreenConfig.MAX_SLIDES) {
			status = tr("full", AdScreenConfig.MAX_SLIDES);
			return false;
		}
		slides.add(slide);
		page = (slides.size() - 1) / ROWS;
		status = Text.empty();
		refreshRows();
		return true;
	}

	private void chooseFiles() {
		// the native dialog blocks its thread, so keep it off the render thread
		final Thread thread = new Thread(() -> {
			final String chosen;
			try (MemoryStack stack = MemoryStack.stackPush()) {
				final PointerBuffer filters = stack.mallocPointer(4);
				filters.put(stack.UTF8("*.png")).put(stack.UTF8("*.jpg")).put(stack.UTF8("*.jpeg")).put(stack.UTF8("*.gif"));
				filters.flip();
				chosen = TinyFileDialogs.tinyfd_openFileDialog(tr("choose").getString(), null, filters, "Pictures", true);
			}
			if (chosen != null) {
				final List<Path> paths = new ArrayList<>();
				for (final String part : chosen.split("\\|")) {
					paths.add(Path.of(part));
				}
				MinecraftClient.getInstance().execute(() -> uploadAll(paths));
			}
		}, "Aurelia ad picture chooser");
		thread.setDaemon(true);
		thread.start();
	}

	@Override
	public void filesDragged(List<Path> paths) {
		uploadAll(paths);
	}

	private void uploadAll(List<Path> paths) {
		if (!editable || !ClientOperators.isOperator(client)) {
			return;
		}
		for (final Path path : paths) {
			status = tr("uploading", path.getFileName().toString());
			AdImageCache.upload(path, pos, slide -> {
				if (saved) {
					addAfterClose(slide);
					return;
				}
				if (!slides.contains(slide)) {
					addSlide(slide);
				}
				status = tr("uploaded", path.getFileName().toString());
			}, error -> status = Text.literal(error));
		}
	}

	/** An upload that finished after the editor closed: add it to what the screen has now and save that. */
	private void addAfterClose(String slide) {
		if (screen.isRemoved() || !ClientOperators.isOperator(client)) {
			return;
		}
		final AdScreenConfig current = screen.config();
		if (current.slides().contains(slide) || current.slides().size() >= AdScreenConfig.MAX_SLIDES) {
			return;
		}
		final List<String> grown = new ArrayList<>(current.slides());
		grown.add(slide);
		final AdScreenConfig config = new AdScreenConfig(grown, current.width(), current.height(), current.seconds(), current.glow()).sanitized();
		ClientPlayNetworking.send(LiveSystems.UPDATE_AD_SCREEN, LiveSystems.writeAdScreenUpdate(pos, config));
	}

	private static Text onOff(String key, boolean on) {
		return tr(key, on ? ScreenTexts.ON : ScreenTexts.OFF);
	}

	private static int next(int[] values, int current) {
		for (final int value : values) {
			if (value > current) {
				return value;
			}
		}
		return values[0];
	}

	private Text label(String slide) {
		if (slide.startsWith(AdScreenConfig.UPLOAD)) {
			return tr("uploaded_picture", slide.substring(AdScreenConfig.UPLOAD.length(), AdScreenConfig.UPLOAD.length() + 8));
		}
		final String shown = slide.replaceFirst("^https?://", "");
		return Text.literal(textRenderer.trimToWidth(shown, PANEL - 70));
	}

	@Override
	public void tick() {
		if (screen.isRemoved()) {
			close();
		}
	}

	@Override
	public void removed() {
		if (saved || !editable || screen.isRemoved() || !ClientOperators.isOperator(client)) {
			return;
		}
		saved = true;
		final AdScreenConfig config = new AdScreenConfig(slides, pictureWidth, pictureHeight, seconds, glow).sanitized();
		if (!config.equals(screen.config())) {
			ClientPlayNetworking.send(LiveSystems.UPDATE_AD_SCREEN, LiveSystems.writeAdScreenUpdate(pos, config));
		}
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		context.drawCenteredTextWithShadow(textRenderer, title, width / 2, top() - 16, AureliaPalette.TEXT);
		super.render(context, mouseX, mouseY, delta);
		if (!editable) {
			context.drawCenteredTextWithShadow(textRenderer, tr("read_only"), width / 2, height / 2 - 16, AureliaPalette.TEXT_DIM);
			return;
		}
		final int x = left();
		final int y = rowsTop();
		context.drawTextWithShadow(textRenderer, tr("slides", slides.size(), AdScreenConfig.MAX_SLIDES), x, y - 12, AureliaPalette.TEXT_DIM);
		if (slides.isEmpty()) {
			context.drawTextWithShadow(textRenderer, tr("empty"), x + 4, y + 5, AureliaPalette.TEXT_DIM);
		}
		for (int i = 0; i < ROWS; i++) {
			final int index = page * ROWS + i;
			if (index >= slides.size()) {
				break;
			}
			final String slide = slides.get(index);
			final boolean webOff = !slide.startsWith(AdScreenConfig.UPLOAD) && !AdImageCache.webPictures();
			context.drawTextWithShadow(textRenderer, Text.literal((index + 1) + ". ").append(label(slide)), x + 4, y + i * 20 + 5, webOff ? AureliaPalette.TEXT_DIM : AureliaPalette.TEXT);
		}
		final int pagerY = y + ROWS * 20 + 2;
		final int pages = Math.max(1, (slides.size() + ROWS - 1) / ROWS);
		context.drawCenteredTextWithShadow(textRenderer, Text.literal((page + 1) + "/" + pages), width / 2, pagerY + 5, AureliaPalette.TEXT);
		context.drawCenteredTextWithShadow(textRenderer, tr("drag_hint"), width / 2, pagerY + 26, AureliaPalette.TEXT_DIM);
		context.drawCenteredTextWithShadow(textRenderer, status, width / 2, pagerY + 40, AureliaPalette.TEXT);
	}
}
