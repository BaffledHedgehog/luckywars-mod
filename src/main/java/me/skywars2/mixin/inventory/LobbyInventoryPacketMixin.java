package me.skywars2.mixin.inventory;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import eu.pb4.sgui.api.SguiUtils;
import me.skywars2.SkyWars2;
import me.skywars2.game.players.inventory.ContainerClickSync;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPlaceRecipePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import me.skywars2.game.GameController;

/** Блокирует изменения инвентаря после переноса обработки пакета на серверный поток. */
@Mixin(value = ServerGamePacketListenerImpl.class, priority = 1100)
public abstract class LobbyInventoryPacketMixin {
    @Shadow public ServerPlayer player;
    @Unique private static final String skywars2$THREAD_CHECK =
            "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";

    /** Dispatch before every SGui callback as well as vanilla inventory mutations. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    @Inject(method = {
            "handleContainerClick", "handleContainerClose", "handleContainerButtonClick",
            "handleSetCreativeModeSlot", "handlePlaceRecipe", "handleSetCarriedItem",
            "handlePickItemFromBlock", "handlePickItemFromEntity", "handleRenameItem",
            "handleSelectTrade", "handleSetBeaconPacket", "handleContainerSlotStateChanged",
            "handleBundleItemSelectedPacket", "handleEditBook", "handleSignUpdate"
    }, at = @At("HEAD"), cancellable = true)
    private void skywars2$lockStunnedMutation(@Coerce Packet<?> packet, CallbackInfo ci) {
        // Some text packets normally dispatch only after filtering. Always read stun state on the server thread.
        PacketUtils.ensureRunningOnSameThread((Packet) packet, (ServerGamePacketListenerImpl) (Object) this, player.level());
        if (skywars2$rejectStunnedMutation(ci))
            player.connection.send(new ClientboundSetHeldSlotPacket(player.getInventory().getSelectedSlot()));
    }

    /** Recheck asynchronous text commits: stun may have started while text was being filtered. */
    @Inject(method = {"updateSignText", "updateBookContents", "signBook"}, at = @At("HEAD"), cancellable = true)
    private void skywars2$lockStunnedTextCommit(CallbackInfo ci) {
        skywars2$rejectStunnedMutation(ci);
    }

    @Inject(method = "handleContainerClick", at = @At(value = "INVOKE", target = skywars2$THREAD_CHECK, shift = At.Shift.AFTER), cancellable = true)
    private void skywars2$lockContainer(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        // SGui handles its own buttons and already locks the attached player inventory.
        if (SguiUtils.getCurrentGui(player) == null) skywars2$rejectMutation(ci);
    }

    @Inject(method = "handlePlayerAction", at = @At(value = "INVOKE", target = skywars2$THREAD_CHECK, shift = At.Shift.AFTER), cancellable = true)
    private void skywars2$lockDropAndSwap(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        var game = SkyWars2.game();
        if (game != null && game.items().actionsBlocked(player)) {
            switch (packet.getAction()) {
                case RELEASE_USE_ITEM -> {
                    player.stopUsingItem();
                    ci.cancel();
                    return;
                }
                case START_DESTROY_BLOCK, CHANGE_DESTROY_DIRECTION, ABORT_DESTROY_BLOCK, STOP_DESTROY_BLOCK -> {
                    player.connection.ackBlockChangesUpTo(packet.getSequence());
                    if (player.isWithinBlockInteractionRange(packet.getPos(), 1.0) && player.level().hasChunkAt(packet.getPos()))
                        player.connection.send(new ClientboundBlockUpdatePacket(player.level(), packet.getPos()));
                    ci.cancel();
                    return;
                }
                case STAB -> {
                    ci.cancel();
                    return;
                }
                default -> { }
            }
        }
        switch (packet.getAction()) {
            case DROP_ITEM, DROP_ALL_ITEMS, SWAP_ITEM_WITH_OFFHAND -> skywars2$rejectMutation(ci);
            default -> { }
        }
    }

