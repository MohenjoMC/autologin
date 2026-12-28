package com.monhenjo.autologin.client.gui;

import com.monhenjo.autologin.client.AutoLoginRuntime;
import com.monhenjo.autologin.client.compat.ClientCompat;
import com.monhenjo.autologin.core.Account;
import com.monhenjo.autologin.core.ServerKey;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Confirmation before deleting a saved login: deleting the wrong row is easy to do by accident
 * and impossible to undo once the vault is rewritten.
 */
public class DeleteLoginScreen extends Screen {
	private static final int WIDTH = 260;

	private final @Nullable Screen parent;
	private final AutoLoginRuntime runtime;
	private final Account account;

	public DeleteLoginScreen(@Nullable Screen parent, AutoLoginRuntime runtime, Account account) {
		super(Component.translatable("autologin.screen.delete"));
		this.parent = parent;
		this.runtime = runtime;
		this.account = account;
	}

	@Override
	protected void init() {
		int left = (this.width - WIDTH) / 2;
		int y = this.height / 2 - 36;

		int titleWidth = this.font.width(this.title);
		addRenderableWidget(new StringWidget((this.width - titleWidth) / 2, y, titleWidth, 12, this.title, this.font));
		y += 24;

		addRenderableWidget(new StringWidget(left, y, WIDTH, 12,
			Component.translatable("autologin.screen.delete.confirm", account.displayName()), this.font));
		y += 16;
		addRenderableWidget(new StringWidget(left, y, WIDTH, 12,
			Component.literal(ServerKey.display(account.serverKey())).withStyle(ChatFormatting.GRAY), this.font));
		y += 24;

		int halfWidth = (WIDTH - 8) / 2;
		addRenderableWidget(Button.builder(Component.translatable("autologin.button.delete"), button -> {
				runtime.removeAccount(account.id());
				onClose();
			})
			.bounds(left, y, halfWidth, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("autologin.button.cancel"), button -> onClose())
			.bounds(left + halfWidth + 8, y, halfWidth, 20).build());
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
