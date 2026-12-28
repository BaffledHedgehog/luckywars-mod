package me.skywars2.game.gui.hud;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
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
    private static final FontDescription FONT =
            new FontDescription.Resource(Identifier.parse("skywars2:name_frames"));

    private FrameChat() {}

    static Packet<?> project(ServerPlayer viewer, Packet<?> packet) {
        if (packet instanceof ClientboundSystemChatPacket chat && !chat.overlay()) {
            Component text = compact(chat.content());
            if (text != chat.content()) return new ClientboundSystemChatPacket(text, false);
        } else if (packet instanceof ClientboundPlayerChatPacket chat) {
            var type = layout(viewer, chat.chatType());
            // The chat decoration is separate from signed content and filtering.
            if (type != chat.chatType()) return new ClientboundPlayerChatPacket(chat.globalIndex(),
                    chat.sender(), chat.index(), chat.signature(), chat.body(), chat.unsignedContent(),
                    chat.filterMask(), type);
        } else if (packet instanceof ClientboundDisguisedChatPacket chat) {
            var type = layout(viewer, chat.chatType());
            var message = compact(chat.message());
            if (type != chat.chatType() || message != chat.message())
                return new ClientboundDisguisedChatPacket(message, type);
        }
        return packet;
    }

    private static ChatType.Bound layout(ServerPlayer viewer, ChatType.Bound type) {
        var key = type.chatType().unwrapKey().orElse(null);
        if (key == FRAMED) return type;
        if (key == ChatType.CHAT && framed(type.name())) {
            var header = viewer.registryAccess().lookupOrThrow(Registries.CHAT_TYPE).get(FRAMED);
            if (header.isPresent()) return new ChatType.Bound(header.get(), type.name(), type.targetName());
        }
        var sender = compact(type.name());
        var target = type.targetName().map(FrameChat::compact);
        if (sender == type.name() && target.orElse(null) == type.targetName().orElse(null)) return type;
        return new ChatType.Bound(type.chatType(), sender, target);
    }

    private static boolean framed(Component part) {
        if (FONT.equals(part.getStyle().getFont())) return true;
        if (part.getContents() instanceof TranslatableContents text) {
            for (Object arg : text.getArgs()) if (arg instanceof Component child && framed(child)) return true;
        }
        for (var child : part.getSiblings()) if (framed(child)) return true;
        return false;
    }

    // Keep inline names inside one 9px row. Only recolour actual bitmap glyphs,
    // preserving the negative advances and all inherited text/interaction styles.
    private static Component compact(Component part) {
        if (!framed(part)) return part;
        var copy = part.plainCopy().setStyle(part.getStyle());
        if (part.getContents() instanceof TranslatableContents text) {
            var args = text.getArgs().clone();
            for (int i = 0; i < args.length; i++)
                if (args[i] instanceof Component child) args[i] = compact(child);
            copy = Component.translatableWithFallback(text.getKey(), text.getFallback(), args).setStyle(part.getStyle());
        } else if (FONT.equals(part.getStyle().getFont()) && part.getContents() instanceof PlainTextContents literal
                && literal.text().length() == 1) {
            int glyph = literal.text().charAt(0) - 0xe000;
            int id = glyph & 255;
            if (glyph >= 0 && glyph < 0x300 && id < 35) {
                if ((glyph >> 8) == 1 && part.getStyle().getColor() != null)
                    copy.withColor(0xfd0000 | (part.getStyle().getColor().getValue() & 0xffff));
                else copy.withColor(0xfdfb00 + id + (glyph >= 0x200 ? 35 : 0));
            }
        }
        for (var child : part.getSiblings()) copy.append(compact(child));
        return copy;
    }
}
