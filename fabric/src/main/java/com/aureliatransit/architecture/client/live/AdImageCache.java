package com.aureliatransit.architecture.client.live;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.live.AdImages;
import com.aureliatransit.architecture.live.AdScreenConfig;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Writer;
import java.net.URI;
import java.net.InetAddress;
import java.net.http.HttpClient;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.Collections;
import java.util.Iterator;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * Client side of ad screen pictures: turns a slide ({@code upload:<hash>} or a web link) into a texture, loading it
 * off the render thread. Uploaded pictures are cached on disk by hash; web pictures only for the session.
 * Web pictures can be switched off for this client ("Web pictures" on the ad screen editor), since a link is fetched
 * by every player who looks at the screen.
 */
public final class AdImageCache {

	/** The largest side of a picture after loading; bigger pictures are scaled down. */
	static final int MAX_SIDE = 1024;
	private static final int MAX_DECODE_SIDE = 8192;
	private static final int MAX_WEB_BYTES = 8 * 1024 * 1024;
	private static final long RETRY_MS = 30_000;

	public record Picture(Identifier texture, int width, int height) {
	}

	private enum State {LOADING, READY, FAILED}

	private static final class Entry {
		volatile State state = State.LOADING;
		volatile Picture picture;
		volatile long failedAt;
	}

	private static final Map<String, Entry> ENTRIES = new ConcurrentHashMap<>();
	private static final Map<String, Download> DOWNLOADS = new ConcurrentHashMap<>();
	private static final ExecutorService WORKERS = Executors.newFixedThreadPool(2, runnable -> {
		final Thread thread = new Thread(runnable, "Aurelia ad pictures");
		thread.setDaemon(true);
		return thread;
	});
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build();
	/** Closes a web download that is still running after its deadline, so a slow server cannot hold a worker. */
	private static final ScheduledExecutorService DEADLINES = Executors.newSingleThreadScheduledExecutor(runnable -> {
		final Thread thread = new Thread(runnable, "Aurelia ad picture deadlines");
		thread.setDaemon(true);
		return thread;
	});
	private static final int WEB_DEADLINE_SECONDS = 30;
	private static boolean webPictures = true;
	private static int nextTexture;

	private record Download(int total, ByteArrayOutputStream data) {
	}

	private AdImageCache() {
	}

