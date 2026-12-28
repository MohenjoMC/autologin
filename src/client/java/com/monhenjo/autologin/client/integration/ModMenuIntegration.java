package com.monhenjo.autologin.client.integration;

import com.monhenjo.autologin.client.AutoLoginClient;
import com.monhenjo.autologin.client.config.Configs;
import com.monhenjo.autologin.client.gui.SavedLoginsScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Mod Menu opens the saved logins manager, which has a Settings button to the Cloth screen.
 */
public class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return parent -> AutoLoginClient.runtime() == null
			? Configs.screen(parent)
			: new SavedLoginsScreen(parent, AutoLoginClient.runtime());
	}
}
