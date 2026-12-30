package me.skywars2.game.match.checkpoints;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import me.skywars2.game.GameController;
import me.skywars2.game.match.rooms.RoomHost;
import me.skywars2.game.world.maps.MapLighting;
import me.skywars2.game.world.maps.MapManager.BlockSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * One sparse history per changed cell in a shared world. Only the last effect of
 * each uncommitted match matters. Removing an older layer must not alter a newer
 * writer's block, nor can that newer writer later resurrect the retired layer.
 * All activity runs on the server thread.
 */
public final class SharedTerrainJournal {
    /** RoomHost owns this registry, including during a partial shutdown. */
    public static final class Registry {
        private final Map<GameController, SharedTerrainJournal> active = new IdentityHashMap<>();
        private boolean restoring;
    }
    private final Registry registry;
    private final GameController game;
    private final Token token = new Token();
    private final Map<ServerLevel, Changes> worlds = new IdentityHashMap<>();

    // A surviving layer in another room must never retain a closed journal or controller.
    private static final class Token { boolean committed; }
    private static final class Changes {
        final LongOpenHashSet chunks = new LongOpenHashSet();
        final Long2ObjectLinkedOpenHashMap<History> cells = new Long2ObjectLinkedOpenHashMap<>();
    }

    private static final class Layer {
        final Token owner;
        final BlockSnapshot value;
        Layer previous;
        Layer(Token owner, BlockSnapshot value, Layer previous) {
            this.owner = owner;
            this.value = value;
            this.previous = previous;
        }
    }

    private static final class History {
        Layer top;

        /** Discard superseded entries, retaining a committed value as the new floor. */
        void unlink(Token owner) {
            Layer above = null;
            for (Layer it = top; it != null; it = it.previous) {
                if (it.owner == null || it.owner.committed) {
                    it.previous = null;
                    return;
                }
                if (it.owner == owner) {
                    if (above == null) top = it.previous;
                    else above.previous = it.previous;
                    return;
                }
                above = it;
            }
        }
    }

    private SharedTerrainJournal(GameController game) {
        this.game = game;
        registry = RoomHost.terrainJournals();
    }

    static SharedTerrainJournal start(GameController game) {
        var journal = new SharedTerrainJournal(game);
        var previous = journal.registry.active.put(game, journal);
        if (previous != null) previous.release();
        return journal;
    }

    void release() {
        token.committed = true;
        worlds.clear();
        registry.active.remove(game, this);
    }

    private static BlockSnapshot snapshot(LevelChunk chunk, BlockPos pos, BlockState state) {
        var tag = state.hasBlockEntity() ? chunk.getBlockEntityNbtForSaving(pos, chunk.getLevel().registryAccess()) : null;
        return new BlockSnapshot(state, tag == null ? null : tag.copy());
    }

    /** Called only for shared worlds. The old container may be destroyed by the native write. */
    public static BlockSnapshot before(LevelChunk chunk, BlockPos pos, BlockState replacement) {
        var registry = RoomHost.terrainJournals();
        if (registry == null || !(chunk.getLevel() instanceof ServerLevel level)
                || !level.getServer().isSameThread() || registry.restoring
                || registry.active.isEmpty() || !RoomHost.sharedLevel(level)) return null;
        var old = chunk.getBlockState(pos);
        if (old == replacement) return null;
        if (!registry.active.containsKey(RoomHost.current(null)) && history(registry, level, pos.asLong()) == null) return null;
        return snapshot(chunk, pos, old);
    }

    private static History history(Registry registry, ServerLevel level, long key) {
        for (var journal : registry.active.values()) {
            var changes = journal.worlds.get(level);
            if (changes == null) continue;
            var history = changes.cells.get(key);
            if (history != null) return history;
        }
        return null;
    }

    public static void after(LevelChunk chunk, BlockPos pos, BlockSnapshot old) {
        var level = (ServerLevel) chunk.getLevel();
        long key = pos.asLong();
        var registry = RoomHost.terrainJournals();
        var owner = registry.active.get(RoomHost.current(null));
        var history = history(registry, level, key);
        if (owner == null) {
            // A natural change or a write by a game without a checkpoint is final.
            if (history != null) history.top = null;
            return;
        }
        if (history == null) history = new History();
        if (history.top == null || !history.top.value.equals(old)) {
            // The container or its data changed independently of the block state.
            // Never replace that intervening edit with an older inventory.
            history.top = new Layer(null, old, null);
        } else history.unlink(owner.token);
        history.top = new Layer(owner.token, snapshot(chunk, pos, chunk.getBlockState(pos)), history.top);
        var changes = owner.worlds.computeIfAbsent(level, ignored -> new Changes());
        changes.cells.put(key, history);
        changes.chunks.add(chunk.getPos().pack());
    }

    boolean ensureResident() {
        boolean ready = true;
        for (var entry : worlds.entrySet()) {
            var level = entry.getKey();
            var chunks = entry.getValue().chunks.iterator();
            while (chunks.hasNext()) {
                var pos = ChunkPos.unpack(chunks.nextLong());
                game.maps().prepareChunk(level, pos);
                if (level.getChunkSource().getChunkNow(pos.x(), pos.z()) == null) ready = false;
            }
        }
        return ready;
    }

    Replay replay() { return new Replay(); }

    final class Replay {
        private final Iterator<Map.Entry<ServerLevel, Changes>> levels = worlds.entrySet().iterator();
        private Iterator<Long2ObjectMap.Entry<History>> cells = Collections.emptyIterator();
        private ServerLevel level;
        private boolean done;

        boolean hasNext() {
            if (done) return false;
            while (!cells.hasNext()) {
                if (!levels.hasNext()) {
                    done = true;
                    worlds.clear();
                    return false;
                }
                var entry = levels.next();
                level = entry.getKey();
                cells = entry.getValue().cells.long2ObjectEntrySet().fastIterator();
            }
            return true;
        }

        boolean next(Map<ServerLevel, MapLighting.Update> lighting) {
            var entry = cells.next();
            var history = entry.getValue();
            var head = history.top;
            if (head == null) return false;
            if (head.owner != token) {
                history.unlink(token);
                return false;
            }
            var pos = BlockPos.of(entry.getLongKey());
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) throw new IllegalStateException("Missing shared checkpoint chunk at " + pos);
            var current = chunk.getBlockState(pos);
            if (!head.value.equals(snapshot(chunk, pos, current))) {
                history.top = null;
                return false;
            }
            var previous = head.previous.value;
            history.top = head.previous;
            if (previous.equals(head.value)) return false;
            lighting.computeIfAbsent(level, MapLighting.Update::new).changed(pos);
            registry.restoring = true;
            try {
                game.maps().restoreSnapshot(level, pos, new BlockSnapshot(previous.state(),
                        previous.entity() == null ? null : previous.entity().copy()),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS
                                | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS | Block.UPDATE_SKIP_ON_PLACE);
                if (previous.entity() != null) level.sendBlockUpdated(pos, current, previous.state(), Block.UPDATE_CLIENTS);
            } finally {
                registry.restoring = false;
            }
            return true;
        }
    }
}