	static void init() {
		loadSettings();
		ClientPlayNetworking.registerGlobalReceiver(AdImages.IMAGE_PART, (client, handler, buf, responseSender) -> {
			final String hash = buf.readString(64);
			final int total = buf.readVarInt();
			final int offset = buf.readVarInt();
			final byte[] bytes = buf.readByteArray(AdImages.DOWNLOAD_CHUNK);
			receivePart(hash, total, offset, bytes);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(AdImageCache::clear));
	}

	public static boolean webPictures() {
		return webPictures;
	}

	static void setWebPictures(boolean on) {
		webPictures = on;
		saveSettings();
		ENTRIES.entrySet().removeIf(entry -> {
			if (entry.getKey().startsWith(AdScreenConfig.UPLOAD)) {
				return false;
			}
			if (entry.getValue().picture != null) {
				MinecraftClient.getInstance().getTextureManager().destroyTexture(entry.getValue().picture.texture());
			}
			return true;
		});
	}

	/** The picture for a slide, or null while it loads, failed, or is a web link with web pictures off. */
	public static Picture get(String slide) {
		final boolean upload = slide.startsWith(AdScreenConfig.UPLOAD);
		if (!upload && !webPictures) {
			return null;
		}
		final Entry entry = ENTRIES.computeIfAbsent(slide, key -> {
			final Entry created = new Entry();
			start(key, created);
			return created;
		});
		if (entry.state == State.FAILED && System.currentTimeMillis() - entry.failedAt > RETRY_MS) {
			entry.state = State.LOADING;
			start(slide, entry);
		}
		return entry.picture;
	}

	private static void start(String slide, Entry entry) {
		if (slide.startsWith(AdScreenConfig.UPLOAD)) {
			final String hash = slide.substring(AdScreenConfig.UPLOAD.length());
			WORKERS.execute(() -> {
				final Path file = cacheFile(hash);
				try {
					if (Files.isRegularFile(file)) {
						final byte[] png = Files.readAllBytes(file);
						if (AdImages.sha256(png).equals(hash)) {
							register(slide, entry, png);
							return;
						}
					}
				} catch (IOException ignored) {
					// fall through to asking the server
				}
				MinecraftClient.getInstance().execute(() -> {
					if (ClientPlayNetworking.canSend(AdImages.REQUEST)) {
						ClientPlayNetworking.send(AdImages.REQUEST, AdImages.writeRequest(hash));
					}
				});
				entry.failedAt = System.currentTimeMillis();
				entry.state = State.FAILED;   // retried after RETRY_MS unless the server's answer arrives first
			});
		} else {
			WORKERS.execute(() -> {
				try {
					final URI uri = URI.create(slide);
					refusePrivateHost(uri);
					final HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15))
							.header("User-Agent", "Minecraft AureliaTransitRailway ad screen").GET().build();
					final HttpResponse<InputStream> response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
					final InputStream stream = response.body();
					final ScheduledFuture<?> deadline = DEADLINES.schedule(() -> {
						try {
							stream.close();
						} catch (IOException ignored) {
						}
					}, WEB_DEADLINE_SECONDS, TimeUnit.SECONDS);
					try (InputStream body = stream) {
						if (response.statusCode() != 200) {
							throw new IOException("HTTP " + response.statusCode());
						}
						final byte[] bytes = body.readNBytes(MAX_WEB_BYTES + 1);
						if (bytes.length > MAX_WEB_BYTES) {
							throw new IOException("picture larger than " + MAX_WEB_BYTES + " bytes");
						}
						register(slide, entry, toPng(bytes, MAX_SIDE));
					} finally {
						deadline.cancel(false);
					}
				} catch (Exception e) {
					AureliaTransitArchitecture.LOGGER.info("Ad screen picture {} did not load: {}", slide, e.getMessage());
					entry.failedAt = System.currentTimeMillis();
					entry.state = State.FAILED;
				}
			});
		}
	}

	private static void receivePart(String hash, int total, int offset, byte[] bytes) {
		if (!AdScreenConfig.validHash(hash) || total <= 0 || total > AdImages.MAX_BYTES) {
			return;
		}
		final Download download = offset == 0 ? new Download(total, new ByteArrayOutputStream(total)) : DOWNLOADS.get(hash);
		if (download == null || download.total != total || download.data.size() != offset) {
			DOWNLOADS.remove(hash);
			return;
		}
		DOWNLOADS.put(hash, download);
		download.data.writeBytes(bytes);
		if (download.data.size() < total) {
			return;
		}
		DOWNLOADS.remove(hash);
		final byte[] png = download.data.toByteArray();
		WORKERS.execute(() -> {
			if (!AdImages.sha256(png).equals(hash)) {
				return;
			}
			storeInCache(hash, png);
			final String slide = AdScreenConfig.UPLOAD + hash;
			register(slide, ENTRIES.computeIfAbsent(slide, key -> new Entry()), png);
		});
	}

	/**
	 * Reads a picture file, scales it to fit {@link #MAX_SIDE}, caches it and sends it to the server for the screen at
	 * {@code pos}. Runs off the render thread; {@code done} gets the slide id, or null with {@code error} told why.
	 */
	static void upload(Path file, BlockPos pos, Consumer<String> done, Consumer<String> error) {
		WORKERS.execute(() -> {
			try {
				byte[] png = toPng(Files.readAllBytes(file), MAX_SIDE);
				if (png.length > AdImages.MAX_BYTES) {
					png = toPng(png, MAX_SIDE * 3 / 4);
				}
				if (png.length > AdImages.MAX_BYTES) {
					throw new IOException("still over 2 MB after scaling down");
				}
				final String hash = AdImages.sha256(png);
				storeInCache(hash, png);
				final byte[] data = png;
				MinecraftClient.getInstance().execute(() -> {
					for (int offset = 0; offset < data.length; offset += AdImages.UPLOAD_CHUNK) {
						final int length = Math.min(AdImages.UPLOAD_CHUNK, data.length - offset);
						final byte[] part = new byte[length];
						System.arraycopy(data, offset, part, 0, length);
						ClientPlayNetworking.send(AdImages.UPLOAD_PART, AdImages.writeUploadPart(hash, data.length, offset, pos, part));
					}
					done.accept(AdScreenConfig.UPLOAD + hash);
				});
			} catch (Exception e) {
				MinecraftClient.getInstance().execute(() -> error.accept(file.getFileName() + ": " + e.getMessage()));
			}
		});
	}

	/** Any picture ImageIO reads (PNG, JPEG, GIF's first frame, BMP) to a PNG no larger than {@code maxSide}. */
	/**
	 * Web links are chosen by other players, so they may only reach the public internet: not this computer, its local
	 * network, or link-local addresses. Redirects are not followed, so the checked host is the one that answers.
	 */
	private static void refusePrivateHost(URI uri) throws IOException {
		final String host = uri.getHost();
		if (host == null) {
			throw new IOException("link has no host");
		}
		for (final InetAddress address : InetAddress.getAllByName(host)) {
			final byte[] raw = address.getAddress();
			final boolean uniqueLocalV6 = raw.length == 16 && (raw[0] & 0xFE) == 0xFC;
			final boolean thisNetwork = raw.length == 4 && raw[0] == 0;                                   // 0.0.0.0/8
			final boolean carrierNat = raw.length == 4 && (raw[0] & 0xFF) == 100 && (raw[1] & 0xC0) == 64;   // 100.64.0.0/10
			if (address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress() || address.isAnyLocalAddress()
					|| address.isMulticastAddress() || uniqueLocalV6 || thisNetwork || carrierNat) {
				throw new IOException("links to this computer or the local network are not loaded");
			}
		}
	}

	static byte[] toPng(byte[] bytes, int maxSide) throws IOException {
		final BufferedImage source;
		try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
			final Iterator<ImageReader> readers = input == null ? Collections.emptyIterator() : ImageIO.getImageReaders(input);
			if (!readers.hasNext()) {
				throw new IOException("not a picture Minecraft can read (use PNG or JPEG)");
			}
			final ImageReader reader = readers.next();
			try {
				reader.setInput(input, true, true);
				// check the size the file claims before decoding, so a small file cannot ask for gigabytes
				final int claimedWidth = reader.getWidth(0);
				final int claimedHeight = reader.getHeight(0);
				if (claimedWidth <= 0 || claimedHeight <= 0 || claimedWidth > MAX_DECODE_SIDE || claimedHeight > MAX_DECODE_SIDE) {
					throw new IOException("picture is " + claimedWidth + "x" + claimedHeight + "; the most is " + MAX_DECODE_SIDE + " a side");
				}
				final ImageReadParam param = reader.getDefaultReadParam();
				final int step = Math.max(1, Math.max(claimedWidth, claimedHeight) / (maxSide * 2));
				param.setSourceSubsampling(step, step, 0, 0);
				source = reader.read(0, param);
			} finally {
				reader.dispose();
			}
		}
		final double scale = Math.min(1.0, (double) maxSide / Math.max(source.getWidth(), source.getHeight()));
		final int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
		final int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
		final BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		final Graphics2D graphics = scaled.createGraphics();
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		graphics.drawImage(source, 0, 0, width, height, null);
		graphics.dispose();
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(scaled, "png", out);
		return out.toByteArray();
	}

	private static void register(String slide, Entry entry, byte[] png) {
		MinecraftClient.getInstance().execute(() -> {
			try {
				final NativeImage image = NativeImage.read(new ByteArrayInputStream(png));
				final Identifier id = AureliaTransitArchitecture.id("ad_picture/" + nextTexture++);
				MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(image));
				final Picture old = entry.picture;
				entry.picture = new Picture(id, image.getWidth(), image.getHeight());
				entry.state = State.READY;
				ENTRIES.putIfAbsent(slide, entry);
				if (old != null) {
					MinecraftClient.getInstance().getTextureManager().destroyTexture(old.texture());
				}
			} catch (IOException e) {
				entry.failedAt = System.currentTimeMillis();
				entry.state = State.FAILED;
			}
		});
	}

	private static void clear() {
		for (final Entry entry : ENTRIES.values()) {
			if (entry.picture != null) {
				MinecraftClient.getInstance().getTextureManager().destroyTexture(entry.picture.texture());
			}
		}
		ENTRIES.clear();
		DOWNLOADS.clear();
	}

	private static Path cacheFile(String hash) {
		return FabricLoader.getInstance().getGameDir().resolve("aurelia").resolve("ad_cache").resolve(hash + ".png");
	}

	private static void storeInCache(String hash, byte[] png) {
		try {
			final Path file = cacheFile(hash);
			Files.createDirectories(file.getParent());
			if (!Files.exists(file)) {
				Files.write(file, png);
			}
		} catch (IOException ignored) {
			// the picture still shows this session
		}
	}

	private static Path settingsFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("aurelia_ad_screens.properties");
	}

	private static void loadSettings() {
		final Properties properties = new Properties();
		try (Reader reader = Files.newBufferedReader(settingsFile())) {
			properties.load(reader);
			webPictures = !"false".equals(properties.getProperty("webPictures", "true").toLowerCase(Locale.ROOT));
		} catch (IOException ignored) {
			// defaults
		}
	}

	private static void saveSettings() {
		final Properties properties = new Properties();
		properties.setProperty("webPictures", Boolean.toString(webPictures));
		try (Writer writer = Files.newBufferedWriter(settingsFile())) {
			properties.store(writer, "Aurelia ad screens: webPictures=false stops this client fetching pictures from web links");
		} catch (IOException ignored) {
			// setting stays for this session
		}
	}
}
