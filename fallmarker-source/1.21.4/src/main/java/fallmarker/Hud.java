package fallmarker;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffects;

public class Hud implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            int res = 0;
            if (mc.player != null) {
                var effect = mc.player.getEffect(MobEffects.DAMAGE_RESISTANCE);
                if (effect != null) res = effect.getAmplifier() + 1;
            }
            Fall.tick(mc, res, true);
        });
        HudRenderCallback.EVENT.register((g, delta) -> {
            var mc = Minecraft.getInstance();
            if (!mc.options.hideGui)
                Fall.hearts(mc, g.guiWidth(), g.guiHeight(), g::fill);
        });
    }
}
