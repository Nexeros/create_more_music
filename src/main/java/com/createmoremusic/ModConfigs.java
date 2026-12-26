package com.createmoremusic;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.apache.commons.lang3.tuple.Pair;

public final class ModConfigs {

    public static final Server SERVER;
    public static final ModConfigSpec SERVER_SPEC;

    public static final Client CLIENT;
    public static final ModConfigSpec CLIENT_SPEC;

    static {
        Pair<Server, ModConfigSpec> serverPair = new ModConfigSpec.Builder().configure(Server::new);
        SERVER = serverPair.getLeft();
        SERVER_SPEC = serverPair.getRight();

        Pair<Client, ModConfigSpec> clientPair = new ModConfigSpec.Builder().configure(Client::new);
        CLIENT = clientPair.getLeft();
        CLIENT_SPEC = clientPair.getRight();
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

    public static final class Client {
        public final ModConfigSpec.ConfigValue<String> ffmpegPath;

        Client(ModConfigSpec.Builder builder) {
            builder.push("audio");
            ffmpegPath = builder
                    .comment("Optional explicit path to ffmpeg executable (e.g. C:\\ffmpeg\\bin\\ffmpeg.exe).",
                            "Leave empty to auto-detect on PATH, WinGet/Scoop/Chocolatey, common install folders, Windows Registry PATH, or <game_dir>/ffmpeg.exe.")
                    .define("ffmpegPath", "");
            builder.pop();
        }
    }
}
