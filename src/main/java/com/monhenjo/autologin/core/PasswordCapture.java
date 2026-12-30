package com.monhenjo.autologin.core;

import java.util.Locale;
import java.util.Optional;

/**
 * Remembers the password of a login or registration the player typed by hand, so it can be saved
 * once the server confirms it.
 *
 * <p>Nothing is written on the strength of the command alone: a login or registration can fail
 * (wrong password, nickname taken, password rejected, timeout), so the password is only kept for
 * a short window and only used when the server's own success message arrives.
 */
public final class PasswordCapture {
	/** Long enough for a slow plugin, short enough that a stale password cannot be saved later. */
	public static final long WINDOW_MILLIS = 30_000L;

	private final long windowMillis;
	private Captured pending;

	public PasswordCapture() {
		this(WINDOW_MILLIS);
	}

	public PasswordCapture(long windowMillis) {
		this.windowMillis = Math.max(1_000L, windowMillis);
	}

	/**
	 * Feeds a command the player sent. Only login and registration commands count:
	 * {@code /login pass}, {@code /l pass}, {@code /register pass pass}, {@code /reg pass}.
	 *
	 * @return true when this was an authentication command we are willing to remember
	 */
	public boolean onCommand(String serverKey, String commandLine, long now) {
		Optional<String> password = passwordOf(commandLine);
		if (password.isEmpty()) {
			return false;
		}

		pending = new Captured(password.get(), ServerKey.normalize(serverKey), now);
		return true;
	}

	/**
	 * The password to save, if an authentication command was sent recently and the server has just
	 * said it succeeded. Consumes the capture, so a repeated success message cannot save twice.
	 */
	public Optional<Captured> consumeIfRecent(long now) {
		Captured captured = pending;
		if (captured == null) {
			return Optional.empty();
		}

		pending = null;

		if (now - captured.at() > windowMillis) {
			return Optional.empty();
		}

		return Optional.of(captured);
	}

	public void clear() {
		pending = null;
	}

	public Optional<Captured> pending() {
		return Optional.ofNullable(pending);
	}

	/**
	 * Extracts the password from a login or registration command line, or empty when the line is
	 * not an auth command or a registration's two arguments disagree (a typo is not something to
	 * save).
	 */
	public static Optional<String> passwordOf(String commandLine) {
		if (commandLine == null) {
			return Optional.empty();
		}

		String line = commandLine.trim();
		if (line.startsWith("/")) {
			line = line.substring(1);
		}

		String[] parts = line.split("\\s+");
		if (parts.length < 2) {
			return Optional.empty();
		}

		String verb = parts[0];
		boolean registration = LoginVerbs.isRegisterVerb(verb);
		if (!registration && !LoginVerbs.isLoginVerb(verb)) {
			return Optional.empty();
		}

		// Login takes exactly one argument; registration takes one or two matching ones. Any
		// extra token makes the command ambiguous (and a password with a space cannot be sent
		// as one command argument anyway).
		if (!registration && parts.length != 2) {
			return Optional.empty();
		}

		if (registration && parts.length > 3) {
			return Optional.empty();
		}

		String password = parts[1];
		if (!LoginVerbs.isValidPassword(password)) {
			return Optional.empty();
		}

		if (registration && parts.length == 3 && !password.equals(parts[2])) {
			return Optional.empty();
		}

		return Optional.of(password);
	}

	/** A label that reads like the player's own account rather than "main2". */
	public static String labelFor(String playerName, java.util.List<Account> existing) {
		String base = playerName == null ? "" : playerName.trim();
		if (base.isEmpty()) {
			base = "main";
		}

		String candidate = base;
		int suffix = 2;

		while (taken(candidate, existing)) {
			candidate = base + suffix;
			suffix++;
		}

		return candidate;
	}

	private static boolean taken(String label, java.util.List<Account> existing) {
		if (existing == null) {
			return false;
		}

		String wanted = label.toLowerCase(Locale.ROOT);
		return existing.stream().anyMatch(account -> account.label().toLowerCase(Locale.ROOT).equals(wanted));
	}

	public record Captured(String password, String serverKey, long at) {
	}
}
