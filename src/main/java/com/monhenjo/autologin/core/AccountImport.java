package com.monhenjo.autologin.core;

import java.util.List;
import java.util.Optional;

/**
 * Moves accounts from an older store into a live one without losing data or duplicating entries.
 *
 * <p>Kept in {@code core} so the migration rules are unit-tested without a Minecraft client:
 * identical entries are skipped, label collisions get a fresh unique label, unusable rows are
 * dropped, and a store that cannot persist stops the import instead of pretending it worked.
 */
public final class AccountImport {
	private AccountImport() {
	}

	public static int importInto(AccountStore target, List<Account> legacy) {
		if (target == null || legacy == null || target.problem().isPresent()) {
			return 0;
		}

		int imported = 0;

		for (Account account : legacy) {
			if (account == null || account.label().isBlank() || !account.usable()) {
				continue;
			}

			if (target.problem().isPresent()) {
				break;
			}

			String label = account.label().trim();
			Optional<Account> existing = target.findByLabel(label);

			if (existing.isPresent()) {
				Account found = existing.get();
				if (found.password().equals(account.password())
					&& found.serverKey().equals(account.serverKey())) {
					continue;
				}

				label = RegisterCapture.labelFor(label, target.all());
			}

			try {
				target.add(label, account.password(), account.serverKey());
				imported++;
			} catch (IllegalArgumentException ignored) {
				// Invalid or colliding row: leave it out rather than aborting the rest of the import.
			}
		}

		return imported;
	}
}
