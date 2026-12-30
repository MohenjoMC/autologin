package com.monhenjo.autologin.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordCaptureTest {
	private final PasswordCapture capture = new PasswordCapture(30_000L);

	@Test
	void remembersAMatchingRegistration() {
		assertTrue(capture.onCommand("mc.example.com", "/register hunter2 hunter2", 1_000L));
		assertEquals("hunter2", capture.consumeIfRecent(2_000L).orElseThrow().password());
	}

	@Test
	void acceptsTheAliasAndASingleArgument() {
		assertTrue(capture.onCommand("mc.example.com", "/reg hunter2", 1_000L));
		assertTrue(capture.onCommand("mc.example.com", "register hunter2 hunter2", 1_000L));
		assertTrue(capture.onCommand("mc.example.com", "/signup hunter2 hunter2", 1_000L));
		assertTrue(capture.onCommand("mc.example.com", "/sign_up hunter2 hunter2", 1_000L));
	}

	@Test
	void remembersLoginsToo() {
		assertTrue(capture.onCommand("mc.example.com", "/login hunter2", 1_000L));
		assertEquals("hunter2", capture.consumeIfRecent(2_000L).orElseThrow().password());
		assertTrue(capture.onCommand("mc.example.com", "/l hunter2", 1_000L));
		assertTrue(capture.onCommand("mc.example.com", "/auth hunter2", 1_000L));
		assertTrue(capture.onCommand("mc.example.com", "authenticate hunter2", 1_000L));
		assertTrue(capture.onCommand("mc.example.com", "/in hunter2", 1_000L));
		assertEquals("hunter2", capture.consumeIfRecent(2_000L).orElseThrow().password());
	}

	@Test
	void nonAuthenticationCommandsAreIgnored() {
		assertFalse(capture.onCommand("mc.example.com", "/msg Bob hunter2", 1_000L));
		assertFalse(capture.onCommand("mc.example.com", "/tell Bob hunter2", 1_000L));
		assertFalse(capture.onCommand("mc.example.com", "/home hunter2", 1_000L));
		assertTrue(capture.consumeIfRecent(2_000L).isEmpty());
	}

	@Test
	void normalisesTheServerKeyOfTheCapture() {
		assertTrue(capture.onCommand("MC.Example.com:25565", "/register hunter2 hunter2", 1_000L));
		assertEquals("mc.example.com", capture.consumeIfRecent(2_000L).orElseThrow().serverKey());
	}

	@Test
	void differentServersKeepDifferentCaptures() {
		capture.onCommand("play.example.net:25566", "/register alpha alpha", 1_000L);
		PasswordCapture.Captured first = capture.consumeIfRecent(2_000L).orElseThrow();
		assertEquals("play.example.net:25566", first.serverKey());
		assertEquals("alpha", first.password());

		capture.onCommand("play.example.net:25565", "/login beta", 3_000L);
		PasswordCapture.Captured second = capture.consumeIfRecent(4_000L).orElseThrow();
		assertEquals("play.example.net", second.serverKey());
		assertEquals("beta", second.password());
	}

	@Test
	void aMismatchedConfirmationIsATypoAndIsNotRemembered() {
		assertFalse(capture.onCommand("mc.example.com", "/register hunter2 hunter3", 1_000L));
		assertTrue(capture.consumeIfRecent(2_000L).isEmpty());
	}

	@Test
	void aPasswordWithSpacesIsNotACommandPassword() {
		assertFalse(PasswordCapture.passwordOf("/register two words two words").isPresent());
		assertFalse(PasswordCapture.passwordOf("/login two words").isPresent());
	}

	@Test
	void aStaleCaptureIsDropped() {
		capture.onCommand("mc.example.com", "/register hunter2 hunter2", 1_000L);
		assertTrue(capture.consumeIfRecent(60_000L).isEmpty());
		assertTrue(capture.pending().isEmpty(), "consuming clears it either way");
	}

	@Test
	void savingTwiceIsImpossible() {
		capture.onCommand("mc.example.com", "/register hunter2 hunter2", 1_000L);
		assertTrue(capture.consumeIfRecent(2_000L).isPresent());
		assertTrue(capture.consumeIfRecent(2_100L).isEmpty(), "a repeated success line must not save again");
	}

	@Test
	void labelsComeFromThePlayerAndStayUnique() {
		Account existing = Account.create("CoderSoft", "x", "mc.example.com");
		assertEquals("CoderSoft2", PasswordCapture.labelFor("CoderSoft", List.of(existing)));
		assertEquals("Someone", PasswordCapture.labelFor("Someone", List.of(existing)));
		assertEquals("main", PasswordCapture.labelFor("", List.of()));
		assertEquals("main", PasswordCapture.labelFor(null, null));
	}
}
