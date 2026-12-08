package com.minepets;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;

public class MinePetsClient implements ClientModInitializer {
	public static final String MOD_ID = "minepets";

	/** aktualnie otwarty ekran (Gui#screen jest prywatne w 26.2) */
	public static net.minecraft.client.gui.screens.Screen cur;

	private static KeyMapping openKey;
	private static KeyMapping toggleKey;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		openKey = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.minepets.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, category));
		toggleKey = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.minepets.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, category));

		// warstwa tylna: zwierzak schowany za paskiem szybkiego dostępu (pasek go przykrywa)
		HudElementRegistry.attachElementBefore(VanillaHudElements.HOTBAR,
			Identifier.fromNamespaceAndPath(MOD_ID, "pet_back"),
			(graphics, deltaTracker) -> {
				Minecraft mc = Minecraft.getInstance();
				PetManager.get().renderHud(graphics, cur instanceof PetScreen, true);
			});

		// warstwa przednia: zwierzak jest rysowany tuż przed czatem, czyli nad paskami i hotbarem
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
			Identifier.fromNamespaceAndPath(MOD_ID, "pet"),
			(graphics, deltaTracker) -> {
				Minecraft mc = Minecraft.getInstance();
				PetManager.get().renderHud(graphics, cur instanceof PetScreen, false);
			});

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (openKey.consumeClick()) {
				if (client.level != null && cur == null) {
					client.gui.setScreen(new PetScreen());
				}
			}
			while (toggleKey.consumeClick()) {
				PetManager.get().toggleVisible();
			}
		});

		net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((c, screen, w, h) -> {
			cur = screen;
			net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.remove(screen).register(sc -> {
				if (cur == sc) cur = null;
			});
		});

		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> PetManager.get().save());
	}
}
