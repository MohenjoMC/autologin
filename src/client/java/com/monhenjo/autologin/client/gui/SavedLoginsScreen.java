package com.monhenjo.autologin.client.gui;

import com.monhenjo.autologin.client.AutoLoginRuntime;
import com.monhenjo.autologin.client.compat.ClientCompat;
import com.monhenjo.autologin.client.config.Configs;
import com.monhenjo.autologin.core.Account;
import com.monhenjo.autologin.core.ServerKey;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Manage saved logins: search, scroll, add, edit and delete, with a way through to the Cloth
 * settings screen.
 *
 * <p>Built from stock widgets only so the screen looks like the rest of Minecraft and the same
 * code compiles on the 1.21.x and 26.x lines. The list is ordered by the store: most recently used
 * first, then newest-created for entries that have not been used yet. Passwords are never shown
 * here; editing opens {@link LoginEditScreen}, where the password field starts blank and leaving
 * it blank keeps the saved value.
 */
public class SavedLoginsScreen extends Screen {
	private static final int WIDTH = 360;
	private static final int ROW_HEIGHT = 26;

	private final @Nullable Screen parent;
	private final AutoLoginRuntime runtime;

	private String query = "";
	private int scrollRow;

	private EditBox searchBox;
	private Button clearButton;
	private StringWidget summary;

	private final List<AbstractWidget> rowWidgets = new ArrayList<>();
	private List<Account> visibleAccounts = List.of();
	private int totalCount;

	private int contentLeft;
	private int contentWidth;
	private int listLeft;
	private int listRight;
	private int listTop;
	private int listBottom;
	private int visibleRows;
	private int maxScroll;

	public SavedLoginsScreen(@Nullable Screen parent, AutoLoginRuntime runtime) {
		super(Component.translatable("autologin.screen.logins"));
		this.parent = parent;
		this.runtime = runtime;
	}

	@Override
	protected void init() {
		contentWidth = Math.max(160, Math.min(WIDTH, this.width - 24));
		contentLeft = (this.width - contentWidth) / 2;

		int y = 10;
		int titleWidth = this.font.width(this.title);
		addRenderableWidget(new StringWidget((this.width - titleWidth) / 2, y, titleWidth, 12, this.title, this.font));
		y += 14;

		summary = new StringWidget(contentLeft, y, contentWidth, 12, Component.empty(), this.font);
		addRenderableWidget(summary);
		y += 13;

		if (runtime.store().problem().isPresent()) {
			Component warning = Component.translatable("autologin.screen.logins.problem",
				runtime.store().problem().get()).withStyle(ChatFormatting.RED);
			addRenderableWidget(new StringWidget(0, y, this.width, 12, warning, this.font));
			y += 13;
		}

		int clearWidth = Math.max(44, this.font.width(Component.translatable("autologin.button.clear")) + 14);
		int searchWidth = Math.max(60, contentWidth - clearWidth - 6);
		searchBox = new EditBox(this.font, contentLeft, y, searchWidth, 20,
			Component.translatable("autologin.screen.logins.search"));
		searchBox.setMaxLength(64);
		searchBox.setHint(Component.translatable("autologin.screen.logins.search.hint"));
		searchBox.setValue(query);
		searchBox.setResponder(this::onQueryChanged);
		addRenderableWidget(searchBox);

		clearButton = Button.builder(Component.translatable("autologin.button.clear"),
				button -> searchBox.setValue(""))
			.bounds(contentLeft + searchWidth + 6, y, clearWidth, 20).build();
		clearButton.active = !query.isEmpty();
		addRenderableWidget(clearButton);
		y += 25;

		listLeft = contentLeft;
		listRight = contentLeft + contentWidth;
		listTop = y;
		int footerY = this.height - 28;
		int availableHeight = Math.max(ROW_HEIGHT, footerY - 8 - listTop);
		visibleRows = Math.max(1, availableHeight / ROW_HEIGHT);
		listBottom = listTop + visibleRows * ROW_HEIGHT;

		y = footerY;
		int gap = 6;
		int buttonWidth = (contentWidth - gap * 2) / 3;
		addRenderableWidget(Button.builder(Component.translatable("autologin.button.add"),
				button -> ClientCompat.openScreen(new LoginEditScreen(this, runtime, null)))
			.bounds(contentLeft, y, buttonWidth, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("autologin.button.settings"),
				button -> ClientCompat.openScreen(Configs.screen(this)))
			.bounds(contentLeft + buttonWidth + gap, y, buttonWidth, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("autologin.button.done"),
				button -> onClose())
			.bounds(contentLeft + (buttonWidth + gap) * 2, y, buttonWidth, 20).build());

		refreshList(false);
	}

