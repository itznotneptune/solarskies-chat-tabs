// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalTime;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Downloads new versions from the mod's GitHub releases. The new jar goes next to the running one, which can't be
 * replaced while the game runs; {@link OldJarRemover} deletes that one once the game has closed. If it couldn't, the
 * new version deletes it when it starts, or this one tries again the next time it closes.
 */
public final class Updater {
	private static final String REPO = "itznotneptune/solarskies-chat-tabs";
	private static final String API = "https://api.github.com/repos/" + REPO + "/releases?per_page=30";
	private static final String DOWNLOADS = "https://github.com/" + REPO + "/releases/download/";
	private static final int MAX_SIZE = 20 * 1024 * 1024;

	private static volatile Component status = Component.translatable("solarchattabs.update.not_checked");
	private static volatile boolean busy;
	/** The version downloaded in this session, waiting for a restart. */
	private static volatile @Nullable String pending;
	/** Used by the update thread only. */
	private static @Nullable Path pendingJar;
	private static int hour = LocalTime.now().getHour();

	private Updater() {}

	/** A release's jar for this Minecraft version. */
	record Release(String version, String file, String url, int size, String sha256) {}

	/** The last check's result, for the settings screen. */
	public static Component status() { return status; }

	public static boolean busy() { return busy; }

	/** At game start: removes the jar this version replaced, then looks for a newer one if {@code check} is on. */
	public static void start(boolean check) {
		Path own = ownJar();
		if (own != null) removeOlder(own);
		if (check) check();
	}

	/** Every tick: when the clock reaches a new hour, looks again, which also reminds of an update waiting for a restart. */
	public static void tick(boolean check) {
		int now = LocalTime.now().getHour();
		if (now == hour) return;
		hour = now;
		if (check) check();
	}

	/** Looks for a newer version in the background and downloads it. */
	public static void check() {
		if (busy) return;
		Path own = ownJar();
		String[] v = version().split("\\+", 2);
		if (own == null || v.length < 2) {
			status = Component.translatable("solarchattabs.update.unavailable");
			return;
		}
		busy = true;
		status = Component.translatable("solarchattabs.update.checking");
		Thread t = new Thread(() -> {
			try {
				Release r = newest(new String(get(API), StandardCharsets.UTF_8), v[0], v[1]);
				if (r != null) {
					Path target = own.resolveSibling(r.file());
					if (!Files.exists(target)) download(r, target);
					String missing = missingDependency(target);
					if (missing != null) {
						Files.delete(target); // the game wouldn't start with it
						throw new IOException("Version " + r.version() + " needs " + missing + "; not used");
					}
					if (!target.equals(pendingJar)) {
						if (pendingJar != null) Files.deleteIfExists(pendingJar); // an update this one replaces
						pendingJar = target;
						OldJarRemover.onExit(own, target);
					}
					ready(r.version());
				} else {
					status = Component.translatable("solarchattabs.update.current");
				}
			} catch (Exception e) {
				SolarChatTabs.LOGGER.warn("Update check failed", e);
				if (pending != null) ready(pending);
				else status = Component.translatable("solarchattabs.update.failed");
			} finally {
				busy = false;
			}
		}, "SolarSkies Chat Tabs updater");
		t.setDaemon(true);
		t.start();
	}

