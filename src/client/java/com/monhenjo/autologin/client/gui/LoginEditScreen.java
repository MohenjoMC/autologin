package com.monhenjo.autologin.client.gui;

import com.monhenjo.autologin.client.AutoLoginRuntime;
import com.monhenjo.autologin.client.compat.ClientCompat;
import com.monhenjo.autologin.core.Account;
import com.monhenjo.autologin.core.LoginVerbs;
import com.monhenjo.autologin.core.ServerKey;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Add a login, or edit an existing one (label, server, password).
 *
 * <p>When editing, the password field starts empty and leaving it empty keeps the saved password.
 * The field is masked as it is typed, so the value is never on screen for someone walking past.
 */
public class LoginEditScreen extends Screen {
	private static final int FIELD_WIDTH = 240;
	private static final int GAP = 26;

	private final @Nullable Screen parent;
	private final AutoLoginRuntime runtime;
	private final @Nullable Account existing;

	private EditBox labelBox;
	private EditBox passwordBox;
	private EditBox serverBox;
	private StringWidget status;

	public LoginEditScreen(@Nullable Screen parent, AutoLoginRuntime runtime, @Nullable Account existing) {
		super(Component.translatable(existing == null ? "autologin.screen.add" : "autologin.screen.edit"));
		this.parent = parent;
		this.runtime = runtime;
		this.existing = existing;
	}

	@Override
	protected void init() {
		int left = (this.width - FIELD_WIDTH) / 2;
		int y = Math.max(14, this.height / 2 - 104);

		int titleWidth = this.font.width(this.title);
		addRenderableWidget(new StringWidget((this.width - titleWidth) / 2, y, titleWidth, 12, this.title, this.font));
		y += GAP;

		addRenderableWidget(new StringWidget(left, y, FIELD_WIDTH, 12,
			Component.translatable("autologin.field.label"), this.font));
		y += 12;
		labelBox = new EditBox(this.font, left, y, FIELD_WIDTH, 20,
			Component.translatable("autologin.field.label"));
		labelBox.setMaxLength(64);
		labelBox.setHint(Component.translatable("autologin.field.label.hint"));
		if (existing != null) {
			labelBox.setValue(existing.label());
		}
		addRenderableWidget(labelBox);
		y += GAP;

		addRenderableWidget(new StringWidget(left, y, FIELD_WIDTH, 12,
			Component.translatable("autologin.field.password"), this.font));
		y += 12;
		passwordBox = new EditBox(this.font, left, y, FIELD_WIDTH, 20,
			Component.translatable("autologin.field.password"));
		passwordBox.setMaxLength(128);
		passwordBox.addFormatter((text, cursor) ->
			FormattedCharSequence.forward("*".repeat(text.length()), Style.EMPTY));
		passwordBox.setHint(Component.translatable(existing == null
			? "autologin.field.password.hint"
			: "autologin.field.password.keep"));
		addRenderableWidget(passwordBox);
		y += GAP;

		addRenderableWidget(new StringWidget(left, y, FIELD_WIDTH, 12,
			Component.translatable("autologin.field.server"), this.font));
		y += 12;
		serverBox = new EditBox(this.font, left, y, FIELD_WIDTH, 20,
			Component.translatable("autologin.field.server"));
		serverBox.setMaxLength(128);
		serverBox.setHint(Component.translatable("autologin.field.server.hint"));
		String defaultServer = existing == null ? runtime.serverKey() : existing.serverKey();
		serverBox.setValue(defaultServer == null ? "" : defaultServer);
		addRenderableWidget(serverBox);
		y += GAP;

		status = new StringWidget(left, y, FIELD_WIDTH, 12, Component.empty(), this.font);
		addRenderableWidget(status);
		y += 14;

		int halfWidth = (FIELD_WIDTH - 8) / 2;
		addRenderableWidget(Button.builder(Component.translatable("autologin.button.save"), button -> save())
			.bounds(left, y, halfWidth, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("autologin.button.cancel"), button -> onClose())
			.bounds(left + halfWidth + 8, y, halfWidth, 20).build());

		setInitialFocus(labelBox);
	}

	private void save() {
		String label = labelBox.getValue() == null ? "" : labelBox.getValue().trim();
		if (label.isEmpty()) {
			showError(Component.translatable("autologin.error.label"));
			return;
		}

		String password = passwordBox.getValue() == null ? "" : passwordBox.getValue();
		if (existing != null && password.isEmpty()) {
			password = existing.password();
		}

		if (!LoginVerbs.isValidPassword(password)) {
			showError(Component.translatable("autologin.error.password"));
			return;
		}

		String server = serverBox.getValue() == null ? "" : serverBox.getValue().trim();
		if (server.isEmpty() && existing == null) {
			server = runtime.serverKey();
		}
		server = ServerKey.normalize(server);

		Optional<Account> collision = runtime.store().findByLabel(label)
			.filter(other -> existing == null || !other.id().equals(existing.id()));
		if (collision.isPresent()) {
			showError(Component.translatable("autologin.error.duplicate"));
			return;
		}

		try {
			if (existing == null) {
				runtime.addAccount(label, password, server);
			} else {
				runtime.updateAccount(existing.withDetails(label, password, server));
			}
		} catch (IllegalArgumentException e) {
			showError(Component.literal(e.getMessage() == null ? "" : e.getMessage()));
			return;
		}

		onClose();
	}

	private void showError(Component message) {
		status.setMessage(message.copy().withStyle(ChatFormatting.RED));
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
