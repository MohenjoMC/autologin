package com.monhenjo.autologin.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountImportTest {
	@Test
	void importsLegacyAccountsOnce() {
		InMemoryAccountStore target = new InMemoryAccountStore();
		Account legacy = Account.create("main", "hunter2", "mc.example.com");

		assertEquals(1, AccountImport.importInto(target, List.of(legacy)));
		assertEquals(0, AccountImport.importInto(target, List.of(legacy)),
			"an identical legacy row must not be imported twice");
		assertEquals(1, target.all().size());
	}

	@Test
	void renamesLabelCollisionsInsteadOfOverwriting() {
		InMemoryAccountStore target = new InMemoryAccountStore();
		target.add("main", "current", "mc.example.com");

		int imported = AccountImport.importInto(target, List.of(
			Account.create("main", "different", "mc.example.com")));

		assertEquals(1, imported);
		assertEquals(2, target.all().size());
		assertTrue(target.findByLabel("main2").isPresent());
		assertEquals("current", target.findByLabel("main").orElseThrow().password());
	}

	@Test
	void skipsInvalidRowsButImportsTheRest() {
		InMemoryAccountStore target = new InMemoryAccountStore();

		int imported = AccountImport.importInto(target, List.of(
			Account.create("", "hunter2", "*"),
			Account.create("bad", "two words", "*"),
			Account.create("good", "hunter2", "*")));

		assertEquals(1, imported);
		assertEquals(1, target.all().size());
		assertEquals("good", target.all().get(0).label());
	}

	@Test
	void refusesToImportIntoAStoreWithAProblem() {
		InMemoryAccountStore target = new InMemoryAccountStore("cannot save");

		assertEquals(0, AccountImport.importInto(target, List.of(
			Account.create("main", "hunter2", "*"))));
		assertTrue(target.all().isEmpty());
	}
}
