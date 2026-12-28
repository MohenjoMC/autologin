package com.monhenjo.autologin.client.gui;

import com.monhenjo.autologin.client.AutoLoginRuntime;
import com.monhenjo.autologin.client.compat.ClientCompat;
import com.monhenjo.autologin.client.config.Configs;
import com.monhenjo.autologin.core.Account;
import com.monhenjo.autologin.core.ServerKey;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Manage saved logins: add, edit and delete, with a way through to the Cloth settings screen.
 *
 * <p>Built from stock widgets only so the same code compiles on the 1.21.x and 26.x lines.
 * Passwords are never shown here; editing opens {@link LoginEditScreen}, where the password field
 * starts blank and leaving it blank keeps the saved value.
 */
public class SavedLoginsScreen extends Screen {
	private static final int WIDTH = 360;
	private static final int ROW = 24;

	private final @Nullable Screen parent;
	private final AutoLoginRuntime runtime;
	private int page;

	public SavedLoginsScreen(@Nullable Screen parent, AutoLoginRuntime runtime) {
		this(parent, runtime, 0);
	}

	private SavedLoginsScreen(@Nullable Screen parent, AutoLoginRuntime runtime, int page) {
		super(Component.translatable("autologin.screen.logins"));
		this.parent = parent;
		this.runtime = runtime;
		this.page = Math.max(0, page);
	}

	@Override
	protected void init() {
		int left = (this.width - WIDTH) / 2;
		int top = 14;
		int right = left + WIDTH;

		int titleWidth = this.font.width(this.title);
		addRenderableWidget(new StringWidget((this.width - titleWidth) / 2, top, titleWidth, 12, this.title, this.font));
		top += 22;

		int y = top;
		if (runtime.store().problem().isPresent()) {
			Component warning = Component.translatable("autologin.screen.logins.problem",
				runtime.store().problem().get()).withStyle(ChatFormatting.RED);
			addRenderableWidget(new StringWidget(0, y, this.width, 12, warning, this.font));
			y += 18;
		}

		List<Account> accounts = runtime.store().all();
		int availableRows = Math.max(1, (this.height - y - 74) / ROW);
		int pageSize = Math.min(7, availableRows);
		int pages = Math.max(1, (accounts.size() + pageSize - 1) / pageSize);
		if (page >= pages) {
			page = pages - 1;
		}

		int from = page * pageSize;
		int to = Math.min(accounts.size(), from + pageSize);

		if (accounts.isEmpty()) {
			addRenderableWidget(new StringWidget(left, y, WIDTH, 12,
				Component.translatable("autologin.screen.logins.empty"), this.font));
			y += ROW;
		} else {
			for (int i = from; i < to; i++) {
				Account account = accounts.get(i);
				int rowY = y + (i - from) * ROW;
				int editWidth = 58;
				int deleteWidth = 64;
				int textWidth = WIDTH - editWidth - deleteWidth - 8;

				String rowText = account.displayName() + " @ " + ServerKey.display(account.serverKey());
				String clipped = this.font.plainSubstrByWidth(rowText, textWidth);
				addRenderableWidget(new StringWidget(left, rowY + 5, textWidth, 12,
					Component.literal(clipped), this.font));

				addRenderableWidget(Button.builder(Component.translatable("autologin.button.edit"),
						button -> ClientCompat.openScreen(new LoginEditScreen(this, runtime, account)))
					.bounds(right - editWidth - deleteWidth - 4, rowY, editWidth, 20).build());

				addRenderableWidget(Button.builder(Component.translatable("autologin.button.delete"),
						button -> ClientCompat.openScreen(new DeleteLoginScreen(this, runtime, account)))
					.bounds(right - deleteWidth, rowY, deleteWidth, 20).build());
			}

			y += Math.max(1, to - from) * ROW;
		}

		if (pages > 1) {
			int navWidth = 90;
			if (page > 0) {
				int target = page - 1;
				addRenderableWidget(Button.builder(Component.translatable("autologin.button.prev"),
						button -> ClientCompat.openScreen(new SavedLoginsScreen(parent, runtime, target)))
					.bounds(left, y + 2, navWidth, 20).build());
			}
			if (page < pages - 1) {
				int target = page + 1;
				addRenderableWidget(Button.builder(Component.translatable("autologin.button.next"),
						button -> ClientCompat.openScreen(new SavedLoginsScreen(parent, runtime, target)))
					.bounds(right - navWidth, y + 2, navWidth, 20).build());
			}
			Component count = Component.translatable("autologin.screen.logins.count",
				String.valueOf(accounts.size()));
			addRenderableWidget(new StringWidget(0, y + 6, this.width, 12, count, this.font));
			y += ROW;
		}

		int bottom = Math.max(y + 8, this.height - 30);
		int gap = 6;
		int buttonWidth = (WIDTH - gap * 2) / 3;

		addRenderableWidget(Button.builder(Component.translatable("autologin.button.add"),
				button -> ClientCompat.openScreen(new LoginEditScreen(this, runtime, null)))
			.bounds(left, bottom, buttonWidth, 20).build());

		addRenderableWidget(Button.builder(Component.translatable("autologin.button.settings"),
				button -> ClientCompat.openScreen(Configs.screen(this)))
			.bounds(left + buttonWidth + gap, bottom, buttonWidth, 20).build());

		addRenderableWidget(Button.builder(Component.translatable("autologin.button.done"),
				button -> onClose())
			.bounds(left + (buttonWidth + gap) * 2, bottom, buttonWidth, 20).build());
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
