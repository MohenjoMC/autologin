package com.monhenjo.autologin.client.config;

import com.monhenjo.autologin.AutoLogin;
import com.monhenjo.autologin.core.Account;
import com.monhenjo.autologin.core.AccountImport;
import com.monhenjo.autologin.storage.VaultAccountStore;

import java.util.ArrayList;
import java.util.List;

/**
 * One-time move from the plain-text rows in {@code autologin.json} into the encrypted vault.
 *
 * <p>Only runs when the config still has rows. If the vault cannot be opened or written the rows
 * are left alone, so a broken vault can never cost the player their saved logins. Once every row
 * has been imported the config list is cleared and saved, so no plain-text copy is left behind.
 */
public final class LegacyImport {
	private LegacyImport() {
	}

	public static int importInto(AutoLoginConfig config, VaultAccountStore vault) {
		if (config.logins == null || config.logins.isEmpty()) {
			return 0;
		}

		if (vault.problem().isPresent()) {
			AutoLogin.LOGGER.warn("autologin: leaving legacy config logins in place - {}",
				vault.problem().get());
			return 0;
		}

		List<Account> legacy = new ArrayList<>();
		for (AutoLoginConfig.LoginEntry entry : config.logins) {
			if (entry == null || entry.label == null || entry.label.isBlank()) {
				continue;
			}

			legacy.add(Account.create(entry.label, entry.password, entry.server));
		}

		int imported = AccountImport.importInto(vault, legacy);

		if (vault.problem().isPresent()) {
			AutoLogin.LOGGER.warn("autologin: could not import every legacy login into the vault - {}",
				vault.problem().get());
			return imported;
		}

		config.logins.clear();
		Configs.save();
		AutoLogin.LOGGER.info("autologin: moved {} saved login(s) from the config into the encrypted vault",
			imported);
		return imported;
	}
}
