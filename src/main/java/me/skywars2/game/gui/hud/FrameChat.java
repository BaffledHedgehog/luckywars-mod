package me.skywars2.game.gui.hud;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;

/** Project only chat. The same display name also appears in TAB, titles and hover events. */
final class FrameChat {
    private static final ResourceKey<ChatType> FRAMED =
            ResourceKey.create(Registries.CHAT_TYPE, Identifier.parse("skywars2:framed"));

    private FrameChat() {}

    static Packet<?> project(ServerPlayer viewer, Packet<?> packet) {
        if (packet instanceof ClientboundSystemChatPacket chat && !chat.overlay()) {
            Component text = pad(chat.content());
            if (text != chat.content()) return new ClientboundSystemChatPacket(text, false);
        } else if (packet instanceof ClientboundPlayerChatPacket chat) {
            var type = layout(viewer, chat.chatType());
            // The chat decoration is separate from signed content and filtering.
            if (type != chat.chatType()) return new ClientboundPlayerChatPacket(chat.globalIndex(),
                    chat.sender(), chat.index(), chat.signature(), chat.body(), chat.unsignedContent(),
                    chat.filterMask(), type);
        } else if (packet instanceof ClientboundDisguisedChatPacket chat) {
            var type = layout(viewer, chat.chatType());
            var message = pad(chat.message());
            if (type != chat.chatType() || message != chat.message())
                return new ClientboundDisguisedChatPacket(message, type);
        }
        return packet;
    }

    private static ChatType.Bound layout(ServerPlayer viewer, ChatType.Bound type) {
        var key = type.chatType().unwrapKey().orElse(null);
        if (key == FRAMED) return type;
        if (key == ChatType.CHAT && !FrameBounds.measure(type.name()).equals(FrameBounds.PLAIN)) {
            var header = viewer.registryAccess().lookupOrThrow(Registries.CHAT_TYPE).get(FRAMED);
            if (header.isPresent()) return new ChatType.Bound(header.get(), type.name(), type.targetName());
        }
        return type;
    }

    // Keep translations and their arguments intact. The client's language and
    // chat width determine soft wrapping, so reserve space outside the sentence.
    private static Component pad(Component message) {
        var ink = FrameBounds.measure(message);
        int above = Math.ceilDiv(-ink.top(), 9);
        int below = Math.ceilDiv(ink.bottom() - 9, 9);
        if (above == 0 && below == 0) return message;
        var result = Component.empty();
        // The two advances cancel, leaving a nonempty invisible line even
        // when a renderer drops the final newline of a message.
        var blank = NameFrames.gap(1).append(NameFrames.gap(-1));
        for (int i = 0; i < above; i++) result.append(blank).append("\n");
        result.append(message);
        for (int i = 0; i < below; i++) result.append("\n").append(blank);
        return result;
    }
}
