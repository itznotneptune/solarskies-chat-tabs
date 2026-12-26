// SPDX-License-Identifier: LGPL-3.0-only
package dev.solarskies.chattabs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Runs as its own short Java process when the game closes after an update: Windows keeps the running jar locked until
 * then. Not every launcher picks the newer of two versions, so the old jar must be gone before the next start.
 * Uses the JDK only, since it runs without Minecraft or Fabric.
 */
final class OldJarRemover {
	private OldJarRemover() {}

	/** Arguments: the game's process id, the old jar, the new jar. */
	public static void main(String[] args) throws Exception {
		ProcessHandle game = ProcessHandle.of(Long.parseLong(args[0])).orElse(null);
		if (game != null) game.onExit().get(2, TimeUnit.MINUTES);
		Path old = Path.of(args[1]), replacement = Path.of(args[2]);
		for (int i = 0; i < 40; i++) {
			if (!Files.isRegularFile(replacement)) return; // never leave the player without the mod
			try {
				Files.deleteIfExists(old);
				return;
			} catch (IOException e) {
				Thread.sleep(250); // still locked
			}
		}
	}

	/** Starts the removal when this game closes. */
	static void onExit(Path old, Path replacement) {
		Runtime.getRuntime().addShutdownHook(new Thread(() -> {
			boolean windows = System.getProperty("os.name").startsWith("Windows");
			Path java = Path.of(System.getProperty("java.home"), "bin", windows ? "javaw.exe" : "java");
			try {
				new ProcessBuilder(java.toString(), "-cp", replacement.toString(), OldJarRemover.class.getName(),
						Long.toString(ProcessHandle.current().pid()), old.toString(), replacement.toString())
						.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
			} catch (IOException e) {
				SolarChatTabs.LOGGER.warn("Couldn't remove {}; delete it by hand to use the new version", old.getFileName(), e);
			}
		}, "SolarSkies Chat Tabs old jar removal"));
	}
}
