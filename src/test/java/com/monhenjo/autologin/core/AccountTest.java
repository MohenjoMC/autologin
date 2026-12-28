package com.monhenjo.autologin.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountTest {
	@Test
	void editingDetailsKeepsIdentityAndUsageHistory() {
		Account created = new Account("id-1", "main", "hunter2", "MC.Example.com:25565",
			1_000L, 2_000L, 3);

		Account edited = created.withDetails(" alt ", "second", "mc.example.com:25566");

		assertEquals("id-1", edited.id());
		assertEquals("alt", edited.label());
		assertEquals("second", edited.password());
		assertEquals("mc.example.com:25566", edited.serverKey());
		assertEquals(1_000L, edited.createdAt());
		assertEquals(2_000L, edited.lastUsedAt());
		assertEquals(3, edited.uses());
	}

	@Test
	void labelsAreTrimmedBoundedAndFreeOfControlCharacters() {
		assertEquals("main", Account.normalizeLabel("  main  "));
		assertThrows(IllegalArgumentException.class, () -> Account.normalizeLabel(null));
		assertThrows(IllegalArgumentException.class, () -> Account.normalizeLabel("   "));
		assertThrows(IllegalArgumentException.class, () -> Account.normalizeLabel("a".repeat(65)));
		assertThrows(IllegalArgumentException.class, () -> Account.normalizeLabel("line\nbreak"));
		assertThrows(IllegalArgumentException.class, () -> Account.normalizeLabel("tab\there"));
	}

	@Test
	void unusablePasswordsAreRejectedByUsable() {
		assertTrue(Account.create("main", "hunter2", "*").usable());
		assertTrue(!Account.create("main", "two words", "*").usable());
		assertTrue(!Account.create("main", "", "*").usable());
	}

	@Test
	void displayNameNeverLeaksThePassword() {
		Account named = Account.create("main", "hunter2", "mc.example.com");
		Account unnamed = Account.create("", "hunter2", "mc.example.com");

		assertEquals("main", named.displayName());
		assertEquals("mc.example.com", unnamed.displayName());
		assertTrue(named.toString().indexOf("hunter2") < 0);
	}
}
