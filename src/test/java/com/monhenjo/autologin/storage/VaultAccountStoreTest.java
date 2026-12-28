package com.monhenjo.autologin.storage;

import com.monhenjo.autologin.core.Account;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VaultAccountStoreTest {
	@TempDir
	Path dir;

	@Test
	void savesAndReloads() {
		VaultAccountStore store = VaultAccountStore.open(dir);
		store.add("main", "hunter2", "mc.example.com");

		VaultAccountStore reopened = VaultAccountStore.open(dir);
		List<Account> accounts = reopened.all();

		assertEquals(1, accounts.size());
		assertEquals("main", accounts.get(0).label());
		assertEquals("hunter2", accounts.get(0).password());
		assertTrue(reopened.problem().isEmpty());
	}

	@Test
	void passwordIsNotInTheFileInPlainText() throws Exception {
		VaultAccountStore store = VaultAccountStore.open(dir);
		store.add("main", "hunter2", "mc.example.com");

		String onDisk = Files.readString(dir.resolve("accounts.vault"), StandardCharsets.UTF_8);
		assertFalse(onDisk.contains("hunter2"));
		assertFalse(onDisk.contains("main"), "the label is inside the sealed payload too");
	}

	@Test
	void fileIsOwnerOnly() throws Exception {
		VaultAccountStore store = VaultAccountStore.open(dir);
		store.add("main", "hunter2", "mc.example.com");

		Path file = dir.resolve("accounts.vault");
		try {
			var permissions = Files.getPosixFilePermissions(file);
			assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(permissions));
		} catch (UnsupportedOperationException e) {
			// Not a POSIX filesystem; nothing to assert.
		}
	}

	@Test
	void filtersByServer() {
		VaultAccountStore store = VaultAccountStore.open(dir);
		store.add("main", "one", "mc.example.com:25565");
		store.add("other", "two", "other.example.com");
		store.add("any", "three", "*");

		List<Account> offered = store.forServer("mc.example.com");
		assertEquals(2, offered.size());
		assertTrue(offered.stream().anyMatch(account -> account.label().equals("any")));
	}

	@Test
	void unreadableVaultIsReportedAndNeverOverwritten() throws Exception {
		Path file = dir.resolve("accounts.vault");
		Files.writeString(file, "this is not a vault", StandardCharsets.UTF_8);

		VaultAccountStore store = VaultAccountStore.open(dir);
		assertTrue(store.problem().isPresent());
		assertTrue(store.all().isEmpty());

		store.add("main", "hunter2", "mc.example.com");
		assertEquals("this is not a vault", Files.readString(file, StandardCharsets.UTF_8));
	}

	@Test
	void vaultCopiedWithoutItsSaltCannotBeRead() throws Exception {
		VaultAccountStore store = VaultAccountStore.open(dir);
		store.add("main", "hunter2", "mc.example.com");

		// Simulate a copy of the vault to another install: same file, new salt.
		Path other = Files.createDirectory(dir.resolve("other"));
		Files.copy(dir.resolve("accounts.vault"), other.resolve("accounts.vault"));
		Files.write(other.resolve("vault.salt"), Vault.newSalt());

		VaultAccountStore copied = VaultAccountStore.open(other);
		assertTrue(copied.problem().isPresent());
		assertTrue(copied.all().isEmpty());
	}

	@Test
	void markingUsedReordersThePicker() {
		VaultAccountStore store = VaultAccountStore.open(dir);
		Account first = store.add("first", "one", "mc.example.com");
		Account second = store.add("second", "two", "mc.example.com");

		store.markUsed(first.id(), System.currentTimeMillis() + 1_000L);

		assertEquals("first", store.all().get(0).label());
		assertEquals(0, store.find(second.id()).orElseThrow().uses());
		assertEquals(1, store.find(first.id()).orElseThrow().uses());
		assertNotEquals(first.id(), second.id());
	}

	@Test
	void ordersByRecentUseThenNewestCreated() {
		VaultAccountStore store = VaultAccountStore.open(dir);
		store.update(new Account("unused-old", "unused-old", "one", "*", 200L, 0L, 0));
		store.update(new Account("used-newer", "used-newer", "two", "*", 500L, 800L, 1));
		store.update(new Account("unused-new", "unused-new", "three", "*", 700L, 0L, 0));
		store.update(new Account("used-old", "used-old", "four", "*", 100L, 900L, 2));

		VaultAccountStore reopened = VaultAccountStore.open(dir);
		assertEquals(
			List.of("used-old", "used-newer", "unused-new", "unused-old"),
			reopened.all().stream().map(Account::label).toList()
		);
	}

	@Test
	void rejectsPasswordsThatCannotBeSent() {
		VaultAccountStore store = VaultAccountStore.open(dir);
		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
			() -> store.add("bad", "two words", "mc.example.com"));
		assertTrue(store.all().isEmpty());
	}

	@Test
	void editingLabelServerAndPasswordKeepsIdentityAndReloads() {
		VaultAccountStore store = VaultAccountStore.open(dir);
		Account original = store.add("main", "hunter2", "mc.example.com");

		store.update(original.withDetails("alt", "newpass", "other.example.com:25566"));

		VaultAccountStore reopened = VaultAccountStore.open(dir);
		Account edited = reopened.find(original.id()).orElseThrow();
		assertEquals("alt", edited.label());
		assertEquals("newpass", edited.password());
		assertEquals("other.example.com:25566", edited.serverKey());
		assertEquals(original.createdAt(), edited.createdAt());
		assertTrue(reopened.problem().isEmpty());
	}

	@Test
	void deletingByIdPersistsAndLeavesOtherAccountsAlone() {
		VaultAccountStore store = VaultAccountStore.open(dir);
		Account first = store.add("first", "one", "mc.example.com");
		Account second = store.add("second", "two", "mc.example.com");

		assertTrue(store.remove(first.id()));
		assertFalse(store.remove(first.id()));

		VaultAccountStore reopened = VaultAccountStore.open(dir);
		assertEquals(1, reopened.all().size());
		assertEquals(second.id(), reopened.all().get(0).id());
	}

	@Test
	void duplicateLabelsAreRejectedCaseInsensitively() {
		VaultAccountStore store = VaultAccountStore.open(dir);
		Account first = store.add("Main", "hunter2", "mc.example.com");

		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
			() -> store.add("main", "other", "mc.example.com"));
		assertEquals(1, store.all().size());

		Account other = store.add("alt", "other", "mc.example.com");
		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
			() -> store.update(other.withDetails("MAIN", "other", "mc.example.com")));
		assertEquals("alt", store.find(other.id()).orElseThrow().label());
		assertEquals(first.id(), store.findByLabel("main").orElseThrow().id());
	}

	@Test
	void invalidLabelOrPasswordLeavesTheVaultUnchanged() throws Exception {
		VaultAccountStore store = VaultAccountStore.open(dir);
		Account account = store.add("main", "hunter2", "mc.example.com");
		String before = Files.readString(dir.resolve("accounts.vault"), StandardCharsets.UTF_8);

		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
			() -> store.add("   ", "hunter2", "mc.example.com"));
		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
			() -> store.update(account.withDetails("main", "two words", "mc.example.com")));
		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
			() -> store.update(account.withDetails("line\nbreak", "hunter2", "mc.example.com")));

		assertEquals(before, Files.readString(dir.resolve("accounts.vault"), StandardCharsets.UTF_8));
		assertEquals("hunter2", store.find(account.id()).orElseThrow().password());
	}

	@Test
	void usageStatsPersistAcrossReload() {
		VaultAccountStore store = VaultAccountStore.open(dir);
		Account account = store.add("main", "hunter2", "mc.example.com");
		store.markUsed(account.id(), 123_456L);

		Account reloaded = VaultAccountStore.open(dir).find(account.id()).orElseThrow();
		assertEquals(123_456L, reloaded.lastUsedAt());
		assertEquals(1, reloaded.uses());
	}

	@Test
	void newerFormatIsReportedAndNeverOverwritten() throws Exception {
		Path file = dir.resolve("accounts.vault");
		Files.writeString(file, "{\"format\":99,\"payload\":\"AAAA\"}", StandardCharsets.UTF_8);

		VaultAccountStore store = VaultAccountStore.open(dir);
		assertTrue(store.problem().isPresent());
		store.add("main", "hunter2", "mc.example.com");
		assertTrue(Files.readString(file, StandardCharsets.UTF_8).contains("99"));
	}
}
