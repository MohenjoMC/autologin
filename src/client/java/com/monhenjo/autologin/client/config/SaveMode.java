package com.monhenjo.autologin.client.config;

import me.shedaniel.clothconfig2.gui.entries.SelectionListEntry;

import java.util.Locale;

/**
 * What happens when a manually typed login or registration succeeds with a password that is not
 * in the vault yet.
 */
public enum SaveMode implements SelectionListEntry.Translatable {
	/** Save the confirmed password immediately. */
	AUTO,
	/** Ask in chat first, with clickable Save and No buttons. */
	ASK,
	/** Never save passwords typed by hand. */
	OFF;

	@Override
	public String getKey() {
		return "text.autoconfig.autologin.option.saveMode." + name().toLowerCase(Locale.ROOT);
	}
}
