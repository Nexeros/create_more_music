package com.createmoremusic;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.apache.commons.lang3.tuple.Pair;

public final class ModConfigs {

    public static final Server SERVER;
    public static final ModConfigSpec SERVER_SPEC;

    static {
        Pair<Server, ModConfigSpec> pair = new ModConfigSpec.Builder().configure(Server::new);
        SERVER = pair.getLeft();
        SERVER_SPEC = pair.getRight();
    }

    private ModConfigs() {
    }

    public static final class Server {
        public final ModConfigSpec.IntValue maxTrackSizeMb;
        public final ModConfigSpec.IntValue maxHearingDistance;

        Server(ModConfigSpec.Builder builder) {
            builder.push("audio");
            maxTrackSizeMb = builder
                    .comment("Maximum allowed .ogg track upload size in megabytes.")
                    .defineInRange("maxTrackSizeMb", 15, 1, 100);
            maxHearingDistance = builder
                    .comment("Maximum distance in blocks at which linked speakers can be heard.")
                    .defineInRange("maxHearingDistance", 64, 16, 256);
            builder.pop();
        }

        public int maxTrackSizeBytes() {
            return maxTrackSizeMb.get() * 1024 * 1024;
        }
    }
}
