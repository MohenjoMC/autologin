package com.monhenjo.autologin.client.mixin;

import com.monhenjo.autologin.client.AutoLoginClient;
import com.monhenjo.autologin.client.compat.ClientCompat;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Refreshes saved-label suggestions when the server sends its command tree.
 *
 * <p>26.4 moved {@code handleCommands} from {@code ClientPacketListener} up to
 * {@code ClientCommonPacketListenerImpl}. On older versions the method is not declared here, so
 * the injector is optional and stays dormant; {@link ClientPacketListenerMixin} covers those
 * versions with its own optional hook.
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public class ClientCommonPacketListenerMixin {
	@Inject(method = "handleCommands", at = @At("TAIL"), require = 0)
	private void autologin$onCommands(ClientboundCommandsPacket packet, CallbackInfo ci) {
		AutoLoginClient.onCommands(ClientCompat.commands(this));
	}
}