	private void onQueryChanged(String raw) {
		query = raw == null ? "" : raw;
		if (clearButton != null) {
			clearButton.active = !query.isEmpty();
		}
		refreshList(true);
	}

	private void refreshList(boolean resetScroll) {
		List<Account> all = runtime.store().all();
		totalCount = all.size();
		String needle = query.trim().toLowerCase(Locale.ROOT);
		List<Account> matching = new ArrayList<>();
		for (Account account : all) {
			if (matches(account, needle)) {
				matching.add(account);
			}
		}
		visibleAccounts = List.copyOf(matching);

		maxScroll = Math.max(0, visibleAccounts.size() - visibleRows);
		if (resetScroll) {
			scrollRow = 0;
		} else {
			scrollRow = Math.max(0, Math.min(maxScroll, scrollRow));
		}

		Component summaryText;
		if (needle.isEmpty()) {
			summaryText = Component.translatable("autologin.screen.logins.count",
				String.valueOf(totalCount)).withStyle(ChatFormatting.GRAY);
		} else {
			summaryText = Component.translatable("autologin.screen.logins.count.filtered",
				String.valueOf(visibleAccounts.size()), String.valueOf(totalCount)).withStyle(ChatFormatting.GRAY);
		}
		summary.setMessage(summaryText);
		int summaryWidth = Math.min(contentWidth, this.font.width(summaryText));
		summary.setWidth(summaryWidth);
		summary.setX(contentLeft + (contentWidth - summaryWidth) / 2);

		rebuildRows();
	}

	private boolean matches(Account account, String needle) {
		if (needle.isEmpty()) {
			return true;
		}

		return account.displayName().toLowerCase(Locale.ROOT).contains(needle)
			|| account.serverKey().toLowerCase(Locale.ROOT).contains(needle)
			|| serverLabel(account).toLowerCase(Locale.ROOT).contains(needle);
	}

	private void rebuildRows() {
		for (AbstractWidget widget : rowWidgets) {
			removeWidget(widget);
		}
		rowWidgets.clear();

		if (visibleAccounts.isEmpty()) {
			int maxWidth = Math.max(20, contentWidth - 24);
			String title;
			String hint;
			if (totalCount == 0) {
				title = Component.translatable("autologin.screen.logins.empty").getString();
				hint = Component.translatable("autologin.screen.logins.empty.hint").getString();
			} else {
				String shownQuery = clip(query.trim(), Math.max(10, maxWidth - 80));
				title = Component.translatable("autologin.screen.logins.no-match", shownQuery).getString();
				hint = Component.translatable("autologin.screen.logins.no-match.hint").getString();
			}

			title = clip(title, maxWidth);
			hint = clip(hint, maxWidth);
			int centerY = (listTop + listBottom) / 2;
			addRowWidget(new StringWidget((this.width - this.font.width(title)) / 2, centerY - 10,
				this.font.width(title), 12, Component.literal(title), this.font));
			addRowWidget(new StringWidget((this.width - this.font.width(hint)) / 2, centerY + 4,
				this.font.width(hint), 12, Component.literal(hint).withStyle(ChatFormatting.GRAY), this.font));
			return;
		}

		int editWidth = Math.max(44, this.font.width(Component.translatable("autologin.button.edit")) + 14);
		int deleteWidth = Math.max(52, this.font.width(Component.translatable("autologin.button.delete")) + 14);
		long now = System.currentTimeMillis();
		int end = Math.min(visibleAccounts.size(), scrollRow + visibleRows);
		for (int index = scrollRow; index < end; index++) {
			Account account = visibleAccounts.get(index);
			int visualRow = index - scrollRow;
			int rowY = listTop + visualRow * ROW_HEIGHT;
			int buttonY = rowY + (ROW_HEIGHT - 20) / 2;
			int deleteX = listRight - deleteWidth;
			int editX = deleteX - 4 - editWidth;
			int textX = listLeft + 2;
			int textWidth = Math.max(20, editX - 8 - textX);

			String label = clip(account.displayName(), textWidth);
			addRowWidget(new StringWidget(textX, rowY + 2, textWidth, 12,
				Component.literal(label), this.font));

			String meta = clip(serverLabel(account) + " - " + usageLabel(account, now), textWidth);
			addRowWidget(new StringWidget(textX, rowY + 12, textWidth, 12,
				Component.literal(meta).withStyle(ChatFormatting.GRAY), this.font));

			addRowWidget(Button.builder(Component.translatable("autologin.button.edit"),
					button -> ClientCompat.openScreen(new LoginEditScreen(this, runtime, account)))
				.bounds(editX, buttonY, editWidth, 20).build());

			addRowWidget(Button.builder(Component.translatable("autologin.button.delete"),
					button -> ClientCompat.openScreen(new DeleteLoginScreen(this, runtime, account)))
				.bounds(deleteX, buttonY, deleteWidth, 20).build());
		}
	}

