package mcbot.platform.api.entity.entitySet;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.entitySet.constant.EntitySetTrackingDefaults;
import mcbot.platform.api.entity.entitySet.domain.EntitySetPartitionResult;
import mcbot.platform.api.entity.entitySet.domain.EntitySetTrackingParam;
import mcbot.platform.api.entity.spatial.entitySet.SpatialEntitySets;
import mcbot.platform.api.entity.spatial.entitySet.domain.SpatialEntitySetParam;
import org.junit.Test;

import static org.junit.Assert.*;

/** Ground-truth clustering via {@link EntitySetBootstrap} / {@link SpatialEntitySets}; exports JSON for matplotlib. */
public class EntitySetClusterVizExportTest {

    private static EntitySetPartitionResult partition(List<EntitySnapshot> snapshots) {
        return SpatialEntitySets.partition(new SpatialEntitySetParam(snapshots, 0.0));
    }

    @Test
    public void denseTriplePiles_clustersThreeSeparatedGroups() throws IOException {
        var snapshots = new ArrayList<EntitySnapshot>();
        snapshots.addAll(SyntheticEntitySnapshots.pile(10, 64, 10, 9, 2.0));
        snapshots.addAll(SyntheticEntitySnapshots.pile(60, 64, 10, 9, 2.0));
        snapshots.addAll(SyntheticEntitySnapshots.pile(10, 64, 60, 9, 2.0));

        var result = partition(snapshots);
        assertEquals(27, result.getMemberCount());
        assertTrue("expected multiple clusters for three piles", result.getSets().size() >= 3);
        assertTrue("dense piles should not explode into one set per entity", result.getSets().size() <= 12);

        EntitySetClusterVizJson.writeScenario("dense-triple-piles", snapshots, result);
    }

    @Test
    public void megaPile_collapsesToFewSets() throws IOException {
        var snapshots = SyntheticEntitySnapshots.pile(0, 64, 0, 36, 4.5);
        var result = partition(snapshots);
        assertEquals(36, result.getMemberCount());
        assertTrue("mega pile should merge aggressively", result.getSets().size() <= 8);
        assertTrue(result.getSets().size() < snapshots.size());

        EntitySetClusterVizJson.writeScenario("mega-pile", snapshots, result);
    }

    @Test
    public void sparseChain_yieldsManySingletonOrSmallSets() throws IOException {
        var snapshots = SyntheticEntitySnapshots.lineAlongX(64, 0, 0, 6.0, 8);
        var result = partition(snapshots);
        assertEquals(8, result.getMemberCount());
        assertTrue("chain with 6-block spacing should split", result.getSets().size() >= 4);

        EntitySetClusterVizJson.writeScenario("sparse-chain", snapshots, result);
    }

    @Test
    public void trackerSmoke_stableIndicesOverTicks() throws IOException {
        UUID[] ids = new UUID[9];
        for (int i = 0; i < ids.length; i++) ids[i] = UUID.randomUUID();

        double[][] bases = {
            {0, 64, 0}, {1.2, 64, 0.3}, {-0.5, 64, 0.8},
            {40, 64, 0}, {41, 64, 0.2}, {39.5, 64, -0.4},
            {0, 64, 40}, {0.3, 64, 41}, {-0.2, 64, 39.5}
        };

        var tracker = new EntitySetTracker();
        EntitySetTrackingParam config = EntitySetTrackingDefaults.trackingParam();
        var frames = new ArrayList<EntitySetClusterVizJson.TickFrame>();

        for (int tick = 0; tick < 8; tick++) {
            var snapshots = trackerFrame(ids, bases, tick);
            EntitySetPartitionResult result = tracker.update(config, snapshots);
            frames.add(new EntitySetClusterVizJson.TickFrame(tick, snapshots, result));
        }
        EntitySetClusterVizJson.writeTrackerScenario("tracker-smoke", frames);

        EntitySetPartitionResult first = frames.get(0).result();
        EntitySetPartitionResult last = frames.get(frames.size() - 1).result();
        assertTrue("three spatial groups at t=0", first.getSets().size() >= 3);
        assertTrue("tracks should persist after small motion", last.getSets().size() >= 2);
        assertEquals(9, last.getMemberCount());
    }

    private static List<EntitySnapshot> trackerFrame(UUID[] ids, double[][] bases, int tick) {
        var snap = new ArrayList<EntitySnapshot>();
        for (int i = 0; i < ids.length; i++) {
            double[] base = bases[i];
            int m = i % 3;
            double jitter = tick * 0.12;
            snap.add(SyntheticEntitySnapshots.at(
                    ids[i],
                    base[0] + jitter * (m - 1),
                    base[1],
                    base[2] + jitter * 0.25 * m,
                    VecCoords.of(0.02, 0, 0.01)));
        }
        return snap;
    }
}