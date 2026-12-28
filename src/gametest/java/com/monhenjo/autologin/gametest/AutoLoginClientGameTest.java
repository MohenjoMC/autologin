package com.monhenjo.autologin.gametest;

import com.monhenjo.autologin.client.AutoLoginClient;
import com.monhenjo.autologin.client.AutoLoginRuntime;
import com.monhenjo.autologin.client.compat.ClientCompat;
import com.monhenjo.autologin.client.config.AutoLoginConfig;
import com.monhenjo.autologin.client.config.Configs;
import com.monhenjo.autologin.client.gui.LoginEditScreen;
import com.monhenjo.autologin.core.Account;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * The whole loop in a real client with a real integrated server, for both behaviours:
 *
 * <ol>
 *   <li>auto-login on: the prompt is answered with no click at all</li>
 *   <li>auto-login off: nothing is sent until the player picks, then "/login test" works</li>
 *   <li>typing the saved label (what the /login suggestion list offers) sends the password</li>
 * </ol>
 *
 * The server side is the gametest mod's {@link TestLoginCommand}: the password really travels as
 * a command packet over the connection.
 */
public class AutoLoginClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		context.getInput().resizeWindow(480, 270);
		context.runOnClient(client -> {
			client.options.framerateLimit().set(20);
			client.options.renderDistance().set(4);
			client.options.simulationDistance().set(5);
		});
		context.waitTicks(2);

		try (TestSingleplayerContext singleplayer = context.worldBuilder()
			.setUseConsistentSettings(true)
			.create()) {
			context.runOnClient(client -> {
				AutoLoginRuntime runtime = AutoLoginClient.runtime();
				runtime.store().all().forEach(account -> runtime.store().remove(account.id()));

				AutoLoginConfig config = Configs.get();
				config.enabled = true;
				config.autoLogin = true;
				config.chatList = true;
				config.detectInSingleplayer = true;
				config.preferredLogin = "";
				config.debug = true;

				runtime.store().add("main", "hunter2", "");
			});

			context.waitTicks(20);
			context.takeScreenshot("autologin-start");

			// 1. auto-login: prompt arrives, password leaves without a click
			singleplayer.getServer().runCommand("say Please login with the command: /login <password>");
			context.waitTicks(25);

			int afterAuto = TestLoginCommand.logins();
			check(afterAuto == 1, "auto-login should have sent exactly one login, got " + afterAuto);
			check("hunter2".equals(TestLoginCommand.lastPassword()),
				"the server received: " + TestLoginCommand.lastPassword());
			context.takeScreenshot("autologin-auto");

			// 2. manual picker: the same prompt must not send anything by itself
			context.runOnClient(client -> {
				// The server already confirmed the previous login, so start a fresh session
				// state as if the player had just rejoined and been prompted again.
				AutoLoginClient.runtime().onJoin("");
				Configs.get().autoLogin = false;
			});

			singleplayer.getServer().runCommand("say Please login with the command: /login <password>");
			context.waitTicks(25);

			check(TestLoginCommand.logins() == afterAuto,
				"with auto-login off nothing may be sent before the player picks");
			int offered = context.computeOnClient(client -> AutoLoginClient.runtime().offered().size());
			check(offered == 1, "the prompt should offer the saved login, got " + offered);
			context.takeScreenshot("autologin-prompt");

			context.runOnClient(client -> AutoLoginClient.runtime().use(1));
			context.waitTicks(20);
			check(TestLoginCommand.logins() == afterAuto + 1, "clicking the option should send the password");

			// 3. the label typed after /login (what the suggestion list offers)
			context.runOnClient(client -> AutoLoginClient.runtime().loginWithAlias("login", "main"));
			context.waitTicks(20);
			check(TestLoginCommand.logins() == afterAuto + 2, "/login <label> should send the saved password");
			check("hunter2".equals(TestLoginCommand.lastPassword()), "the label must resolve to the saved password");

			context.takeScreenshot("autologin-alias");

			// 4. a registration typed by hand is saved once the server confirms it
			context.runOnClient(client -> {
				AutoLoginRuntime runtime = AutoLoginClient.runtime();
				runtime.store().all().forEach(account -> runtime.store().remove(account.id()));
				runtime.onJoin("");
				Configs.get().autoLogin = false;
			});

			singleplayer.getServer().runCommand("say Please register with the command: /register <password> <ConfirmPassword>");
			context.waitTicks(20);

			context.runOnClient(client -> {
				if (client.getConnection() != null) {
					client.getConnection().sendCommand("register hunter2 hunter2");
				}
			});
			context.waitTicks(30);

			check(TestLoginCommand.registrations() == 1, "the test server should have seen the registration");
			int saved = context.computeOnClient(client -> AutoLoginClient.runtime().store().all().size());
			check(saved == 1, "the registration password should have been saved, got " + saved);
			check("hunter2".equals(context.computeOnClient(client ->
					AutoLoginClient.runtime().store().all().get(0).password())),
				"the saved password must be the one that was registered");
			context.takeScreenshot("autologin-saved");

			// 4b. edit keeps identity and changes details; delete removes the row
			Account savedAccount = context.computeOnClient(client ->
				AutoLoginClient.runtime().store().all().get(0));
			context.runOnClient(client -> AutoLoginClient.runtime().updateAccount(
				savedAccount.withDetails("renamed", "newpass", "")));

			Account edited = context.computeOnClient(client ->
				AutoLoginClient.runtime().store().find(savedAccount.id()).orElseThrow());
			check(edited.id().equals(savedAccount.id()), "editing must keep the account id");
			check("renamed".equals(edited.label()), "editing must change the label");
			check("newpass".equals(edited.password()), "editing must change the password");

			// 5. saved logins manager and edit screen render with the new account
			context.runOnClient(client -> AutoLoginClient.runtime().openLogins());
			context.waitTicks(15);
			context.takeScreenshot("autologin-logins");

			context.runOnClient(client -> ClientCompat.openScreen(
				new LoginEditScreen(null, AutoLoginClient.runtime(), edited)));
			context.waitTicks(15);
			context.takeScreenshot("autologin-edit");

			context.runOnClient(client -> AutoLoginClient.runtime().openSettings());
			context.waitTicks(15);
			context.takeScreenshot("autologin-config");

			context.runOnClient(client -> AutoLoginClient.runtime().removeAccount(savedAccount.id()));
			int remaining = context.computeOnClient(client -> AutoLoginClient.runtime().store().all().size());
			check(remaining == 0, "deleting the account should leave the store empty, got " + remaining);

			// 6. registration auto-save across real plugin message formats and server addresses
			context.runOnClient(client -> {
				AutoLoginRuntime runtime = AutoLoginClient.runtime();
				runtime.store().all().forEach(account -> runtime.store().remove(account.id()));
				AutoLoginConfig config = Configs.get();
				config.enabled = true;
				config.autoLogin = false;
				config.chatList = true;
				config.detectInSingleplayer = true;
				runtime.onJoin("MC.Example.com:25565");
			});

			// AuthMe: "Successfully registered!" and a two-argument register command.
			simulateRegistration(context, "MC.Example.com:25565",
				"Please, register to the server with the command: /register <password> <ConfirmPassword>",
				"/register authmepass authmepass",
				"Successfully registered!");
			check(autoSaveCount(context) == 1, "AuthMe registration should be auto-saved");
			check(savedOn(context, "mc.example.com", "authmepass"),
				"AuthMe password should be saved under the normalised server key");

			// LibreLogin: "Registered!" on a non-default port.
			simulateRegistration(context, "play.example.net:25566",
				"Please register using: /register <password> <password>",
				"/register sharedpass sharedpass",
				"Registered!");
			check(autoSaveCount(context) == 2, "LibreLogin registration should be auto-saved");
			check(savedOn(context, "play.example.net:25566", "sharedpass"),
				"LibreLogin password should be saved for the non-default port");

			// LoginSecurity: one-argument register and a sentence-style success message, IPv6.
			simulateRegistration(context, "[::1]:25565",
				"Please register using /register <password>",
				"/register lspass",
				"Successfully registered, you are now logged in.");
			check(autoSaveCount(context) == 3, "LoginSecurity registration should be auto-saved");
			check(savedOn(context, "[::1]", "lspass"),
				"LoginSecurity password should be saved under the IPv6 key");

			// OpeNLogin/nLogin: same host and password as LibreLogin, but the default port is a
			// different server and must get its own entry with a unique label.
			simulateRegistration(context, "play.example.net:25565",
				"Use the command /register <password> <password>",
				"/register sharedpass sharedpass",
				"You have successfully registered.");
			check(autoSaveCount(context) == 4, "OpeNLogin registration should be auto-saved");
			check(savedOn(context, "play.example.net", "sharedpass"),
				"default-port server should have its own saved login");
			check(context.computeOnClient(client ->
					AutoLoginClient.runtime().store().all().stream().map(Account::label).distinct().count()) == 4,
				"auto-saved labels must be unique across servers");
			check(context.computeOnClient(client ->
					AutoLoginClient.runtime().store().forServer("play.example.net:25566").size()) == 1,
				"the non-default port must not see the default-port account");

			// A failed registration, a mismatched confirmation, and a duplicate password on the
			// same server must not add anything.
			simulateRegistration(context, "fail.example.com",
				"Please register with the command: /register <password> <password>",
				"/register failpass failpass",
				"Registration failed! Password too short.");
			simulateRegistration(context, "typo.example.com",
				"Please register with the command: /register <password> <password>",
				"/register onepass twopass",
				"Registered!");
			simulateRegistration(context, "mc.example.com",
				"Please register with the command: /register <password> <password>",
				"/register authmepass authmepass",
				"Successfully registered!");
			check(autoSaveCount(context) == 4,
				"failed, mistyped or duplicate registrations must not be saved");

			// A pending registration must not leak across a server change.
			context.runOnClient(client -> {
				AutoLoginRuntime runtime = AutoLoginClient.runtime();
				runtime.onJoin("stale.example.com");
				runtime.onServerText("Please register with the command: /register <password> <password>");
				runtime.onOutgoingCommand("/register stalepass stalepass");
			});
			simulateRegistration(context, "fresh.example.com",
				"Please register with the command: /register <password> <password>",
				"/register freshpass freshpass",
				"Registered!");
			check(autoSaveCount(context) == 5, "the fresh server's registration should be saved");
			check(savedOn(context, "fresh.example.com", "freshpass"),
				"the fresh server must get its own password, not the stale one");
			check(context.computeOnClient(client ->
					AutoLoginClient.runtime().store().forServer("stale.example.com").size()) == 0,
				"the stale registration must not be saved");

			// The auto-saved password is usable: rejoining AuthMe's server logs in automatically.
			int beforeLogin = TestLoginCommand.logins();
			context.runOnClient(client -> {
				AutoLoginClient.runtime().onJoin("mc.example.com");
				Configs.get().autoLogin = true;
				AutoLoginClient.runtime().onServerText("Please login with the command: /login <password>");
			});
			context.waitTicks(25);
			check(TestLoginCommand.logins() == beforeLogin + 1,
				"the auto-saved password should be sent on the next login prompt");
			check("authmepass".equals(TestLoginCommand.lastPassword()),
				"the server should receive the auto-saved AuthMe password, got " + TestLoginCommand.lastPassword());
		}
	}

	private static void simulateRegistration(ClientGameTestContext context, String server,
			String prompt, String command, String success) {
		context.runOnClient(client -> {
			AutoLoginRuntime runtime = AutoLoginClient.runtime();
			runtime.onJoin(server);
			runtime.onServerText(prompt);
			runtime.onOutgoingCommand(command);
			runtime.onServerText(success);
		});
	}

	private static int autoSaveCount(ClientGameTestContext context) {
		return context.computeOnClient(client -> AutoLoginClient.runtime().store().all().size());
	}

	private static boolean savedOn(ClientGameTestContext context, String server, String password) {
		return context.computeOnClient(client -> AutoLoginClient.runtime().store().forServer(server).stream()
			.anyMatch(account -> password.equals(account.password())));
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
