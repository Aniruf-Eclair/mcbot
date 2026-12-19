package mcbot.forge.world.chunk;

import java.util.HashSet;
import java.util.Set;
import mcbot.platform.api.world.chunk.domain.ChunkRef;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.level.TickingTracker;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.border.WorldBorder;

/** Forge ticket tables and ticking graph without loading chunks or starting a world. */
public final class TicketTable extends DistanceManager {
    public final WorldBorder border = new WorldBorder();
    public final Set<ChunkRef> loaded = new HashSet<>();
    public int lastRegionRadius = -1;

    public TicketTable() { super(Runnable::run, Runnable::run); }

    public ForgeWorldChunkAccess access(String dimension) {
        return new ForgeWorldChunkAccess(dimension, border, this, loaded::contains);
    }

    @Override public <T> void addRegionTicket(TicketType<T> type, ChunkPos pos, int radius, T key) {
        lastRegionRadius = radius;
        super.addRegionTicket(type, pos, radius, key);
    }

    public void flushTicking() throws ReflectiveOperationException {
        var ticks = DistanceManager.class.getDeclaredMethod("tickingTracker");
        ticks.setAccessible(true);
        ((TickingTracker) ticks.invoke(this)).runAllUpdates();
    }

    @Override protected boolean isChunkToRemove(long pos) { return false; }
    @Override protected ChunkHolder getChunk(long pos) { return null; }
    @Override protected ChunkHolder updateChunkScheduling(long pos, int level, ChunkHolder holder, int oldLevel) {
        throw new AssertionError("Unexpected chunk load");
    }
}
