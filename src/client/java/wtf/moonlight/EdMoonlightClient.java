package wtf.moonlight;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.spongepowered.asm.mixin.MixinEnvironment;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.hook.Hooks;

/** Fabric client entrypoint. Game hooks are mixins (wtf.moonlight.mixin) that post to {@link Hooks}. */
public final class EdMoonlightClient implements ClientModInitializer {
	public static final String MOD_ID = "edmoonlight";

	@Override
	public void onInitializeClient() {
		if (Boolean.getBoolean("edmoonlight.mixinAudit")) {
	 // Applies every pending mixin now (fails on any missing target), then quits: ./gradlew runClient -Paudit
			MixinEnvironment.getCurrentEnvironment().audit();
			System.out.println("[EdMoonlight] mixin audit passed");
			System.exit(0);
		}
		// 1.8 Minecraft.runTick start: Fabric's tick event instead of a mixin
		ClientTickEvents.START_CLIENT_TICK.register(mc -> {
			Hooks.call(new TickEvent());
			wtf.moonlight.component.ServerHoldComponent.tick();
			wtf.moonlight.component.ReconfigWatchdog.tick();
		});
		// Accessories (headwear / wings / pet) on player renderers; state extraction is mixin.visual.AvatarRendererMixin
		net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof net.minecraft.client.renderer.entity.player.AvatarRenderer<?> avatar) {
				helper.register(new wtf.moonlight.accessory.AccessoryLayer(avatar));
			}
		});
		// Starts wtf.moonlight.Client when it is part of the build (installs the event bus and hook handler)
		wtf.moonlight.protocol.heypixel.HeyPixelNetworking.install();
		Hooks.bootClient();
		// Coordinator smoke test, only with -Dedmoonlight.gametest=... (./gradlew runClient -Pgametest=killaura,scaffold,gui)
		wtf.moonlight.core.test.GameTest.installIfRequested();
	}
}
