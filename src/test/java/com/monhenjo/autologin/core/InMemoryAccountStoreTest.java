package com.monhenjo.autologin.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryAccountStoreTest {
	private final InMemoryAccountStore store = new InMemoryAccountStore();

	@Test
	void addsUpdatesAndRemovesByStableId() {
		Account account = store.add("main", "hunter2", "mc.example.com");

		Account edited = account.withDetails("renamed", "second", "mc.example.com");
		store.update(edited);

		assertEquals(1, store.all().size());
		assertEquals("renamed", store.find(account.id()).orElseThrow().label());
		assertEquals("second", store.find(account.id()).orElseThrow().password());
		assertTrue(store.remove(account.id()));
		assertTrue(store.all().isEmpty());
		assertFalse(store.remove(account.id()));
	}

	@Test
	void rejectsDuplicateLabelsIgnoringCase() {
		store.add("Main", "hunter2", "mc.example.com");

		assertThrows(IllegalArgumentException.class,
			() -> store.add("main", "other", "mc.example.com"));
		assertEquals(1, store.all().size());
	}

	@Test
	void updateCannotRenameOntoAnotherAccountsLabel() {
		Account first = store.add("first", "one", "mc.example.com");
		store.add("second", "two", "mc.example.com");

		assertThrows(IllegalArgumentException.class,
			() -> store.update(first.withDetails("SECOND", "one", "mc.example.com")));
		assertEquals("first", store.find(first.id()).orElseThrow().label());
	}

	@Test
	void rejectsInvalidPasswordsOnAddAndUpdate() {
		assertThrows(IllegalArgumentException.class, () -> store.add("main", "two words", "*"));

		Account account = store.add("main", "hunter2", "*");
		assertThrows(IllegalArgumentException.class,
			() -> store.update(account.withDetails("main", "two words", "*")));
		assertEquals("hunter2", store.find(account.id()).orElseThrow().password());
	}

	@Test
	void findsByLabelIgnoringCase() {
		Account account = store.add("Main", "hunter2", "*");
		assertEquals(account.id(), store.findByLabel(" main ").orElseThrow().id());
		assertTrue(store.findByLabel("missing").isEmpty());
		assertTrue(store.findByLabel("").isEmpty());
	}

	@Test
	void ordersByRecentUseThenNewestCreated() {
		store.update(new Account("unused-old", "unused-old", "one", "*", 200L, 0L, 0));
		store.update(new Account("used-newer", "used-newer", "two", "*", 500L, 800L, 1));
		store.update(new Account("unused-new", "unused-new", "three", "*", 700L, 0L, 0));
		store.update(new Account("used-old", "used-old", "four", "*", 100L, 900L, 2));

		assertEquals(
			java.util.List.of("used-old", "used-newer", "unused-new", "unused-old"),
			store.all().stream().map(Account::label).toList()
		);
	}
}
