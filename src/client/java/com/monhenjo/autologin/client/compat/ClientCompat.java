package com.monhenjo.autologin.client.compat;

import com.monhenjo.autologin.core.ServerKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * The Minecraft-facing surface that actually differs between versions.
 *
 * <p>Everything else in the client package is written against APIs that have not moved since
 * 1.21.11. When a future release renames something, this is the file to fix - the compiler points
 * here, not at every call site.
 */
public final class ClientCompat {
	/** The primary mouse button code carried by MouseButtonEvent on this line. */
	public static final int PRIMARY_MOUSE_BUTTON = 0;

	/**
	 * The small drawing surface shared screens need. Each Minecraft line implements it against
	 * its own graphics type (GuiGraphics on 1.21.11, GuiGraphicsExtractor on 26.x), so screen code
	 * can paint panels and text without importing either.
	 */
	public interface Painter {
		void fill(int minX, int minY, int maxX, int maxY, int color);

		void text(Font font, Component text, int x, int y, int color);

		void text(Font font, String text, int x, int y, int color);

		void enableScissor(int minX, int minY, int maxX, int maxY);

		void disableScissor();
	}

	private ClientCompat() {
	}

	/** Wraps shared painting code in a renderable for the current Minecraft version. */
	public static Renderable renderable(Consumer<Painter> draw) {
		return (graphics, mouseX, mouseY, partialTick) -> draw.accept(new Painter() {
			@Override
			public void fill(int minX, int minY, int maxX, int maxY, int color) {
				graphics.fill(minX, minY, maxX, maxY, color);
			}

			@Override
			public void text(Font font, Component text, int x, int y, int color) {
				graphics.drawString(font, text, x, y, color, true);
			}

			@Override
			public void text(Font font, String text, int x, int y, int color) {
				graphics.drawString(font, text, x, y, color, true);
			}

			@Override
			public void enableScissor(int minX, int minY, int maxX, int maxY) {
				graphics.enableScissor(minX, minY, maxX, maxY);
			}

			@Override
			public void disableScissor() {
				graphics.disableScissor();
			}
		});
	}

	public static Minecraft minecraft() {
		return Minecraft.getInstance();
	}

	public static Font font() {
		return Minecraft.getInstance().font;
	}

	/** Adds a client-side line to the chat HUD. Click and hover events in it work like any other. */
	public static void chat(Component component) {
		ChatComponent chat = Minecraft.getInstance().gui.getChat();
		chat.addMessage(component);
	}

	/**
	 * Opens a screen on the next client tick.
	 *
	 * <p>Not immediate on purpose: commands run from the chat box are executed inside
	 * {@code ChatScreen.sendCommand}, and the chat screen closes itself right after that call
	 * returns - which would wipe a screen opened synchronously. Deferring costs one tick and is
	 * invisible.
	 */
	public static void openScreen(Screen screen) {
		Minecraft client = Minecraft.getInstance();
		client.execute(() -> client.setScreen(screen));
	}

	public static Screen currentScreen() {
		return Minecraft.getInstance().screen;
	}

	public static ClientPacketListener connection() {
		return Minecraft.getInstance().getConnection();
	}

	/** "" on the title screen and in singleplayer; a normalised key otherwise. */
	public static String currentServerKey() {
		ServerData data = Minecraft.getInstance().getCurrentServer();
		return data == null ? "" : ServerKey.normalize(data.ip);
	}

	public static String playerName() {
		return Minecraft.getInstance().getUser() == null ? "" : Minecraft.getInstance().getUser().getName();
	}
}
