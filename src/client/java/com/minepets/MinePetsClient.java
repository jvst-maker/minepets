package com.minepets;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;

public class MinePetsClient implements ClientModInitializer {
	public static final String MOD_ID = "minepets";

	private static KeyMapping openKey;
	private static KeyMapping toggleKey;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		openKey = KeyBindingHelper.registerKeyBinding(
			new KeyMapping("key.minepets.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, category));
		toggleKey = KeyBindingHelper.registerKeyBinding(
			new KeyMapping("key.minepets.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, category));

		// warstwa tylna: zwierzak schowany za paskiem szybkiego dostępu (pasek go przykrywa)
		HudElementRegistry.attachElementBefore(VanillaHudElements.HOTBAR,
			Identifier.fromNamespaceAndPath(MOD_ID, "pet_back"),
			(graphics, deltaTracker) -> {
				Minecraft mc = Minecraft.getInstance();
				PetController.get().renderHud(graphics, mc.screen instanceof PetScreen, true);
			});

		// warstwa przednia: zwierzak jest rysowany tuż przed czatem, czyli nad paskami i hotbarem
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
			Identifier.fromNamespaceAndPath(MOD_ID, "pet"),
			(graphics, deltaTracker) -> {
				Minecraft mc = Minecraft.getInstance();
				PetController.get().renderHud(graphics, mc.screen instanceof PetScreen, false);
			});

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (openKey.consumeClick()) {
				if (client.level != null && client.screen == null) {
					client.setScreen(new PetScreen());
				}
			}
			while (toggleKey.consumeClick()) {
				PetController pet = PetController.get();
				pet.data.visible = !pet.data.visible;
				pet.save();
			}
		});

		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> PetController.get().save());
	}
}
