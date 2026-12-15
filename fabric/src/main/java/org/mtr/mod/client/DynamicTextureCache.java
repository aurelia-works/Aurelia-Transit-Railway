package org.mtr.mod.client;

import org.mtr.aurelia.client.SystemFontFallback;
import org.mtr.aurelia.render.FramePacer;
import org.mtr.aurelia.render.TextureUploads;
import org.mtr.core.servlet.MessageQueue;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2LongArrayMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.ResourceManagerHelper;
import org.mtr.mod.Init;
import org.mtr.mod.config.Config;
import org.mtr.mod.config.LanguageDisplay;
import org.mtr.mod.data.IGui;
import org.mtr.mod.render.MainRenderer;
import org.mtr.mod.render.MoreRenderLayers;

import javax.annotation.Nullable;
import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.text.AttributedString;
import java.util.Arrays;
import java.util.function.Supplier;

public class DynamicTextureCache implements IGui {

	private Font font;
	private Font fontCjk;
	/** When {@link #tick()} next walks the textures for expired ones. */
	private long nextExpiryCheckMillis;

	private final Object2ObjectLinkedOpenHashMap<String, DynamicResource> dynamicResources = new Object2ObjectLinkedOpenHashMap<>();
	private final ObjectOpenHashSet<String> generatingResources = new ObjectOpenHashSet<>();
	private final MessageQueue<Runnable> resourceRegistryQueue = new MessageQueue<>();
	private final TextureUploads uploads = new TextureUploads(resourceRegistryQueue);
	private final Object2LongArrayMap<Identifier> deletedResources = new Object2LongArrayMap<>();
	/** Installed fonts for characters the bundled fonts cannot draw, looked up once per character instead of once per use. */
	private final SystemFontFallback systemFontFallback = new SystemFontFallback();

	public static DynamicTextureCache instance = new DynamicTextureCache();

	public static final float LINE_HEIGHT_MULTIPLIER = 1.25F;
	/** MTR 4.0.5's constant, kept so add-ons that read it by name still find it; ATR's scaling no longer reads it. */
	@SuppressWarnings("unused")
	private static final int MAX_IMAGE_SIZE = 2048;
	private static final int COOLDOWN_TIME = 10000; // Images not requested within the last 10 seconds will be unregistered
	/** Textures expire after 10 seconds, so checking about once a second is enough; MTR checked every frame. */
	private static final int EXPIRY_CHECK_INTERVAL = 1000;
	private static final Identifier DEFAULT_BLACK_RESOURCE = new Identifier(Init.MOD_ID, "textures/block/black.png");
	private static final Identifier DEFAULT_WHITE_RESOURCE = new Identifier(Init.MOD_ID, "textures/block/white.png");
	private static final Identifier DEFAULT_TRANSPARENT_RESOURCE = new Identifier(Init.MOD_ID, "textures/block/transparent.png");

	/**
	 * Clear all asset-related cache and mark all dynamic textures to be drawn.
	 */
	public void reload() {
		font = null;
		fontCjk = null;
		systemFontFallback.clear();
		refresh();
	}

	/**
	 * Mark all dynamic textures to be redrawn.
	 */
	public void refresh() {
		Init.LOGGER.debug("Refreshing dynamic resources; {} textures in memory; {} textures queued to be destroyed", dynamicResources.size(), deletedResources.size());
		dynamicResources.values().forEach(dynamicResource -> dynamicResource.needsRefresh = true);
		generatingResources.clear();
	}

	public void tick() {
		final long nowMillis = System.currentTimeMillis();
		// A clock set back far does not stop the checks
		if (nowMillis < nextExpiryCheckMillis && nextExpiryCheckMillis - nowMillis <= EXPIRY_CHECK_INTERVAL) {
			return;
		}
		nextExpiryCheckMillis = nowMillis + EXPIRY_CHECK_INTERVAL;

		final ObjectArrayList<String> keysToRemove = new ObjectArrayList<>();
		final long currentTimeMillis = System.currentTimeMillis();
		dynamicResources.forEach((checkKey, checkDynamicResource) -> {
			if (checkDynamicResource.expiryTime < currentTimeMillis) {
				checkDynamicResource.remove();
				deletedResources.put(checkDynamicResource.identifier, currentTimeMillis + COOLDOWN_TIME);
				keysToRemove.add(checkKey);
			}
		});
		keysToRemove.forEach(dynamicResources::remove);

		final ObjectArrayList<Identifier> deletedResourcesToRemove = new ObjectArrayList<>();
		deletedResources.forEach((identifier, expiryTime) -> {
			if (expiryTime < currentTimeMillis) {
				MinecraftClient.getInstance().getTextureManager().destroyTexture(identifier);
				deletedResourcesToRemove.add(identifier);
			}
		});
		deletedResourcesToRemove.forEach(deletedResources::removeLong);
	}

