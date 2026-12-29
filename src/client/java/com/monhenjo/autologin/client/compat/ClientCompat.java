package com.monhenjo.autologin.client.compat;

import com.monhenjo.autologin.core.ServerKey;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Field;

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

	private ClientCompat() {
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

	public static boolean isVisible(AbstractWidget widget) {
		return widget.visible;
	}

	public static Screen currentScreen() {
		return Minecraft.getInstance().screen;
	}

	public static ClientPacketListener connection() {
		return Minecraft.getInstance().getConnection();
	}

	/**
	 * Returns the client's current command tree.
	 *
	 * <p>26.1 - 26.3 keep it on {@code ClientPacketListener#getCommands()}. 26.4 moved
	 * {@code handleCommands} to {@code ClientCommonPacketListenerImpl} and stores the tree in
	 * {@code SuggestionBox#dispatcher} behind {@code commandSuggestions()}. Reflection keeps one
	 * source tree compiling against both shapes.
	 */
	public static CommandDispatcher<?> commands(Object listener) {
		if (listener == null) {
			return null;
		}

		// 26.1 - 26.3: ClientPacketListener#getCommands()
		try {
			Object value = listener.getClass().getMethod("getCommands").invoke(listener);
			if (value instanceof CommandDispatcher<?> dispatcher) {
				return dispatcher;
			}
		} catch (ReflectiveOperationException | RuntimeException ignored) {
			// Fall through to the 26.4 shape.
		}

		// 26.4+: commandSuggestions().dispatcher (declared in CommandBox)
		try {
			Object box = listener.getClass().getMethod("commandSuggestions").invoke(listener);
			if (box == null) {
				return null;
			}
			for (Class<?> type = box.getClass(); type != null; type = type.getSuperclass()) {
				try {
					Field field = type.getDeclaredField("dispatcher");
					field.setAccessible(true);
					Object value = field.get(box);
					if (value instanceof CommandDispatcher<?> dispatcher) {
						return dispatcher;
					}
					return null;
				} catch (NoSuchFieldException ignored) {
					// Keep walking up to CommandBox.
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}

		return null;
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
