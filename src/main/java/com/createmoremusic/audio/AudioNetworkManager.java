package com.createmoremusic.audio;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.block.LinkedSpeakerBlock;
import com.createmoremusic.network.PlaybackStatePayload;
import com.createmoremusic.network.StopPlaybackPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Server-side unified audio network mirroring Create's RedstoneLinkNetworkHandler,
 * backed by SavedData on the overworld so channels persist across restarts and
 * seamlessly track static world blocks, Create contraptions, and Aeronautics ships.
 */
public class AudioNetworkManager extends SavedData {

    private static final String DATA_NAME = "create_more_music_audio_network";
    private static final int REMOVAL_GRACE_TICKS = 5;

    public static final class ActivePlaybackSession {
        public final UUID jukeboxId;
        public AudioNodeRef jukeboxRef;
        public AudioChannelKey channel;
        public UUID trackId;
        public long serverStartEpochMs;
        public int durationSeconds;
        public float volume;
        public boolean loopSingle;

        public ActivePlaybackSession(
                UUID jukeboxId,
                AudioNodeRef jukeboxRef,
                AudioChannelKey channel,
                UUID trackId,
                long serverStartEpochMs,
                int durationSeconds,
                float volume,
                boolean loopSingle
        ) {
            this.jukeboxId = jukeboxId;
            this.jukeboxRef = jukeboxRef;
            this.channel = channel;
            this.trackId = trackId;
            this.serverStartEpochMs = serverStartEpochMs;
            this.durationSeconds = durationSeconds;
            this.volume = volume;
            this.loopSingle = loopSingle;
        }

        public long elapsedMs(long nowMs) {
            long elapsed = Math.max(0L, nowMs - serverStartEpochMs);
            if (durationSeconds > 0 && loopSingle) {
                elapsed = elapsed % (durationSeconds * 1000L);
            }
            return elapsed;
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("JukeboxId", jukeboxId);
            tag.put("Ref", jukeboxRef.save());
            tag.put("Channel", channel.save());
            tag.putUUID("TrackId", trackId);
            tag.putLong("StartEpochMs", serverStartEpochMs);
            tag.putInt("DurationSeconds", durationSeconds);
            tag.putFloat("Volume", volume);
            tag.putBoolean("LoopSingle", loopSingle);
            return tag;
        }

        static ActivePlaybackSession load(CompoundTag tag) {
            return new ActivePlaybackSession(
                    tag.getUUID("JukeboxId"),
                    AudioNodeRef.load(tag.getCompound("Ref")),
                    AudioChannelKey.load(tag.getCompound("Channel")),
                    tag.getUUID("TrackId"),
                    tag.getLong("StartEpochMs"),
                    tag.getInt("DurationSeconds"),
                    tag.getFloat("Volume"),
                    tag.getBoolean("LoopSingle")
            );
        }
    }

    private final Map<AudioChannelKey, Set<AudioNodeRef>> speakersByChannel = new HashMap<>();
    private final Map<AudioNodeRef, AudioChannelKey> speakerChannels = new HashMap<>();
    private final Map<AudioNodeRef, ActivePlaybackSession> activeSessions = new HashMap<>();
    private final Map<UUID, AudioNodeRef> sessionByJukeboxId = new HashMap<>();
    private final Map<UUID, Integer> pendingRemovalTicks = new HashMap<>();

    public static AudioNetworkManager get(ServerLevel level) {
        return get(level.getServer());
    }

