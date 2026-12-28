package com.monhenjo.autologin.client.gui;

import com.monhenjo.autologin.client.AutoLoginRuntime;
import com.monhenjo.autologin.client.compat.ClientCompat;
import com.monhenjo.autologin.client.config.Configs;
import com.monhenjo.autologin.core.Account;
import com.monhenjo.autologin.core.ServerKey;
import net.minecraft.ChatFormatting;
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
 * <p>The list is ordered by the store: most recently used first, then newest-created for entries
 * that have not been used yet. Rows are painted through {@link ClientCompat#renderable} so the
 * same screen compiles on the 1.21.x and 26.x lines; interactive pieces stay stock widgets.
 * Passwords are never shown here. Editing opens {@link LoginEditScreen}, where the password field
 * starts blank and leaving it blank keeps the saved value.
 */
public class SavedLoginsScreen extends Screen {
	private static final int MAX_WIDTH = 500;
	private static final int ROW_HEIGHT = 36;
	private static final int ROW_STRIDE = 40;
	private static final int LIST_PADDING = 6;
	private static final int SCROLLBAR_WIDTH = 4;
	private static final int SCROLLBAR_HIT_SLOP = 4;
	private static final int MIN_THUMB_HEIGHT = 18;

	private static final int COLOR_PANEL = 0xB0101318;
	private static final int COLOR_PANEL_BORDER = 0x664A5568;
	private static final int COLOR_ROW = 0xB8181E27;
	private static final int COLOR_ROW_HOVER = 0xD0232B36;
	private static final int COLOR_ROW_BORDER = 0x55445468;
	private static final int COLOR_ROW_BORDER_HOVER = 0xAA6EA8E0;
	private static final int COLOR_ACCENT = 0xFF4A90C2;
	private static final int COLOR_ACCENT_HOVER = 0xFF8FD3FF;
	private static final int COLOR_TEXT = 0xFFFFFFFF;
	private static final int COLOR_META = 0xFFB4BDCA;
	private static final int COLOR_EMPTY_HINT = 0xFF8D98A8;
	private static final int COLOR_SCROLL_TRACK = 0x66000000;
	private static final int COLOR_SCROLL_THUMB = 0xFF6B9BC1;
	private static final int COLOR_SCROLL_THUMB_HOVER = 0xFF9CC7E8;
	private static final int COLOR_SCROLL_THUMB_DRAG = 0xFFBBD9F2;

	private final @Nullable Screen parent;
	private final AutoLoginRuntime runtime;

	private String query = "";
	private int scrollRow;
	private int hoveredIndex = -1;
	private double mouseX = -1;
	private double mouseY = -1;
	private boolean draggingScrollbar;
	private double scrollbarGrabOffset;

	private EditBox searchBox;
	private Button clearButton;
	private StringWidget summary;

	private final List<Button> rowButtons = new ArrayList<>();
	private List<Account> visibleAccounts = List.of();
	private int totalCount;

	private int contentLeft;
	private int contentRight;
	private int contentWidth;
	private int listLeft;
	private int listRight;
	private int listTop;
	private int listBottom;
	private int rowLeft;
	private int rowRight;
	private int scrollbarLeft;
	private int scrollbarTrackTop;
	private int scrollbarTrackBottom;
	private int editButtonWidth;
	private int deleteButtonWidth;
	private int actionsWidth;
	private int visibleRows;
	private int maxScroll;

	public SavedLoginsScreen(@Nullable Screen parent, AutoLoginRuntime runtime) {
		super(Component.translatable("autologin.screen.logins"));
		this.parent = parent;
		this.runtime = runtime;
	}

	@Override
	protected void init() {
		contentWidth = Math.max(160, Math.min(MAX_WIDTH, this.width - 24));
		contentLeft = (this.width - contentWidth) / 2;
		contentRight = contentLeft + contentWidth;

		editButtonWidth = Math.max(44, this.font.width(Component.translatable("autologin.button.edit")) + 14);
		deleteButtonWidth = Math.max(52, this.font.width(Component.translatable("autologin.button.delete")) + 14);
		int actionGap = 4;
		actionsWidth = editButtonWidth + actionGap + deleteButtonWidth;

		int y = 8;
		int titleWidth = this.font.width(this.title);
		addRenderableWidget(new StringWidget((this.width - titleWidth) / 2, y, titleWidth, 12, this.title, this.font));
		y += 13;

		summary = new StringWidget(contentLeft, y, contentWidth, 12, Component.empty(), this.font);
		addRenderableWidget(summary);
		y += 14;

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
		listRight = contentRight;
		listTop = y;
		int footerY = this.height - 28;
		listBottom = Math.max(listTop + ROW_HEIGHT + LIST_PADDING * 2, footerY - 8);
		rowLeft = listLeft + 6;
		rowRight = listRight - 14;
		scrollbarLeft = listRight - 9;
		scrollbarTrackTop = listTop + 6;
		scrollbarTrackBottom = listBottom - 6;

		int innerHeight = Math.max(ROW_HEIGHT, listBottom - listTop - LIST_PADDING * 2);
		visibleRows = Math.max(1, innerHeight / ROW_STRIDE);

		// Painted behind the stock widgets added below.
		addRenderableOnly(ClientCompat.renderable(this::paintList));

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
		hoveredIndex = rowIndexAt(mouseX, mouseY);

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

		rebuildRowButtons();
	}

	private boolean matches(Account account, String needle) {
		if (needle.isEmpty()) {
			return true;
		}

		return account.displayName().toLowerCase(Locale.ROOT).contains(needle)
			|| account.serverKey().toLowerCase(Locale.ROOT).contains(needle)
			|| serverLabel(account).toLowerCase(Locale.ROOT).contains(needle);
	}

	private void rebuildRowButtons() {
		for (Button button : rowButtons) {
			removeWidget(button);
		}
		rowButtons.clear();

		int end = Math.min(visibleAccounts.size(), scrollRow + visibleRows);
		for (int index = scrollRow; index < end; index++) {
			Account account = visibleAccounts.get(index);
			int rowY = rowTop(index - scrollRow);
			int buttonY = rowY + (ROW_HEIGHT - 20) / 2;
			int deleteX = rowRight - 8 - deleteButtonWidth;
			int editX = deleteX - 4 - editButtonWidth;

			Button edit = Button.builder(Component.translatable("autologin.button.edit"),
					button -> ClientCompat.openScreen(new LoginEditScreen(this, runtime, account)))
				.bounds(editX, buttonY, editButtonWidth, 20).build();
			addRenderableWidget(edit);
			rowButtons.add(edit);

			Button delete = Button.builder(Component.translatable("autologin.button.delete"),
					button -> ClientCompat.openScreen(new DeleteLoginScreen(this, runtime, account)))
				.bounds(deleteX, buttonY, deleteButtonWidth, 20).build();
			addRenderableWidget(delete);
			rowButtons.add(delete);
		}
	}

	private int rowTop(int visualRow) {
		return listTop + LIST_PADDING + visualRow * ROW_STRIDE;
	}

	private int rowIndexAt(double x, double y) {
		if (visibleAccounts.isEmpty() || x < rowLeft || x >= rowRight) {
			return -1;
		}

		int contentTop = listTop + LIST_PADDING;
		if (y < contentTop || y >= listBottom - LIST_PADDING) {
			return -1;
		}

		int relative = (int) (y - contentTop);
		int visualRow = relative / ROW_STRIDE;
		if (visualRow < 0 || visualRow >= visibleRows || relative % ROW_STRIDE >= ROW_HEIGHT) {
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
		hoveredIndex = rowIndexAt(mouseX, mouseY);
		rebuildRowButtons();
	}

	private int scrollbarThumbHeight() {
		int trackHeight = scrollbarTrackBottom - scrollbarTrackTop;
		if (visibleAccounts.isEmpty() || trackHeight <= 0) {
			return MIN_THUMB_HEIGHT;
		}

		int scaled = (int) Math.round(trackHeight * (double) visibleRows / visibleAccounts.size());
		return Math.max(MIN_THUMB_HEIGHT, Math.min(trackHeight, scaled));
	}

	private int scrollbarThumbTop(int thumbHeight) {
		int range = (scrollbarTrackBottom - scrollbarTrackTop) - thumbHeight;
		if (range <= 0 || maxScroll <= 0) {
			return scrollbarTrackTop;
		}

		return scrollbarTrackTop + (int) Math.round(range * ((double) scrollRow / maxScroll));
	}

	private boolean overScrollbar(double x, double y) {
		if (maxScroll <= 0) {
			return false;
		}

		return x >= scrollbarLeft - SCROLLBAR_HIT_SLOP
			&& x <= scrollbarLeft + SCROLLBAR_WIDTH + SCROLLBAR_HIT_SLOP
			&& y >= scrollbarTrackTop - 2
			&& y <= scrollbarTrackBottom + 2;
	}

	private void scrollToPointer(double pointerY, double grabOffset) {
		int thumbHeight = scrollbarThumbHeight();
		int range = (scrollbarTrackBottom - scrollbarTrackTop) - thumbHeight;
		if (range <= 0 || maxScroll <= 0) {
			setScrollRow(0);
			return;
		}

		double top = pointerY - grabOffset - scrollbarTrackTop;
		int row = (int) Math.round((top / range) * maxScroll);
		setScrollRow(row);
	}

	@Override
	public void mouseMoved(double x, double y) {
		super.mouseMoved(x, y);
		mouseX = x;
		mouseY = y;
		hoveredIndex = rowIndexAt(x, y);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		mouseX = event.x();
		mouseY = event.y();

		if (event.button() == ClientCompat.PRIMARY_MOUSE_BUTTON && overScrollbar(event.x(), event.y())) {
			int thumbHeight = scrollbarThumbHeight();
			int thumbTop = scrollbarThumbTop(thumbHeight);
			if (event.y() >= thumbTop && event.y() <= thumbTop + thumbHeight) {
				scrollbarGrabOffset = event.y() - thumbTop;
			} else {
				scrollbarGrabOffset = thumbHeight / 2.0;
			}
			draggingScrollbar = true;
			setDragging(true);
			scrollToPointer(event.y(), scrollbarGrabOffset);
			return true;
		}

		boolean handled = super.mouseClicked(event, doubled);
		if (handled) {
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
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (draggingScrollbar) {
			mouseX = event.x();
			mouseY = event.y();
			scrollToPointer(event.y(), scrollbarGrabOffset);
			return true;
		}

		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (draggingScrollbar) {
			draggingScrollbar = false;
			setDragging(false);
			return true;
		}

		return super.mouseReleased(event);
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

	private void paintList(ClientCompat.Painter painter) {
		painter.fill(listLeft, listTop, listRight, listBottom, COLOR_PANEL);
		paintBorder(painter, listLeft, listTop, listRight, listBottom, COLOR_PANEL_BORDER);

		painter.enableScissor(listLeft + 1, listTop + 1, listRight - 1, listBottom - 1);
		if (visibleAccounts.isEmpty()) {
			paintEmptyState(painter);
		} else {
			long now = System.currentTimeMillis();
			int end = Math.min(visibleAccounts.size(), scrollRow + visibleRows);
			for (int index = scrollRow; index < end; index++) {
				paintRow(painter, visibleAccounts.get(index), index, rowTop(index - scrollRow), now);
			}
		}
		painter.disableScissor();

		paintScrollbar(painter);
	}

	private void paintEmptyState(ClientCompat.Painter painter) {
		int maxWidth = Math.max(20, listRight - listLeft - 24);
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
		painter.text(this.font, title, (this.width - this.font.width(title)) / 2, centerY - 10, COLOR_TEXT);
		painter.text(this.font, hint, (this.width - this.font.width(hint)) / 2, centerY + 4, COLOR_EMPTY_HINT);
	}

	private void paintRow(ClientCompat.Painter painter, Account account, int index, int top, long now) {
		boolean hovered = index == hoveredIndex;
		int bottom = top + ROW_HEIGHT;
		painter.fill(rowLeft, top, rowRight, bottom, hovered ? COLOR_ROW_HOVER : COLOR_ROW);
		paintBorder(painter, rowLeft, top, rowRight, bottom, hovered ? COLOR_ROW_BORDER_HOVER : COLOR_ROW_BORDER);
		painter.fill(rowLeft + 1, top + 1, rowLeft + 4, bottom - 1, hovered ? COLOR_ACCENT_HOVER : COLOR_ACCENT);

		int textX = rowLeft + 12;
		int textWidth = Math.max(20, rowRight - 8 - actionsWidth - 8 - textX);
		String label = clip(account.displayName(), textWidth);
		String meta = serverLabel(account) + "  |  " + usageLabel(account, now);
		meta = clip(meta, textWidth);

		painter.text(this.font, label, textX, top + 6, COLOR_TEXT);
		painter.text(this.font, meta, textX, top + 20, COLOR_META);
	}

	private void paintScrollbar(ClientCompat.Painter painter) {
		if (maxScroll <= 0) {
			return;
		}

		painter.fill(scrollbarLeft, scrollbarTrackTop, scrollbarLeft + SCROLLBAR_WIDTH, scrollbarTrackBottom,
			COLOR_SCROLL_TRACK);
		int thumbHeight = scrollbarThumbHeight();
		int thumbTop = scrollbarThumbTop(thumbHeight);
		int color = draggingScrollbar ? COLOR_SCROLL_THUMB_DRAG
			: overScrollbar(mouseX, mouseY) ? COLOR_SCROLL_THUMB_HOVER : COLOR_SCROLL_THUMB;
		painter.fill(scrollbarLeft, thumbTop, scrollbarLeft + SCROLLBAR_WIDTH, thumbTop + thumbHeight, color);
	}

	private static void paintBorder(ClientCompat.Painter painter, int left, int top, int right, int bottom, int color) {
		painter.fill(left, top, right, top + 1, color);
		painter.fill(left, bottom - 1, right, bottom, color);
		painter.fill(left, top, left + 1, bottom, color);
		painter.fill(right - 1, top, right, bottom, color);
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
