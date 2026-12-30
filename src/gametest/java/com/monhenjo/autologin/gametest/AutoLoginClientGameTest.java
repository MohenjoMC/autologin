package com.monhenjo.autologin.gametest;

import com.monhenjo.autologin.client.AutoLoginClient;
import com.monhenjo.autologin.client.AutoLoginRuntime;
import com.monhenjo.autologin.client.compat.ClientCompat;
import com.monhenjo.autologin.client.config.AutoLoginConfig;
import com.monhenjo.autologin.client.config.Configs;
import com.monhenjo.autologin.client.config.SaveMode;
import com.monhenjo.autologin.client.gui.LoginEditScreen;
import com.monhenjo.autologin.client.gui.SavedLoginsScreen;
import com.monhenjo.autologin.core.Account;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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
				config.saveMode = SaveMode.AUTO;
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

			// 5. saved logins manager: searchable, scrollable, recent-first
			seedUiAccounts(context);
			context.runOnClient(client -> AutoLoginClient.runtime().openLogins());
			context.waitTicks(15);
			context.takeScreenshot("autologin-logins");

			SavedLoginsScreen savedScreen = context.computeOnClient(client -> {
				Screen screen = ClientCompat.currentScreen();
				check(screen instanceof SavedLoginsScreen, "the saved logins screen should be open, got " + screen);
				return (SavedLoginsScreen) screen;
			});

			check(editButtonCount(context) >= 2, "the list should show action buttons for visible rows");
			check("recent".equals(openTopEditAndReadLabel(context)),
				"the first row should be the most recently used login");
			returnToLogins(context, savedScreen);

			check("recent".equals(openTopRowAndReadLabel(context)),
				"clicking the row itself should open the same edit screen");
			returnToLogins(context, savedScreen);

			EditBox search = context.computeOnClient(client -> {
				Screen screen = ClientCompat.currentScreen();
				check(screen instanceof SavedLoginsScreen, "the saved logins screen should be open again");
				return findEditBox(screen);
			});
			clickAt(context, search.getX() + search.getWidth() / 2.0, search.getY() + search.getHeight() / 2.0);
			context.getInput().typeChars("play");
			context.waitTicks(3);
			check("play".equals(currentSearchValue(context, savedScreen)), "typing should fill the search box");
			check(editButtonCount(context) == 1,
				"search should show only the matching login, got " + editButtonCount(context) + " edit button(s)");
			context.takeScreenshot("autologin-search");
			check("unused-newest".equals(openTopEditAndReadLabel(context)),
				"searching by server should show the matching login");
			returnToLogins(context, savedScreen);

			setSearchValue(context, savedScreen, "no-such-login");
			context.waitTicks(2);
			check(editButtonCount(context) == 0, "a search with no matches should show no rows");

			Button clear = findButton(context, savedScreen, "autologin.button.clear");
			clickAt(context, clear.getX() + clear.getWidth() / 2.0, clear.getY() + clear.getHeight() / 2.0);
			context.waitTicks(3);
			check(currentSearchValue(context, savedScreen).isEmpty(), "Clear should empty the search box");
			check(editButtonCount(context) >= 2, "clearing search should bring the rows back");

			context.getInput().setCursorPos(savedScreen.width / 2.0, savedScreen.height * 0.55);
			context.waitTicks(2);
			context.getInput().scroll(0, -1);
			context.waitTicks(3);
			check("second".equals(openTopEditAndReadLabel(context)),
				"scrolling down should bring the second login into the top row");
			returnToLogins(context, savedScreen);

			context.getInput().setCursorPos(savedScreen.width / 2.0, savedScreen.height * 0.55);
			context.waitTicks(2);
			context.getInput().scroll(0, 1);
			context.waitTicks(3);
			check("recent".equals(openTopEditAndReadLabel(context)),
				"scrolling back up should restore the most recent login to the top");
			returnToLogins(context, savedScreen);

			Account recentAccount = context.computeOnClient(client ->
				AutoLoginClient.runtime().store().findByLabel("recent").orElseThrow());
			context.runOnClient(client -> ClientCompat.openScreen(
				new LoginEditScreen(null, AutoLoginClient.runtime(), recentAccount)));
			context.waitTicks(15);
			context.takeScreenshot("autologin-edit");

			context.runOnClient(client -> AutoLoginClient.runtime().openSettings());
			context.waitTicks(15);
			context.takeScreenshot("autologin-config");

			context.runOnClient(client -> {
				AutoLoginRuntime runtime = AutoLoginClient.runtime();
				runtime.store().all().forEach(account -> runtime.store().remove(account.id()));
			});
			int remaining = context.computeOnClient(client -> AutoLoginClient.runtime().store().all().size());
			check(remaining == 0, "deleting the account should leave the store empty, got " + remaining);

			// 6. registration auto-save across real plugin message formats and server addresses
			context.runOnClient(client -> {
				AutoLoginRuntime runtime = AutoLoginClient.runtime();
				runtime.store().all().forEach(account -> runtime.store().remove(account.id()));
				AutoLoginConfig config = Configs.get();
				config.enabled = true;
				config.autoLogin = false;
				config.saveMode = SaveMode.AUTO;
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

			// 7. a password typed into /login (already registered) is saved after auth confirms it
			context.runOnClient(client -> {
				AutoLoginRuntime runtime = AutoLoginClient.runtime();
				runtime.store().all().forEach(account -> runtime.store().remove(account.id()));
				AutoLoginConfig config = Configs.get();
				config.enabled = true;
				config.autoLogin = false;
				config.chatList = true;
				config.detectInSingleplayer = true;
				config.saveMode = SaveMode.AUTO;
			});
			simulateLogin(context, "login.example.com",
				"Please login with the command: /login <password>",
				"/login secretlogin",
				"Successful login!");
			check(autoSaveCount(context) == 1, "a confirmed manual login should be saved");
			check(savedOn(context, "login.example.com", "secretlogin"),
				"the password typed into /login should be saved for that server");

			simulateLogin(context, "login.example.com",
				"Please login with the command: /login <password>",
				"/login secretlogin",
				"Successful login!");
			check(autoSaveCount(context) == 1,
				"logging in with an already saved password must not add a duplicate");

			// Ask mode: nothing is saved until the chat Save button is clicked.
			context.runOnClient(client -> {
				AutoLoginClient.runtime().store().all()
					.forEach(account -> AutoLoginClient.runtime().store().remove(account.id()));
				Configs.get().saveMode = SaveMode.ASK;
			});
			simulateLogin(context, "ask.example.com",
				"Please login with the command: /login <password>",
				"/login askpass",
				"Successful login!");
			check(autoSaveCount(context) == 0, "Ask mode must wait for confirmation");
			context.runOnClient(client -> AutoLoginClient.runtime().confirmPendingSave());
			check(savedOn(context, "ask.example.com", "askpass"),
				"confirming should save the captured login password");

			// Discarding the prompt leaves the store unchanged.
			simulateLogin(context, "discard.example.com",
				"Please login with the command: /login <password>",
				"/login discardpass",
				"Successful login!");
			context.runOnClient(client -> AutoLoginClient.runtime().discardPendingSave());
			check(!savedOn(context, "discard.example.com", "discardpass"),
				"discarding the prompt must not save the password");

			// Off mode: confirmed logins are never saved.
			context.runOnClient(client -> Configs.get().saveMode = SaveMode.OFF);
			simulateLogin(context, "off.example.com",
				"Please login with the command: /login <password>",
				"/login offpass",
				"Successful login!");
			check(!savedOn(context, "off.example.com", "offpass"),
				"Off mode must not save the password");
			context.runOnClient(client -> Configs.get().saveMode = SaveMode.AUTO);
		}
	}

	private static void seedUiAccounts(ClientGameTestContext context) {
		context.runOnClient(client -> {
			AutoLoginRuntime runtime = AutoLoginClient.runtime();
			runtime.store().all().forEach(account -> runtime.store().remove(account.id()));

			runtime.store().update(new Account("used-old", "recent", "one", "mc.example.com", 1_000L, 9_000L, 3));
			runtime.store().update(new Account("used-second", "second", "two", "mc.example.com", 2_000L, 8_000L, 2));
			runtime.store().update(new Account("used-third", "third", "three", "mc.example.com", 3_000L, 7_000L, 1));
			runtime.store().update(new Account("unused-newest", "unused-newest", "four", "play.example.net", 10_000L, 0L, 0));
			runtime.store().update(new Account("unused-5", "unused-5", "five", "mc.example.com", 5_000L, 0L, 0));
			runtime.store().update(new Account("unused-4", "unused-4", "six", "mc.example.com", 4_000L, 0L, 0));
			runtime.store().update(new Account("unused-3", "unused-3", "seven", "mc.example.com", 3_000L, 0L, 0));
			runtime.store().update(new Account("unused-2", "unused-2", "eight", "mc.example.com", 2_000L, 0L, 0));
			runtime.store().update(new Account("unused-1", "unused-1", "nine", "mc.example.com", 1_000L, 0L, 0));
		});
	}

	private static void clickAt(ClientGameTestContext context, double x, double y) {
		context.getInput().setCursorPos(x, y);
		context.waitTicks(1);
		context.getInput().pressMouse(ClientCompat.PRIMARY_MOUSE_BUTTON);
		context.getInput().releaseMouse(ClientCompat.PRIMARY_MOUSE_BUTTON);
	}

	private static EditBox findEditBox(Screen screen) {
		for (GuiEventListener child : screen.children()) {
			if (child instanceof EditBox box) {
				return box;
			}
		}

		throw new AssertionError("the screen has no search field");
	}

	private static Button findButton(ClientGameTestContext context, SavedLoginsScreen screen, String key) {
		return context.computeOnClient(client -> {
			String label = Component.translatable(key).getString();
			for (GuiEventListener child : screen.children()) {
				if (child instanceof Button button && ClientCompat.isVisible(button) && button.isActive()
					&& button.getMessage().getString().equals(label)) {
					return button;
				}
			}

			throw new AssertionError("no active button labelled " + label);
		});
	}

	private static int editButtonCount(ClientGameTestContext context) {
		return context.computeOnClient(client -> {
			Screen screen = ClientCompat.currentScreen();
			String label = Component.translatable("autologin.button.edit").getString();
			int count = 0;
			for (GuiEventListener child : screen.children()) {
				if (child instanceof Button button && ClientCompat.isVisible(button) && button.isActive()
					&& button.getMessage().getString().equals(label)) {
					count++;
				}
			}
			return count;
		});
	}

	private static String currentSearchValue(ClientGameTestContext context, SavedLoginsScreen screen) {
		return context.computeOnClient(client -> findEditBox(screen).getValue());
	}

	private static void setSearchValue(ClientGameTestContext context, SavedLoginsScreen screen, String value) {
		context.runOnClient(client -> findEditBox(screen).setValue(value));
	}

	private static String openTopEditAndReadLabel(ClientGameTestContext context) {
		Button edit = topEditButton(context);
		clickAt(context, edit.getX() + edit.getWidth() / 2.0, edit.getY() + edit.getHeight() / 2.0);
		context.waitTicks(5);
		return currentEditLabel(context);
	}

	private static String openTopRowAndReadLabel(ClientGameTestContext context) {
		Button edit = topEditButton(context);
		SavedLoginsScreen screen = context.computeOnClient(client -> {
			Screen current = ClientCompat.currentScreen();
			check(current instanceof SavedLoginsScreen, "the saved logins screen should be open, got " + current);
			return (SavedLoginsScreen) current;
		});
		clickAt(context, screen.width * 0.25, edit.getY() + edit.getHeight() / 2.0);
		context.waitTicks(5);
		return currentEditLabel(context);
	}

	private static Button topEditButton(ClientGameTestContext context) {
		return context.computeOnClient(client -> {
			Screen screen = ClientCompat.currentScreen();
			String label = Component.translatable("autologin.button.edit").getString();
			List<Button> buttons = new ArrayList<>();
			for (GuiEventListener child : screen.children()) {
				if (child instanceof Button button && ClientCompat.isVisible(button) && button.isActive()
					&& button.getMessage().getString().equals(label)) {
					buttons.add(button);
				}
			}
			buttons.sort(Comparator.comparingInt(Button::getY).thenComparingInt(Button::getX));
			check(!buttons.isEmpty(), "expected at least one Edit button");
			return buttons.get(0);
		});
	}

	private static String currentEditLabel(ClientGameTestContext context) {
		return context.computeOnClient(client -> {
			Screen screen = ClientCompat.currentScreen();
			check(screen instanceof LoginEditScreen, "clicking Edit should open LoginEditScreen, got " + screen);
			return findEditBox(screen).getValue();
		});
	}

	private static void returnToLogins(ClientGameTestContext context, SavedLoginsScreen screen) {
		context.runOnClient(client -> ClientCompat.openScreen(screen));
		context.waitTicks(3);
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

	private static void simulateLogin(ClientGameTestContext context, String server,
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