    public static AudioNetworkManager get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                new Factory<>(AudioNetworkManager::new, AudioNetworkManager::load),
                DATA_NAME
        );
    }

    public AudioNetworkManager() {
    }

    private static AudioNetworkManager load(CompoundTag tag, HolderLookup.Provider registries) {
        AudioNetworkManager manager = new AudioNetworkManager();
        ListTag speakerList = tag.getList("Speakers", Tag.TAG_COMPOUND);
        for (int i = 0; i < speakerList.size(); i++) {
            CompoundTag entry = speakerList.getCompound(i);
            AudioNodeRef ref = AudioNodeRef.load(entry.getCompound("Ref"));
            AudioChannelKey channel = AudioChannelKey.load(entry.getCompound("Channel"));
            manager.speakerChannels.put(ref, channel);
            manager.speakersByChannel.computeIfAbsent(channel, k -> new HashSet<>()).add(ref);
        }
        ListTag sessionList = tag.getList("Sessions", Tag.TAG_COMPOUND);
        for (int i = 0; i < sessionList.size(); i++) {
            ActivePlaybackSession session = ActivePlaybackSession.load(sessionList.getCompound(i));
            manager.activeSessions.put(session.jukeboxRef, session);
            manager.sessionByJukeboxId.put(session.jukeboxId, session.jukeboxRef);
        }
        return manager;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag speakerList = new ListTag();
        for (Map.Entry<AudioNodeRef, AudioChannelKey> e : speakerChannels.entrySet()) {
            CompoundTag entry = new CompoundTag();
            entry.put("Ref", e.getKey().save());
            entry.put("Channel", e.getValue().save());
            speakerList.add(entry);
        }
        tag.put("Speakers", speakerList);

        ListTag sessionList = new ListTag();
        for (ActivePlaybackSession session : activeSessions.values()) {
            sessionList.add(session.save());
        }
        tag.put("Sessions", sessionList);
        return tag;
    }

    public void registerSpeaker(ServerLevel level, AudioNodeRef ref, AudioChannelKey channel) {
        AudioChannelKey previous = speakerChannels.put(ref, channel);
        if (previous != null && !previous.equals(channel)) {
            removeSpeakerFromChannelMap(ref, previous);
            rebroadcastChannel(level.getServer(), previous);
        }
        speakersByChannel.computeIfAbsent(channel, k -> new HashSet<>()).add(ref);
        setDirty();
        updateStaticSpeakerBlockStates(level.getServer(), channel);
        if (previous != null && !previous.equals(channel)) {
            updateStaticSpeakerBlockStates(level.getServer(), previous);
        }
        rebroadcastChannel(level.getServer(), channel);
    }

    public void unregisterSpeaker(ServerLevel level, AudioNodeRef ref) {
        AudioChannelKey previous = speakerChannels.remove(ref);
        if (previous == null) {
            return;
        }
        removeSpeakerFromChannelMap(ref, previous);
        setDirty();
        updateStaticSpeakerBlockStates(level.getServer(), previous);
        rebroadcastChannel(level.getServer(), previous);
    }

    public void migrateSpeaker(ServerLevel level, AudioNodeRef oldRef, AudioNodeRef newRef, AudioChannelKey channel) {
        AudioChannelKey oldChannel = speakerChannels.remove(oldRef);
        if (oldChannel != null) {
            removeSpeakerFromChannelMap(oldRef, oldChannel);
        }
        AudioChannelKey effectiveChannel = channel != null ? channel : (oldChannel != null ? oldChannel : AudioChannelKey.EMPTY);
        speakerChannels.put(newRef, effectiveChannel);
        speakersByChannel.computeIfAbsent(effectiveChannel, k -> new HashSet<>()).add(newRef);
        setDirty();
        if (oldChannel != null && !oldChannel.equals(effectiveChannel)) {
            updateStaticSpeakerBlockStates(level.getServer(), oldChannel);
            rebroadcastChannel(level.getServer(), oldChannel);
        }
        updateStaticSpeakerBlockStates(level.getServer(), effectiveChannel);
        rebroadcastChannel(level.getServer(), effectiveChannel);
    }

    private void removeSpeakerFromChannelMap(AudioNodeRef ref, AudioChannelKey channel) {
        Set<AudioNodeRef> set = speakersByChannel.get(channel);
        if (set != null) {
            set.remove(ref);
            if (set.isEmpty()) {
                speakersByChannel.remove(channel);
            }
        }
    }

    public List<AudioNodeRef> getSpeakersForChannel(AudioChannelKey channel) {
        if (channel == null) {
            return List.of();
        }
        Set<AudioNodeRef> set = speakersByChannel.get(channel);
        if (set == null || set.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(set);
    }

    public int countSpeakersForChannel(AudioChannelKey channel) {
        Set<AudioNodeRef> set = speakersByChannel.get(channel);
        return set == null ? 0 : set.size();
    }

    public boolean isChannelActive(AudioChannelKey channel) {
        for (ActivePlaybackSession s : activeSessions.values()) {
            if (s.channel.equals(channel)) {
                return true;
            }
        }
        return false;
    }

    public void startOrUpdatePlayback(
            ServerLevel level,
            UUID jukeboxId,
            AudioNodeRef jukeboxRef,
            AudioChannelKey channel,
            UUID trackId,
            long serverStartEpochMs,
            int durationSeconds,
            float volume,
            boolean loopSingle
    ) {
        pendingRemovalTicks.remove(jukeboxId);
        AudioNodeRef oldRef = sessionByJukeboxId.get(jukeboxId);
        AudioChannelKey oldChannel = null;
        if (oldRef != null && !oldRef.equals(jukeboxRef)) {
            ActivePlaybackSession removed = activeSessions.remove(oldRef);
            if (removed != null) {
                oldChannel = removed.channel;
            }
            sendStopToDimension(level.getServer(), oldRef);
        }

        ActivePlaybackSession existing = activeSessions.get(jukeboxRef);
        if (existing != null) {
            oldChannel = existing.channel;
        }

        ActivePlaybackSession session = new ActivePlaybackSession(
                jukeboxId, jukeboxRef, channel, trackId, serverStartEpochMs, durationSeconds, volume, loopSingle
        );
        activeSessions.put(jukeboxRef, session);
        sessionByJukeboxId.put(jukeboxId, jukeboxRef);
        setDirty();

        if (oldChannel != null && !oldChannel.equals(channel)) {
            updateStaticSpeakerBlockStates(level.getServer(), oldChannel);
        }
        updateStaticSpeakerBlockStates(level.getServer(), channel);
        broadcastSession(level.getServer(), session);
    }

    public void updateJukeboxChannel(ServerLevel level, UUID jukeboxId, AudioNodeRef jukeboxRef, AudioChannelKey newChannel) {
        ActivePlaybackSession session = activeSessions.get(jukeboxRef);
        if (session == null) {
            AudioNodeRef mapped = sessionByJukeboxId.get(jukeboxId);
            if (mapped != null) {
                session = activeSessions.get(mapped);
            }
        }
        if (session == null || session.channel.equals(newChannel)) {
            return;
        }
        AudioChannelKey oldChannel = session.channel;
        session.channel = newChannel;
        setDirty();
        updateStaticSpeakerBlockStates(level.getServer(), oldChannel);
        updateStaticSpeakerBlockStates(level.getServer(), newChannel);
        broadcastSession(level.getServer(), session);
    }

    public void updateJukeboxVolumeAndLoop(ServerLevel level, AudioNodeRef jukeboxRef, float volume, boolean loopSingle) {
        ActivePlaybackSession session = activeSessions.get(jukeboxRef);
        if (session == null) {
            return;
        }
        session.volume = volume;
        session.loopSingle = loopSingle;
        setDirty();
        broadcastSession(level.getServer(), session);
    }

    public void stopPlayback(ServerLevel level, UUID jukeboxId, AudioNodeRef jukeboxRef) {
        pendingRemovalTicks.remove(jukeboxId);
        AudioNodeRef tracked = sessionByJukeboxId.remove(jukeboxId);
        ActivePlaybackSession removed = activeSessions.remove(jukeboxRef);
        if (tracked != null && !tracked.equals(jukeboxRef)) {
            ActivePlaybackSession other = activeSessions.remove(tracked);
            if (removed == null) {
                removed = other;
            }
            sendStopToDimension(level.getServer(), tracked);
        }
        if (removed != null) {
            setDirty();
            updateStaticSpeakerBlockStates(level.getServer(), removed.channel);
        }
        sendStopToDimension(level.getServer(), jukeboxRef);
    }

    public void scheduleStopPlayback(ServerLevel level, UUID jukeboxId, AudioNodeRef jukeboxRef) {
        if (jukeboxId == null) {
            return;
        }
        if (activeSessions.containsKey(jukeboxRef) || sessionByJukeboxId.containsKey(jukeboxId)) {
            pendingRemovalTicks.put(jukeboxId, REMOVAL_GRACE_TICKS);
        }
    }

    public void migrateJukebox(ServerLevel level, UUID jukeboxId, AudioNodeRef oldRef, AudioNodeRef newRef, AudioChannelKey channel) {
        pendingRemovalTicks.remove(jukeboxId);
        ActivePlaybackSession session = null;
        if (oldRef != null) {
            session = activeSessions.remove(oldRef);
        }
        if (session == null) {
            AudioNodeRef tracked = sessionByJukeboxId.get(jukeboxId);
            if (tracked != null) {
                session = activeSessions.remove(tracked);
                oldRef = tracked;
            }
        }
        if (session == null) {
            return;
        }
        if (oldRef != null && !oldRef.equals(newRef)) {
            sendStopToDimension(level.getServer(), oldRef);
        }
        AudioChannelKey oldChannel = session.channel;
        session.jukeboxRef = newRef;
        if (channel != null && !channel.equals(session.channel)) {
            session.channel = channel;
        }
        activeSessions.put(newRef, session);
        sessionByJukeboxId.put(jukeboxId, newRef);
        setDirty();
        if (!oldChannel.equals(session.channel)) {
            updateStaticSpeakerBlockStates(level.getServer(), oldChannel);
            updateStaticSpeakerBlockStates(level.getServer(), session.channel);
        }
        broadcastSession(level.getServer(), session);
    }

    public ActivePlaybackSession getSession(AudioNodeRef ref) {
        return activeSessions.get(ref);
    }

    public ActivePlaybackSession getSessionByJukeboxId(UUID jukeboxId) {
        AudioNodeRef ref = sessionByJukeboxId.get(jukeboxId);
        return ref == null ? null : activeSessions.get(ref);
    }

    public void tick(MinecraftServer server) {
        if (pendingRemovalTicks.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, Integer>> it = pendingRemovalTicks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> e = it.next();
            int remaining = e.getValue() - 1;
            if (remaining <= 0) {
                UUID jukeboxId = e.getKey();
                it.remove();
                AudioNodeRef ref = sessionByJukeboxId.remove(jukeboxId);
                if (ref != null) {
                    ActivePlaybackSession removed = activeSessions.remove(ref);
                    if (removed != null) {
                        setDirty();
                        updateStaticSpeakerBlockStates(server, removed.channel);
                    }
                    sendStopToDimension(server, ref);
                }
            } else {
                e.setValue(remaining);
            }
        }
    }

    public void syncAllToPlayer(ServerPlayer player) {
        long now = System.currentTimeMillis();
        for (ActivePlaybackSession session : activeSessions.values()) {
            if (session.jukeboxRef.dimension().equals(player.level().dimension())) {
                PacketDistributor.sendToPlayer(player, toPayload(session, now));
            }
        }
    }

    private void rebroadcastChannel(MinecraftServer server, AudioChannelKey channel) {
        long now = System.currentTimeMillis();
        for (ActivePlaybackSession session : activeSessions.values()) {
            if (session.channel.equals(channel)) {
                broadcastSession(server, session, now);
            }
        }
    }

    private void broadcastSession(MinecraftServer server, ActivePlaybackSession session) {
        broadcastSession(server, session, System.currentTimeMillis());
    }

    private void broadcastSession(MinecraftServer server, ActivePlaybackSession session, long nowMs) {
        ServerLevel dim = server.getLevel(session.jukeboxRef.dimension());
        if (dim == null) {
            return;
        }
        PlaybackStatePayload payload = toPayload(session, nowMs);
        PacketDistributor.sendToPlayersInDimension(dim, payload);
    }

    private PlaybackStatePayload toPayload(ActivePlaybackSession session, long nowMs) {
        List<AudioNodeRef> linked = new ArrayList<>();
        Set<AudioNodeRef> set = speakersByChannel.get(session.channel);
        if (set != null) {
            for (AudioNodeRef ref : set) {
                if (ref.dimension().equals(session.jukeboxRef.dimension())) {
                    linked.add(ref);
                }
            }
        }
        return new PlaybackStatePayload(
                session.jukeboxRef,
                session.trackId,
                session.serverStartEpochMs,
                session.elapsedMs(nowMs),
                session.durationSeconds,
                session.volume,
                session.loopSingle,
                linked
        );
    }

    private void sendStopToDimension(MinecraftServer server, AudioNodeRef ref) {
        ServerLevel dim = server.getLevel(ref.dimension());
        if (dim == null) {
            return;
        }
        PacketDistributor.sendToPlayersInDimension(dim, new StopPlaybackPayload(ref));
    }

    private void updateStaticSpeakerBlockStates(MinecraftServer server, AudioChannelKey channel) {
        boolean active = isChannelActive(channel);
        Set<AudioNodeRef> speakers = speakersByChannel.getOrDefault(channel, Collections.emptySet());
        for (AudioNodeRef ref : speakers) {
            if (ref.isOnContraption()) {
                continue;
            }
            ServerLevel level = server.getLevel(ref.dimension());
            if (level == null || !level.isLoaded(ref.localPos())) {
                continue;
            }
            BlockPos pos = ref.localPos();
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof LinkedSpeakerBlock && state.getValue(LinkedSpeakerBlock.ACTIVE) != active) {
                level.setBlock(pos, state.setValue(LinkedSpeakerBlock.ACTIVE, active), 3);
            }
        }
    }
}