	/** Tells the player, with a popup and in chat when in a world. */
	private static void ready(String version) {
		pending = version;
		SolarChatTabs.LOGGER.info("Version {} downloaded; it's used from the next game start", version);
		status = Component.translatable("solarchattabs.update.ready", version);
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			SystemToast.add(mc.gui.toastManager(), new SystemToast.SystemToastId(),
					Component.translatable("solarchattabs.update.toast.title", version), Component.translatable("solarchattabs.update.toast.body"));
			if (mc.player != null) mc.gui.hud.getChat().addClientSystemMessage(Component.translatable("solarchattabs.update.chat", version).withStyle(ChatFormatting.GOLD));
		});
	}

	public static String version() {
		return FabricLoader.getInstance().getModContainer(SolarChatTabs.MOD_ID).map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
	}

	/** The jar this mod runs from; null when it isn't a plain jar file (development, or bundled in another mod). */
	private static @Nullable Path ownJar() {
		ModOrigin o = FabricLoader.getInstance().getModContainer(SolarChatTabs.MOD_ID).map(ModContainer::getOrigin).orElse(null);
		if (o == null || o.getKind() != ModOrigin.Kind.PATH || o.getPaths().size() != 1) return null;
		Path p = o.getPaths().get(0).toAbsolutePath();
		return p.toString().endsWith(".jar") && Files.isRegularFile(p) ? p : null;
	}

	/** The newest full release above {@code ours} that has a jar for Minecraft {@code mc}, or null. */
	static @Nullable Release newest(String json, String ours, String mc) throws VersionParsingException {
		Release best = null;
		Version bestVersion = Version.parse(ours);
		for (JsonElement e : JsonParser.parseString(json).getAsJsonArray()) {
			JsonObject r = e.getAsJsonObject();
			if (r.get("draft").getAsBoolean() || r.get("prerelease").getAsBoolean()) continue;
			String version = r.get("tag_name").getAsString().replaceFirst("^v", "");
			if (!version.matches("\\d+(\\.\\d+)*") || Version.parse(version).compareTo(bestVersion) <= 0) continue;
			String file = SolarChatTabs.MOD_ID + "-" + version + "+" + mc + ".jar";
			for (JsonElement a : r.getAsJsonArray("assets")) {
				JsonObject asset = a.getAsJsonObject();
				if (!file.equals(asset.get("name").getAsString())) continue;
				String url = asset.get("browser_download_url").getAsString();
				JsonElement digest = asset.get("digest");
				if (!url.startsWith(DOWNLOADS) || digest == null || digest.isJsonNull() || !digest.getAsString().startsWith("sha256:")) continue;
				best = new Release(version, file, url, asset.get("size").getAsInt(), digest.getAsString().substring(7));
				bestVersion = Version.parse(version);
			}
		}
		return best;
	}

	/** Checked in full before it gets its .jar name, so Fabric Loader never sees a partial or wrong file. */
	static void download(Release r, Path target) throws Exception {
		if (r.size() > MAX_SIZE) throw new IOException(r.file() + " is too large: " + r.size());
		byte[] jar = get(r.url());
		String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jar));
		if (!sha.equalsIgnoreCase(r.sha256())) throw new IOException(r.file() + " doesn't match its published checksum");
		Path part = Files.createTempFile(target.getParent(), SolarChatTabs.MOD_ID + "-", ".part");
		try {
			Files.write(part, jar);
			String expected = r.file().substring(SolarChatTabs.MOD_ID.length() + 1, r.file().length() - 4);
			if (!expected.equals(versionOf(part))) throw new IOException(r.file() + " isn't version " + expected + " of this mod");
			Files.move(part, target, StandardCopyOption.ATOMIC_MOVE);
		} finally {
			Files.deleteIfExists(part);
		}
	}

	private static byte[] get(String url) throws Exception {
		HttpRequest req = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", "SolarSkies-Chat-Tabs").build();
		HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(15)).build();
		HttpResponse<byte[]> res = client.sendAsync(req, HttpResponse.BodyHandlers.ofByteArray()).get(2, TimeUnit.MINUTES);
		if (res.statusCode() != 200) throw new IOException("HTTP " + res.statusCode() + " from " + url);
		return res.body();
	}

	/** The first dependency of the jar that isn't installed in a matching version, or null. */
	private static @Nullable String missingDependency(Path jar) throws IOException, VersionParsingException {
		for (Map.Entry<String, JsonElement> d : metadata(jar).getAsJsonObject("depends").entrySet()) {
			ModContainer mod = FabricLoader.getInstance().getModContainer(d.getKey()).orElse(null);
			String wanted = d.getValue().getAsString();
			if (mod == null || !VersionPredicate.parse(wanted).test(mod.getMetadata().getVersion())) return d.getKey() + " " + wanted;
		}
		return null;
	}

	private static JsonObject metadata(Path jar) throws IOException {
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			ZipEntry e = zip.getEntry("fabric.mod.json");
			if (e == null) throw new IOException(jar.getFileName() + " isn't a Fabric mod");
			return JsonParser.parseString(new String(zip.getInputStream(e).readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	/** The version in a jar's fabric.mod.json if it's this mod, else null. */
	private static @Nullable String versionOf(Path jar) {
		try {
			JsonObject o = metadata(jar);
			return SolarChatTabs.MOD_ID.equals(o.get("id").getAsString()) ? o.get("version").getAsString() : null;
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	/** Deletes older versions of this mod for the same Minecraft version from the folder this one runs from. */
	private static void removeOlder(Path own) {
		String version = version();
		String mc = version.substring(version.indexOf('+') + 1);
		try (DirectoryStream<Path> jars = Files.newDirectoryStream(own.getParent(), SolarChatTabs.MOD_ID + "-*+" + mc + ".jar")) {
			for (Path p : jars) {
				if (Files.isSameFile(p, own)) continue;
				String other = versionOf(p);
				if (other == null || Version.parse(other).compareTo(Version.parse(version)) >= 0) continue;
				Files.delete(p);
				SolarChatTabs.LOGGER.info("Removed {}, replaced by version {}", p.getFileName(), version);
			}
		} catch (IOException | DirectoryIteratorException | VersionParsingException e) {
			SolarChatTabs.LOGGER.warn("Couldn't remove an older version of this mod; it isn't used", e);
		}
	}
}