	private void addRowWidget(AbstractWidget widget) {
		addRenderableWidget(widget);
		rowWidgets.add(widget);
	}

	private int rowIndexAt(double x, double y) {
		if (visibleAccounts.isEmpty() || x < listLeft || x >= listRight || y < listTop || y >= listBottom) {
			return -1;
		}

		int visualRow = (int) ((y - listTop) / ROW_HEIGHT);
		if (visualRow < 0 || visualRow >= visibleRows) {
			return -1;
		}

		int index = scrollRow + visualRow;
		return index < visibleAccounts.size() ? index : -1;
	}

	private void setScrollRow(int row) {
		int clamped = Math.max(0, Math.min(maxScroll, row));
		if (clamped == scrollRow) {
			return;
		}

		scrollRow = clamped;
		rebuildRows();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (super.mouseClicked(event, doubled)) {
			return true;
		}

		if (event.button() == ClientCompat.PRIMARY_MOUSE_BUTTON) {
			int index = rowIndexAt(event.x(), event.y());
			if (index >= 0 && index < visibleAccounts.size()) {
				ClientCompat.openScreen(new LoginEditScreen(this, runtime, visibleAccounts.get(index)));
				return true;
			}
		}

		return false;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (scrollY != 0 && maxScroll > 0
			&& x >= listLeft && x < listRight && y >= listTop && y < listBottom) {
			setScrollRow(scrollRow + (scrollY > 0 ? -1 : 1));
			return true;
		}

		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	private String serverLabel(Account account) {
		String key = account.serverKey();
		if (ServerKey.ANY.equals(key)) {
			return Component.translatable("autologin.screen.logins.any-server").getString();
		}
		if (key.isEmpty()) {
			return Component.translatable("autologin.screen.logins.this-server").getString();
		}

		return ServerKey.display(key);
	}

	private String usageLabel(Account account, long now) {
		if (account.uses() <= 0 || account.lastUsedAt() <= 0) {
			return Component.translatable("autologin.screen.logins.never-used").getString();
		}

		return Component.translatable("autologin.screen.logins.used",
			String.valueOf(account.uses()), relativeTime(account.lastUsedAt(), now)).getString();
	}

	private String relativeTime(long then, long now) {
		long seconds = Math.max(0, (now - then) / 1000L);
		if (seconds < 60) {
			return Component.translatable("autologin.time.just-now").getString();
		}

		long minutes = seconds / 60;
		if (minutes < 60) {
			return Component.translatable("autologin.time.minutes-ago", String.valueOf(minutes)).getString();
		}

		long hours = minutes / 60;
		if (hours < 24) {
			return Component.translatable("autologin.time.hours-ago", String.valueOf(hours)).getString();
		}

		long days = hours / 24;
		if (days < 30) {
			return Component.translatable("autologin.time.days-ago", String.valueOf(days)).getString();
		}

		long months = days / 30;
		if (months < 12) {
			return Component.translatable("autologin.time.months-ago", String.valueOf(months)).getString();
		}

		long years = Math.max(1, days / 365);
		return Component.translatable("autologin.time.years-ago", String.valueOf(years)).getString();
	}

	private String clip(String text, int maxWidth) {
		if (this.font.width(text) <= maxWidth) {
			return text;
		}

		String ellipsis = "...";
		int available = Math.max(0, maxWidth - this.font.width(ellipsis));
		return this.font.plainSubstrByWidth(text, available) + ellipsis;
	}

	@Override
	public void onClose() {
		if (parent != null) {
			ClientCompat.openScreen(parent);
		} else {
			super.onClose();
		}
	}
}