	public DynamicResource getPixelatedText(String text, int textColor, int maxWidth, double cjkSizeRatio, boolean fullPixel) {
		return getResource(String.format("pixelated_text_%s_%s_%s_%s_%s", text, textColor, maxWidth, cjkSizeRatio, fullPixel), () -> RouteMapGenerator.generatePixelatedText(text, textColor, maxWidth, cjkSizeRatio, fullPixel), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getColorStrip(long platformId) {
		return getResource(String.format("color_%s", platformId), () -> RouteMapGenerator.generateColorStrip(platformId), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getStationName(String stationName, float aspectRatio) {
		return getResource(String.format("station_name_%s_%s", stationName, aspectRatio), () -> RouteMapGenerator.generateStationName(stationName, aspectRatio), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getTallStationName(int textColor, String stationName, int stationColor, float aspectRatio) {
		return getResource(String.format("tall_station_name_%s_%s_%s_%s", textColor, stationName, stationColor, aspectRatio), () -> RouteMapGenerator.generateTallStationName(textColor, stationName, stationColor, aspectRatio), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getStationNameEntrance(int textColor, String stationName, float aspectRatio) {
		return getResource(String.format("station_name_entrance_%s_%s_%s", textColor, stationName, aspectRatio), () -> RouteMapGenerator.generateStationNameEntrance(textColor, stationName, aspectRatio), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getSingleRowStationName(long platformId, float aspectRatio) {
		return getResource(String.format("single_row_station_name_%s_%s", platformId, aspectRatio), () -> RouteMapGenerator.generateSingleRowStationName(platformId, aspectRatio), DefaultRenderingColor.WHITE);
	}

	public DynamicResource getSignText(String text, IGui.HorizontalAlignment horizontalAlignment, float paddingScale, int backgroundColor, int textColor) {
		return getResource(String.format("sign_text_%s_%s_%s_%s_%s", text, horizontalAlignment, paddingScale, backgroundColor, textColor), () -> RouteMapGenerator.generateSignText(text, horizontalAlignment, paddingScale, backgroundColor, textColor), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getLiftPanelDisplay(String originalText, int textColor) {
		return getResource(String.format("lift_panel_display_%s", originalText), () -> RouteMapGenerator.generateLiftPanel(originalText, textColor), DefaultRenderingColor.BLACK);
	}

	public DynamicResource getExitSignLetter(String exitLetter, String exitNumber, int backgroundColor) {
		return getResource(String.format("exit_sign_letter_%s_%s", exitLetter, exitNumber), () -> RouteMapGenerator.generateExitSignLetter(exitLetter, exitNumber, backgroundColor), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getRouteSquare(int color, String routeName, IGui.HorizontalAlignment horizontalAlignment) {
		return getResource(String.format("route_square_%s_%s_%s", color, routeName, horizontalAlignment), () -> RouteMapGenerator.generateRouteSquare(color, routeName, horizontalAlignment), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getDirectionArrow(long platformId, boolean hasLeft, boolean hasRight, IGui.HorizontalAlignment horizontalAlignment, boolean showToString, float paddingScale, float aspectRatio, int backgroundColor, int textColor, int transparentColor) {
		return getResource(String.format("direction_arrow_%s_%s_%s_%s_%s_%s_%s_%s_%s_%s", platformId, hasLeft, hasRight, horizontalAlignment, showToString, paddingScale, aspectRatio, backgroundColor, textColor, transparentColor), () -> RouteMapGenerator.generateDirectionArrow(platformId, hasLeft, hasRight, horizontalAlignment, showToString, paddingScale, aspectRatio, backgroundColor, textColor, transparentColor), transparentColor == 0 && backgroundColor == ARGB_WHITE ? DefaultRenderingColor.WHITE : DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getRouteMap(long platformId, boolean vertical, boolean flip, float aspectRatio, boolean transparentWhite) {
		return getResource(String.format("route_map_%s_%s_%s_%s_%s", platformId, vertical, flip, aspectRatio, transparentWhite), () -> RouteMapGenerator.generateRouteMap(platformId, vertical, flip, aspectRatio, transparentWhite), transparentWhite ? DefaultRenderingColor.TRANSPARENT : DefaultRenderingColor.WHITE);
	}

	public byte[] getTextPixels(String text, int[] dimensions, int fontSizeCjk, int fontSize) {
		return getTextPixels(text, dimensions, Integer.MAX_VALUE, (int) (Math.max(fontSizeCjk, fontSize) * LINE_HEIGHT_MULTIPLIER), fontSizeCjk, fontSize, 0, null);
	}

	public byte[] getTextPixels(String text, int[] dimensions, int maxWidth, int maxHeight, int fontSizeCjk, int fontSize, int padding, @Nullable IGui.HorizontalAlignment horizontalAlignment) {
		if (maxWidth <= 0) {
			dimensions[0] = 0;
			dimensions[1] = 0;
			return new byte[0];
		}

		final boolean oneRow = horizontalAlignment == null;
		final String[] defaultTextSplit = IGui.textOrUntitled(text).split("\\|");
		final String[] textSplit;
		if (Config.getClient().getLanguageDisplay() == LanguageDisplay.NORMAL) {
			textSplit = defaultTextSplit;
		} else {
			final String[] tempTextSplit = Arrays.stream(IGui.textOrUntitled(text).split("\\|")).filter(textPart -> IGui.isCjk(textPart) == (Config.getClient().getLanguageDisplay() == LanguageDisplay.CJK_ONLY)).toArray(String[]::new);
			textSplit = tempTextSplit.length == 0 ? defaultTextSplit : tempTextSplit;
		}
		final AttributedString[] attributedStrings = new AttributedString[textSplit.length];
		final int[] textWidths = new int[textSplit.length];
		final int[] fontSizes = new int[textSplit.length];
		final FontRenderContext context = new FontRenderContext(new AffineTransform(), false, false);
		int width = 0;
		int height = 0;

		for (int index = 0; index < textSplit.length; index++) {
			final int newFontSize = IGui.isCjk(textSplit[index]) || font.canDisplayUpTo(textSplit[index]) >= 0 ? fontSizeCjk : fontSize;
			attributedStrings[index] = new AttributedString(textSplit[index]);
			fontSizes[index] = newFontSize;

			final Font fontSized = font.deriveFont(Font.PLAIN, newFontSize);
			final Font fontCjkSized = fontCjk.deriveFont(Font.PLAIN, newFontSize);

			for (int characterIndex = 0; characterIndex < textSplit[index].length(); characterIndex++) {
				final char character = textSplit[index].charAt(characterIndex);
				final Font newFont;
				if (fontSized.canDisplay(character)) {
					newFont = fontSized;
				} else if (fontCjkSized.canDisplay(character)) {
					newFont = fontCjkSized;
				} else {
					final Font defaultFont = systemFontFallback.find(character);
					newFont = (defaultFont == null ? new Font(null) : defaultFont).deriveFont(Font.PLAIN, newFontSize);
				}
				textWidths[index] += newFont.getStringBounds(textSplit[index].substring(characterIndex, characterIndex + 1), context).getBounds().width;
				attributedStrings[index].addAttribute(TextAttribute.FONT, newFont, characterIndex, characterIndex + 1);
			}

			if (oneRow) {
				if (index > 0) {
					width += padding;
				}
				width += textWidths[index];
				height = Math.max(height, (int) (fontSizes[index] * LINE_HEIGHT_MULTIPLIER));
			} else {
				width = Math.max(width, Math.min(maxWidth, textWidths[index]));
				height += (int) (fontSizes[index] * LINE_HEIGHT_MULTIPLIER);
			}
		}

		int textOffset = 0;
		final int imageHeight = Math.min(height, maxHeight);
		final BufferedImage image = new BufferedImage(width + (oneRow ? 0 : padding * 2), imageHeight + (oneRow ? 0 : padding * 2), BufferedImage.TYPE_BYTE_GRAY);
		final Graphics2D graphics2D = image.createGraphics();
		graphics2D.setColor(Color.WHITE);
		graphics2D.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		for (int index = 0; index < textSplit.length; index++) {
			if (oneRow) {
				graphics2D.drawString(attributedStrings[index].getIterator(), textOffset, height / LINE_HEIGHT_MULTIPLIER);
				textOffset += textWidths[index] + padding;
			} else {
				final float scaleY = (float) imageHeight / height;
				final float textWidth = Math.min(maxWidth, textWidths[index] * scaleY);
				final float scaleX = textWidth / textWidths[index];
				final AffineTransform stretch = new AffineTransform();
				stretch.concatenate(AffineTransform.getScaleInstance(scaleX, scaleY));
				graphics2D.setTransform(stretch);
				graphics2D.drawString(attributedStrings[index].getIterator(), horizontalAlignment.getOffset(0, textWidth - width) / scaleY + padding / scaleX, textOffset + fontSizes[index] + padding / scaleY);
				textOffset += (int) (fontSizes[index] * LINE_HEIGHT_MULTIPLIER);
			}
		}

		dimensions[0] = width + (oneRow ? 0 : padding * 2);
		dimensions[1] = imageHeight + (oneRow ? 0 : padding * 2);
		final byte[] pixels = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
		graphics2D.dispose();
		image.flush();
		return pixels;
	}

	/** One budget for the whole frame, not one for every sign or shader pass. */
	public void uploadFrame() {
		uploads.frame(FramePacer.INSTANCE);
	}

	public static void retireCurrent() {
		// Fabric can fire disconnect from Netty. Capture this cache now, before a subsequent join replaces it,
		// and serialize retirement with frame uploads on the client thread.
		MinecraftClient.getInstance().execute(instance::retireUploads);
	}

	private void retireUploads() {
		uploads.retire();
		generatingResources.clear();
	}

	private DynamicResource getResource(String key, Supplier<NativeImage> supplier, DefaultRenderingColor defaultRenderingColor) {
		final DynamicResource dynamicResource = dynamicResources.get(key);

		if (dynamicResource != null && !dynamicResource.needsRefresh) {
			dynamicResource.expiryTime = System.currentTimeMillis() + COOLDOWN_TIME;
			return dynamicResource;
		}

		if (uploads.isRetired() || generatingResources.contains(key)) {
			return defaultRenderingColor.dynamicResource;
		}

		// Equal text deduplicates lookups. A distinct identity distinguishes this generation from the next one
		// if refresh() clears the set and the same sign is requested while its previous upload is still queued.
		final String requestKey = new String(key);
		MainRenderer.WORKER_THREAD.scheduleDynamicTextures(() -> {
			while (font == null && !uploads.isRetired()) {
				ResourceManagerHelper.readResource(new Identifier(Init.MOD_ID, "font/noto-sans-semibold.ttf"), inputStream -> {
					try {
						font = Font.createFont(Font.TRUETYPE_FONT, inputStream);
					} catch (Exception e) {
						Init.LOGGER.error("", e);
					}
				});
			}

			while (fontCjk == null && !uploads.isRetired()) {
				ResourceManagerHelper.readResource(new Identifier(Init.MOD_ID, "font/noto-serif-cjk-tc-semibold.ttf"), inputStream -> {
					try {
						fontCjk = Font.createFont(Font.TRUETYPE_FONT, inputStream);
					} catch (Exception e) {
						Init.LOGGER.error("", e);
					}
				});
			}

			if (uploads.isRetired()) {
				return;
			}

			// The generator keeps its scale in statics that only this worker thread may touch
			RouteMapGenerator.setConstants();
			final NativeImage nativeImage = supplier.get();

			uploads.offer(() -> {
				if (generatingResources.get(requestKey) != requestKey) {
					if (nativeImage != null) {
						nativeImage.close();
					}
					return;
				}
				final DynamicResource staticTextureProviderOld = dynamicResources.get(requestKey);
				if (staticTextureProviderOld != null) {
					staticTextureProviderOld.remove();
					deletedResources.put(staticTextureProviderOld.identifier, System.currentTimeMillis() + COOLDOWN_TIME);
				}

				final DynamicResource dynamicResourceNew;
				if (nativeImage != null) {
					// Scale, don't crop. Cropping a wide gate-run map to the upload cap changed its aspect ratio, and the
					// 0–1 texture coordinates then stretched that fragment across every door. Pictures that already fit
					// are the same image object as before.
					final int newMaxImageSize = DynamicTextureLimits.maxImageSize(Config.getClient().getDynamicTextureResolution());
					final NativeImage newNativeImage = fitToMaxSize(nativeImage, newMaxImageSize);

					final NativeImageBackedTexture nativeImageBackedTexture = new NativeImageBackedTexture(newNativeImage);
					final Identifier identifier = new Identifier(Init.MOD_ID, "id_" + Init.randomString());
					MinecraftClient.getInstance().getTextureManager().registerTexture(identifier, new AbstractTexture(nativeImageBackedTexture.data));
					dynamicResourceNew = new DynamicResource(identifier, nativeImageBackedTexture);
					dynamicResourceNew.expiryTime = System.currentTimeMillis() + COOLDOWN_TIME;
					dynamicResources.put(requestKey, dynamicResourceNew);
				}

				generatingResources.remove(requestKey);
			}, nativeImage == null ? null : nativeImage::close);
		});
		generatingResources.add(requestKey);

		if (dynamicResource == null) {
			return defaultRenderingColor.dynamicResource;
		} else {
			dynamicResource.expiryTime = System.currentTimeMillis() + COOLDOWN_TIME;
			dynamicResource.needsRefresh = false;
			return dynamicResource;
		}
	}

	/**
	 * Uniform downscale into the upload cap. The source is closed when a new image is produced; an image that already
	 * fits is returned as-is.
	 */
	static NativeImage fitToMaxSize(NativeImage source, int maxSize) {
		final int width = source.getWidth();
		final int height = source.getHeight();
		final DynamicTextureLimits.Size fitted = DynamicTextureLimits.fit(width, height, maxSize);
		if (fitted.sameAs(width, height)) {
			return source;
		}

		final int[] pixels = new int[width * height];
		for (int y = 0; y < height; y++) {
			final int row = y * width;
			for (int x = 0; x < width; x++) {
				pixels[row + x] = source.getColor(x, y);
			}
		}
		final int[] scaled = DynamicTextureLimits.scale(pixels, width, height, fitted.width, fitted.height);
		final NativeImage fittedImage = new NativeImage(source.getFormat(), fitted.width, fitted.height, false);
		for (int y = 0; y < fitted.height; y++) {
			final int row = y * fitted.width;
			for (int x = 0; x < fitted.width; x++) {
				fittedImage.setPixelColor(x, y, scaled[row + x]);
			}
		}
		source.close();
		return fittedImage;
	}

	public static class DynamicResource {

		private long expiryTime;
		private boolean needsRefresh;
		public final int width;
		public final int height;
		public final Identifier identifier;

		private DynamicResource(Identifier identifier, @Nullable NativeImageBackedTexture nativeImageBackedTexture) {
			this.identifier = identifier;
			if (nativeImageBackedTexture != null) {
				final NativeImage nativeImage = nativeImageBackedTexture.getImage();
				if (nativeImage != null) {
					width = nativeImage.getWidth();
					height = nativeImage.getHeight();
				} else {
					width = 16;
					height = 16;
				}
			} else {
				width = 16;
				height = 16;
			}
		}

		private void remove() {
			MainRenderer.cancelRender(identifier);
			MoreRenderLayers.removeFromCache(identifier);
		}
	}

	private enum DefaultRenderingColor {
		BLACK(DEFAULT_BLACK_RESOURCE),
		WHITE(DEFAULT_WHITE_RESOURCE),
		TRANSPARENT(DEFAULT_TRANSPARENT_RESOURCE);

		private final DynamicResource dynamicResource;

		DefaultRenderingColor(Identifier identifier) {
			dynamicResource = new DynamicResource(identifier, null);
		}
	}
}
