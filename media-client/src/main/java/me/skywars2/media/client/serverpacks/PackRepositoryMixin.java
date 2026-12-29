package me.skywars2.media.client.serverpacks;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.PackSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PackRepository.class)
abstract class PackRepositoryMixin {
    @Inject(method = "rebuildSelected", at = @At("RETURN"), cancellable = true)
    private void skywars2$placeNewServerPacks(Collection<String> selectedIds,
                                             CallbackInfoReturnable<List<Pack>> result) {
        // Repository order runs from low to high priority. Keep vanilla's relative order
        // within a server stack and respect the user's explicit order on subsequent reloads.
        var newlyAdded = new ArrayList<Pack>();
        for (var pack : result.getReturnValue()) {
            if (pack.getPackSource() == PackSource.SERVER && !selectedIds.contains(pack.getId()))
                newlyAdded.add(pack);
        }
        if (newlyAdded.isEmpty()) return;
        var ordered = new ArrayList<>(result.getReturnValue());
        ordered.removeAll(newlyAdded);
        int index = 0;
        for (int i = 0; i < ordered.size(); i++) {
            var pack = ordered.get(i);
            if (pack.getPackSource() == PackSource.SERVER
                    || (pack.isFixedPosition() && pack.getDefaultPosition() == Pack.Position.BOTTOM))
                index = i + 1;
        }
        ordered.addAll(index, newlyAdded);
        result.setReturnValue(List.copyOf(ordered));
    }
}
