package com.monhenjo.autologin.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Real messages, as the plugins actually print them. The point of the suite is the pair of
 * failures that matter: missing a prompt (user types the password by hand) and firing on a
 * message that is not a prompt (picker opens during normal chat).
 */
class RuleBasedDetectorTest {
	private final LoginDetector detector = new RuleBasedDetector();

	private LoginPrompt detect(String text) {
		Optional<LoginPrompt> prompt = detector.detect(text);
		assertTrue(prompt.isPresent(), "expected a prompt for: " + text);
		return prompt.get();
	}

	private void assertNoPrompt(Optional<LoginPrompt> prompt) {
		assertFalse(prompt.isPresent(), () -> "unexpected prompt: " + prompt.orElse(null));
	}


	@Test
	void authMeLoginPrompt() {
		LoginPrompt prompt = detect("Please login with the command: /login <password>");
		assertEquals(LoginKind.LOGIN, prompt.kind());
		assertEquals("login", prompt.verb());
	}

	@Test
	void authMeRegisterPromptIsRegisterNotLogin() {
		LoginPrompt prompt = detect("Please register with the command: /register <password> <password>");
		assertEquals(LoginKind.REGISTER, prompt.kind());
		assertEquals("register", prompt.verb());
		assertEquals(2, prompt.passwordArguments(), "AuthMe wants the password twice");
	}

	@Test
	void registerWithOnePlaceholderWantsItOnce() {
		assertEquals(1, detect("Please register: /register [password]").passwordArguments());
	}

	@Test
	void loginAlwaysTakesOnePassword() {
		assertEquals(1, detect("Please login with /login <password>").passwordArguments());
	}

	@Test
	void registrationCountsAsAuthenticated() {
		assertEquals(LoginKind.AUTHENTICATED, detect("Successfully registered!").kind());
	}

	@Test
	void authMeSuccessMessages() {
		assertEquals(LoginKind.AUTHENTICATED, detect("Successful login!").kind());
		assertEquals(LoginKind.AUTHENTICATED, detect("[AuthMe] Successful login!").kind());
		assertEquals(LoginKind.AUTHENTICATED, detect("Successfully registered!").kind());
	}

	@Test
	void libreLoginPromptsAndSuccessMessages() {
		LoginPrompt register = detect("Please register using: /register <password> <password>");
		assertEquals(LoginKind.REGISTER, register.kind());
		assertEquals("register", register.verb());
		assertEquals(2, register.passwordArguments());

		LoginPrompt login = detect("Please login using: /login <password> [2fa_code]");
		assertEquals(LoginKind.LOGIN, login.kind());
		assertEquals("login", login.verb());

		assertEquals(LoginKind.AUTHENTICATED, detect("Registered!").kind());
		assertEquals(LoginKind.AUTHENTICATED, detect("[LibreLogin] Registered!").kind());
		assertEquals(LoginKind.AUTHENTICATED, detect("Logged in!").kind());
		assertEquals(LoginKind.AUTHENTICATED, detect("[LibreLogin] Logged in!").kind());
		assertEquals(LoginKind.AUTHENTICATED, detect("You have been logged in automatically!").kind());
	}

	@Test
	void loginSecurityPromptsAndSuccessMessages() {
		assertEquals(LoginKind.LOGIN, detect("Please log in using /login <password>").kind());
		assertEquals(LoginKind.LOGIN, detect("You are currently not logged in!").kind());
		assertEquals(LoginKind.AUTHENTICATED, detect("Successfully logged in.").kind());
		assertEquals(LoginKind.AUTHENTICATED,
			detect("Successfully registered, you are now logged in.").kind());
	}

	@Test
	void openLoginPromptsAndSuccessMessages() {
		assertEquals(LoginKind.REGISTER,
			detect("Use the command /register <password> <password>").kind());
		assertEquals(LoginKind.LOGIN, detect("Use the command /login <password>").kind());
		assertEquals(LoginKind.AUTHENTICATED, detect("You have successfully logged.").kind());
		assertEquals(LoginKind.AUTHENTICATED, detect("You have successfully registered.").kind());
		assertEquals(LoginKind.AUTHENTICATED, detect("You are already logged in.").kind());
	}

	@Test
	void failuresAndNotLoggedInMessagesAreNotAuthenticated() {
		for (String text : List.of(
			"Login failed! Invalid password.",
			"Registration failed! Password too short.",
			"You are not logged in!",
			"Not registered!",
			"Please register first!",
			"Registering...",
			"This nickname has not yet been registered."
		)) {
			Optional<LoginPrompt> prompt = detector.detect(text);
			assertFalse(prompt.isPresent() && prompt.get().kind() == LoginKind.AUTHENTICATED,
				() -> "must not count as authenticated: " + text);
		}
	}

	@Test
	void nloginPrompt() {
		assertEquals(LoginKind.LOGIN, detect("Please, login with /login <password>").kind());
	}

	@Test
	void libreLoginPrompt() {
		assertEquals(LoginKind.LOGIN, detect("You are not logged in. Please login with /login <password>.").kind());
	}

