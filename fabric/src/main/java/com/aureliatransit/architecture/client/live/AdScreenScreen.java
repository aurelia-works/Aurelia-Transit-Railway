package com.aureliatransit.architecture.client.live;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import org.mtr.aurelia.client.ClientOperators;
import com.aureliatransit.architecture.live.AdScreenBlockEntity;
import com.aureliatransit.architecture.live.AdScreenConfig;
import com.aureliatransit.architecture.live.LiveSystems;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;

import javax.annotation.Nullable;

/**
 * Editor of an ad screen: its slides on the left; on the right, adding one (a web link, or pictures picked in the file
 * browser or dragged onto the window), picture size in blocks, seconds per slide, glow, and this client's "web pictures"
 * switch. Saved when it closes.
 */
final class AdScreenScreen extends AureliaListFrame<Integer> {

	private static final int[] SIZES = {1, 2, 3, 4, 5, 6, 8, 10, 12, 16};
	private static final int[] SECONDS = {3, 5, 8, 10, 15, 20, 30, 60};
	/** No slide picked: the right side still adds pictures and sets the screen. */
	private static final int NO_SLIDE = -1;

	private final BlockPos pos;
	private final AdScreenBlockEntity screen;
	private final List<String> slides;
	private int pictureWidth;
	private int pictureHeight;
	private int seconds;
	private boolean glow;
	private TextFieldWidget linkField;
	private boolean saved;
	private boolean editable;

	AdScreenScreen(BlockPos pos, AdScreenBlockEntity screen) {
		super(tr("title"), null);
		this.pos = pos;
		this.screen = screen;
		final AdScreenConfig config = screen.config();
		this.slides = new ArrayList<>(config.slides());
		this.pictureWidth = config.width();
		this.pictureHeight = config.height();
		this.seconds = config.seconds();
		this.glow = config.glow();
		picked = NO_SLIDE;
	}

	private static String key(String key) {
		return "screen." + AureliaTransitArchitecture.MOD_ID + ".ad_screen_" + key;
	}

	private static Text tr(String key, Object... args) {
		return Text.translatable(key(key), args);
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_WORLD;
	}

	@Override
	protected Text searchHint() {
		return null;
	}

	@Override
	protected List<PickList.Row<Integer>> rows() {
		editable = ClientOperators.isOperator(client);
		final List<PickList.Row<Integer>> rows = new ArrayList<>();
		if (editable && !slides.isEmpty()) {
			rows.add(PickList.Row.heading(tr("slides", slides.size(), AdScreenConfig.MAX_SLIDES)));
			for (int i = 0; i < slides.size(); i++) {
				final String slide = slides.get(i);
				final boolean uploaded = slide.startsWith(AdScreenConfig.UPLOAD);
				final Text name = uploaded ? tr("uploaded_picture", slide.substring(AdScreenConfig.UPLOAD.length(), AdScreenConfig.UPLOAD.length() + 8))
						: Text.literal(slide.replaceFirst("^https?://", ""));
				final boolean webOff = !uploaded && !AdImageCache.webPictures();
				rows.add(new PickList.Row<>(i, Text.literal((i + 1) + ". ").append(name), tr(uploaded ? "kind_uploaded" : webOff ? "kind_web_off" : "kind_web"), 0,
						webOff ? PickList.State.WARNING : PickList.State.NONE));
			}
		}
		return rows;
	}

	@Override
	protected Text emptyText() {
		// asked before the first rows
		return tr(ClientOperators.isOperator(client) ? "empty" : "read_only");
	}

	@Override
	protected Text pickText() {
		return Text.empty();
	}

	@Override
	protected List<Option> options(Integer index) {
		final Option web = Option.toggle(key("web"), AdImageCache::webPictures, () -> AdImageCache.setWebPictures(!AdImageCache.webPictures()))
				.help(key("web.tip"));
		if (!editable) {
			return List.of(Option.info(() -> tr("read_only")), web);
		}
		if (linkField == null) {
			linkField = new TextFieldWidget(textRenderer, 0, 0, 100, 18, tr("link"));
			linkField.setMaxLength(AdScreenConfig.MAX_LINK);
		}
		final List<Option> options = new ArrayList<>();
		if (index >= 0 && index < slides.size()) {
			options.add(Option.action(key("up"), () -> {
				slides.add(index - 1, slides.remove((int) index));
				pick(index - 1);
			}).enabled(() -> index > 0).tile());
			options.add(Option.action(key("remove"), () -> {
				slides.remove((int) index);
				pick(NO_SLIDE);
			}).tile());
		}
		options.add(Option.heading(key("add_heading")));
		options.add(Option.widget(() -> tr("link"), linkField).wide());
		options.add(Option.action(key("add"), this::addLink).tile());
		options.add(Option.action(key("choose"), this::chooseFiles).primary().tile());
		options.add(Option.info(() -> tr("drag_hint")).colour(AureliaPalette.TEXT_DIM));
		options.add(Option.heading(key("screen_heading")));
		options.add(size("width", () -> pictureWidth, value -> pictureWidth = value));
		options.add(size("height", () -> pictureHeight, value -> pictureHeight = value));
		options.add(Option.choice(() -> tr("seconds", seconds), () -> seconds = next(SECONDS, seconds)));
		options.add(Option.toggle(key("glow"), () -> glow, () -> glow = !glow));
		options.add(web);
		return options;
	}

	/** A picture side in blocks, stepping through {@link #SIZES}. */
	private static Option size(String name, IntSupplier value, IntConsumer change) {
		return Option.slider(0, SIZES.length - 1, 1, () -> step(value.getAsInt()), step -> change.accept(SIZES[(int) step]),
				step -> tr(name, (int) step == step(value.getAsInt()) ? value.getAsInt() : SIZES[(int) step]));
	}

	private static int step(int size) {
		int step = 0;
		while (step + 1 < SIZES.length && SIZES[step + 1] <= size) {
			step++;
		}
		return step;
	}

	private void addLink() {
		final String link = linkField.getText().trim();
		if (!AdScreenConfig.validSlide(link) || link.startsWith(AdScreenConfig.UPLOAD)) {
			say(tr("bad_link"), PickList.State.FAULT);
			return;
		}
		if (addSlide(link)) {
			linkField.setText("");
		}
	}

	private boolean addSlide(String slide) {
		if (slides.size() >= AdScreenConfig.MAX_SLIDES) {
			say(tr("full", AdScreenConfig.MAX_SLIDES), PickList.State.WARNING);
			return false;
		}
		slides.add(slide);
		say(Text.empty(), PickList.State.NONE);
		refresh();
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
			say(tr("uploading", path.getFileName().toString()), PickList.State.NONE);
			AdImageCache.upload(path, pos, slide -> {
				if (saved) {
					addAfterClose(slide);
					return;
				}
				if (!slides.contains(slide)) {
					addSlide(slide);
				}
				say(tr("uploaded", path.getFileName().toString()), PickList.State.OK);
			}, error -> say(Text.literal(error), PickList.State.FAULT));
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

	private static int next(int[] values, int current) {
		for (final int value : values) {
			if (value > current) {
				return value;
			}
		}
		return values[0];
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
}
