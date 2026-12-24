package llmarks.net;

import io.netty.buffer.ByteBuf;
import llmarks.bridge.MarksBridge;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

// The Marks screens link: one JSON string each way. A new screen needs no new payload.
// Both payloads are required, so a client without this llfixes can't join a server that has it (and the other way round).
public final class MarksNet {
    // Changes only for a breaking protocol change. NeoForge refuses a client with a different one at login.
    public static final String NETWORK_VERSION = "1";
    // The "proto" field in every message. The server can refuse clients below its ui.minProto.
    public static final int PROTO = 1;
    // Server to client: up to 1 M characters (the default string codec stops at 32,767).
    public static final int MAX_S2C_CHARS = 1048576;
    // Client to server: the wire allows 32,767 so a long message is dropped and logged by the bridge, not a disconnect.
    public static final int MAX_C2S_WIRE = 32767;
    public static final int MAX_C2S_JSON = 4096;

    public static volatile String modVersion = "unknown";

    private MarksNet() {}

    public record S2C(String json) implements CustomPacketPayload {
        public static final Type<S2C> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("llfixes", "marks_s2c"));
        public static final StreamCodec<ByteBuf, S2C> CODEC = ByteBufCodecs.stringUtf8(MAX_S2C_CHARS).map(S2C::new, S2C::json);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record C2S(String json) implements CustomPacketPayload {
        public static final Type<C2S> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("llfixes", "marks_c2s"));
        public static final StreamCodec<ByteBuf, C2S> CODEC = ByteBufCodecs.stringUtf8(MAX_C2S_WIRE).map(C2S::new, C2S::json);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar(NETWORK_VERSION);
        // The client class is only named inside the lambda body, so a dedicated server never loads it.
        r.playToClient(S2C.TYPE, S2C.CODEC, (payload, context) -> {
            if (FMLEnvironment.dist.isClient()) llmarks.client.ClientEntry.onS2C(payload.json());
        });
        r.playToServer(C2S.TYPE, C2S.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer sp) MarksBridge.onC2S(sp, payload.json());
        });
    }
}