	@Test
	void loginSecurityPrompt() {
		assertEquals(LoginKind.LOGIN, detect("Please login using /login <password>").kind());
	}

	@Test
	void promptWithRankPrefix() {
		assertEquals(LoginKind.LOGIN, detect("[VIP] Please login with /login <password>").kind());
	}

	@Test
	void commandFirstFormatting() {
		assertEquals(LoginKind.LOGIN, detect("/login <password>").kind());
	}

	@Test
	void shortVerbIsTakenFromTheMessage() {
		assertEquals("l", detect("Please login: /l <password>").verb());
	}

	@Test
	void authenticatedWinsOverTheWordLogin() {
		assertEquals(LoginKind.AUTHENTICATED, detect("Successfully logged in!").kind());
		assertEquals(LoginKind.AUTHENTICATED, detect("You are now logged in").kind());
		assertEquals(LoginKind.AUTHENTICATED, detect("Your session is still valid.").kind());
	}

	@Test
	void serverAnnouncementsAreNotPrompts() {
		assertNoPrompt(detector.detect("Vote for us and win a /login reward!"));
		assertNoPrompt(detector.detect("Welcome to the server, have fun!"));
		assertNoPrompt(detector.detect("Steve joined the game"));
		assertNoPrompt(detector.detect("Use /login rewards to open the crate"));
		assertNoPrompt(detector.detect(""));
		assertNoPrompt(detector.detect(null));
	}

	@Test
	void waitMessageAfterSendingIsNotAPrompt() {
		assertNoPrompt(detector.detect("Please wait a moment before logging in again!"));
	}

	@Test
	void customRuleIsConsultedBeforeTheShippedOnes() {
		LoginDetector custom = new RuleBasedDetector(List.of(
			PromptRule.of("custom.gate", LoginKind.LOGIN, "^Gate closed, /auth \\S+$", "auth")));

		LoginPrompt prompt = custom.detect("Gate closed, /auth hunter2").orElseThrow();
		assertEquals("custom.gate", prompt.ruleId());
		assertEquals("auth", prompt.verb());
	}

	@Test
	void customAuthenticatedRuleStopsPrompts() {
		LoginDetector custom = new RuleBasedDetector(List.of(
			PromptRule.of("custom.done", LoginKind.AUTHENTICATED, "^Access granted")));

		assertEquals(LoginKind.AUTHENTICATED, custom.detect("Access granted").orElseThrow().kind());
	}

	@Test
	void whitespaceAndColourCodesAreNormalised() {
		assertEquals(LoginKind.LOGIN, detect("Please    login   with   /login <password>").kind());
		assertEquals(LoginKind.LOGIN, detect("§cPlease login with /login <password>").kind());
	}

	@Test
	void aliasCommandWithNoProseIsStillARegisterPrompt() {
		LoginPrompt prompt = detect("/reg <password> <password>");
		assertEquals(LoginKind.REGISTER, prompt.kind());
		assertEquals("reg", prompt.verb(), "the mod must use the alias the server printed");
		assertEquals(2, prompt.passwordArguments());
	}

	@Test
	void aliasCommandBehindAPluginPrefix() {
		LoginPrompt prompt = detect("[AuthMe] /reg <password> <password>");
		assertEquals(LoginKind.REGISTER, prompt.kind());
		assertEquals("reg", prompt.verb());
	}

	@Test
	void aliasInTheProseIsUsedForBothDirections() {
		// Servers rewrite the usage line to whatever alias they like; the verb is copied from it so
		// the command the plugin actually parses is the one sent.
		assertEquals("reg", detect("Please register with the command: /reg <password> <password>").verb());
		assertEquals("l", detect("Please login with the command: /l <password>").verb());
		assertEquals("signup", detect("/signup <password> <password>").verb());
	}

	@Test
	void authMeAliasPromptsExactlyAsThePluginPrintsThem() {
		// Captured from AuthMe 6.0.1 with the messages rewritten to aliases: the comma after
		// "Please" is what has to match once the usage line says /reg instead of /register.
		LoginPrompt register = detect("Please, register to the server with the command: /reg <password> <ConfirmPassword>");
		assertEquals(LoginKind.REGISTER, register.kind());
		assertEquals("reg", register.verb());
		assertEquals(2, register.passwordArguments());

		LoginPrompt login = detect("Please, login with the command: /l <password>");
		assertEquals(LoginKind.LOGIN, login.kind());
		assertEquals("l", login.verb());
		assertEquals(1, login.passwordArguments());
	}

	@Test
	void typeAnAliasedCommand() {
		assertEquals(LoginKind.REGISTER, detect("Type /reg <password> <ConfirmPassword>").kind());
	}

	@Test
	void aliasKeepsTheArityOfTheAliasedCommand() {
		assertEquals(2, detect("/reg <password> <password>").passwordArguments());
		assertEquals(1, detect("Please register with the command: /reg <password>").passwordArguments());
	}

	@Test
	void chatBroadcastWithASenderPrefix() {
		// Captured from a real integrated server: /say arrives as player chat, decorated with the
		// sender's display name.
		assertEquals(LoginKind.LOGIN, detect("[Server] Please login with the command: /login <password>").kind());
	}
}
