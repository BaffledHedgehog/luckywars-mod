package me.skywars2.media.client;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Leave pack ordering to Server Pack Unlocker when the standalone mod is installed. */
public final class ServerPackMixinPlugin implements IMixinConfigPlugin {
    private boolean enabled;

    @Override public void onLoad(String mixinPackage) {
        enabled = !FabricLoader.getInstance().isModLoaded("spu");
        org.slf4j.LoggerFactory.getLogger("skywars2-media").info("Server pack ordering: {}",
                enabled ? "built-in" : "delegated to spu");
    }

    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return enabled;
    }

    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String name, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String name, IMixinInfo info) {}
}
