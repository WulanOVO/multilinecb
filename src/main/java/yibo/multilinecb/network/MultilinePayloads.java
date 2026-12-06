package yibo.multilinecb.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Payloads that keep the editor cache in sync between an integrated client and a dedicated server. */
public final class MultilinePayloads {
    private MultilinePayloads() {
    }

    private static final int MAX_CONTENT_LENGTH = 200000;

    /** Client to server: stores or clears the contents of one generated function. */
    public record SavePayload(String kind, String targetId, String content, boolean passthrough)
        implements CustomPacketPayload {
        public static final Identifier ID = Identifier.fromNamespaceAndPath("multilinecb", "save");
        public static final Type<SavePayload> TYPE = new Type<>(ID);
        public static final StreamCodec<RegistryFriendlyByteBuf, SavePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(32), SavePayload::kind,
            ByteBufCodecs.stringUtf8(128), SavePayload::targetId,
            ByteBufCodecs.stringUtf8(MAX_CONTENT_LENGTH), SavePayload::content,
            ByteBufCodecs.BOOL, SavePayload::passthrough,
            SavePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: checks one generated function against the client's cached hash. */
    public record RequestPayload(String kind, String targetId, long hash) implements CustomPacketPayload {
        public static final Identifier ID = Identifier.fromNamespaceAndPath("multilinecb", "request");
        public static final Type<RequestPayload> TYPE = new Type<>(ID);
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(32), RequestPayload::kind,
            ByteBufCodecs.stringUtf8(128), RequestPayload::targetId,
            ByteBufCodecs.VAR_LONG, RequestPayload::hash,
            RequestPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server to client: the cached content and output mode already match. */
    public record HashMatchPayload(String kind, String targetId) implements CustomPacketPayload {
        public static final Identifier ID = Identifier.fromNamespaceAndPath("multilinecb", "hash_match");
        public static final Type<HashMatchPayload> TYPE = new Type<>(ID);
        public static final StreamCodec<RegistryFriendlyByteBuf, HashMatchPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(32), HashMatchPayload::kind,
            ByteBufCodecs.stringUtf8(128), HashMatchPayload::targetId,
            HashMatchPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server to client: returns function contents, or an empty string when the function is gone. */
    public record ContentPayload(String kind, String targetId, String content, boolean passthrough)
        implements CustomPacketPayload {
        public static final Identifier ID = Identifier.fromNamespaceAndPath("multilinecb", "content");
        public static final Type<ContentPayload> TYPE = new Type<>(ID);
        public static final StreamCodec<RegistryFriendlyByteBuf, ContentPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(32), ContentPayload::kind,
            ByteBufCodecs.stringUtf8(128), ContentPayload::targetId,
            ByteBufCodecs.stringUtf8(MAX_CONTENT_LENGTH), ContentPayload::content,
            ByteBufCodecs.BOOL, ContentPayload::passthrough,
            ContentPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