    @Inject(method = "handleSetCreativeModeSlot", at = @At(value = "INVOKE", target = skywars2$THREAD_CHECK, shift = At.Shift.AFTER), cancellable = true)
    private void skywars2$lockCreative(ServerboundSetCreativeModeSlotPacket packet, CallbackInfo ci) {
        skywars2$rejectMutation(ci);
        if(ci.isCancelled()||!player.isCreative())return;
        int index=packet.slotNum();
        var incoming=packet.itemStack();
        // Vanilla silently ignores oversized creative edits. The client already drew
        // the proposed stack, and the unchanged server slot won't trigger a diff.
        if(index<0||index>=player.inventoryMenu.slots.size()||incoming.getCount()<=incoming.getMaxStackSize())return;
        var slot=player.inventoryMenu.getSlot(index);
        if(slot.container!=player.getInventory())return;
        player.connection.send(player.getInventory().createInventoryUpdatePacket(slot.getContainerSlot()));
        ci.cancel();
    }

    @Inject(method = "handlePlaceRecipe", at = @At(value = "INVOKE", target = skywars2$THREAD_CHECK, shift = At.Shift.AFTER), cancellable = true)
    private void skywars2$lockCrafting(ServerboundPlaceRecipePacket packet, CallbackInfo ci) {
        skywars2$rejectMutation(ci);
    }

    /** Invoked only after vanilla has performed both successful hand mutations. */
    @Inject(method = "handlePlayerAction", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;stopUsingItem()V", shift = At.Shift.AFTER))
    private void skywars2$arcanumHandSwap(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        var game=SkyWars2.game();
        if(game!=null && packet.getAction()==ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND)
            game.items().voidArcanumHandsSwapped(player);
    }

    /** Run the same native equipment pass after the slot mutation has actually committed. */
    @Inject(method = "handleContainerClick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;resumeRemoteUpdates()V"))
    private void skywars2$commitClickedEquipment(CallbackInfo ci) {
        skywars2$refreshEquipment();
    }

    @WrapOperation(method = "handleContainerClick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;broadcastChanges()V"))
    private void skywars2$publishClickedInventory(AbstractContainerMenu menu, Operation<Void> original,
            ServerboundContainerClickPacket packet) {
        ((ContainerClickSync)menu).skywars2$publishClick(player, packet, () -> original.call(menu));
    }

    @Inject(method = "handleSetCreativeModeSlot", at = @At("RETURN"))
    private void skywars2$commitCreativeEquipment(CallbackInfo ci) {
        skywars2$refreshEquipment();
    }

    @Unique
    private void skywars2$refreshEquipment(){
        var game=SkyWars2.game();
        if(game!=null&&game.server().isSameThread()&&!game.balanceLegacy()&&!me.skywars2.game.match.checkpoints.MatchPlayerCheckpoint.restoring(player))
            ((ArmorReserveMixin.Equipment)player).skywars2$refreshArmorReserveEquipment();
    }

    @Unique
    private boolean skywars2$rejectStunnedMutation(CallbackInfo ci) {
        var game = SkyWars2.game();
        if (game == null || !game.items().shooters().stunned(player) && !game.items().timeStop().frozen(player)) return false;
        // Never apply lobby inventory replacement to an in-match stunned player.
        player.containerMenu.sendAllDataToRemote();
        if (player.containerMenu != player.inventoryMenu) player.inventoryMenu.sendAllDataToRemote();
        ci.cancel();
        return true;
    }

    @Unique
    private void skywars2$rejectMutation(CallbackInfo ci) {
        var game = SkyWars2.game();
        if (skywars2$rejectStunnedMutation(ci)) return;
        if (game != null && game.inventoryLocked(player)) {
            game.enforceLobbyInventory(player);
            player.containerMenu.sendAllDataToRemote();
            if (player.containerMenu != player.inventoryMenu) player.inventoryMenu.sendAllDataToRemote();
            ci.cancel();
        }
    }
}
