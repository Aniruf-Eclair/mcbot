package mcbot.aniruf.navigation.terrain;

import static mcbot.aniruf.navigation.constant.NavigationLimits.*;

import mcbot.aniruf.query.QueryFrame;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.world.terrain.TerrainRevision;
import mcbot.platform.api.world.terrain.domain.TerrainQueryParam;
import mcbot.platform.api.world.terrain.domain.WorldBounds;

/** Idle order: immediate footprint, forward corridor, its surroundings, then the remaining square. */
final class TerrainSweep {
    private static final int RADIUS = MAX_RADIUS + 1;
    private static final int SIDE = RADIUS * 2 + 1;
    @InfoParam(ParamTag.ORIGIN)
    private final Coords center;
    @InfoParam(ParamTag.POSITION)
    private final int top;
    @InfoParam(ParamTag.DIRECTION)
    private final int direction;
    @InfoParam(ParamTag.AREA)
    private final WorldBounds world;
    private final int[] order;
    @InfoParam(ParamTag.REFERENCE)
    private final TerrainRevision[] visited = new TerrainRevision[SIDE * SIDE];
    private int cursor;

    TerrainSweep(@InfoParam(ParamTag.ORIGIN) Coords center, @InfoParam(ParamTag.POSITION) int top,
            @InfoParam(ParamTag.DIRECTION) int direction, @InfoParam(ParamTag.AREA) WorldBounds world,
            @InfoParam(ParamTag.SUBJECT) Box3d body) {
        this.center = center;
        this.top = top;
        this.direction = direction;
        this.world = world;
        var min = new Coords(center.x() - RADIUS, center.y(), center.z() - RADIUS);
        double angle = direction * Math.PI / 4;
        var start = new Vec3d(center.x() + .5, center.y(), center.z() + .5);
        var end = new Vec3d(start.x() + MAX_RADIUS * Math.round(Math.sin(angle)), start.y(),
                start.z() + MAX_RADIUS * Math.round(Math.cos(angle)));
        order = new ColumnOrder(min, SIDE, body, start, end).indices;
        int first = 0;
        for (int i = 0; i < order.length; i++) {
            int index = order[i];
            if (Math.abs(index % SIDE - RADIUS) <= 1 && Math.abs(index / SIDE - RADIUS) <= 1) {
                order[i] = order[first];
                order[first++] = index;
            }
        }
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    static int direction(@InfoParam(ParamTag.SUBJECT) EntitySnapshot self) {
        var v = self.kinematics().velocity();
        double angle = v.x() != 0 || v.z() != 0 ? Math.atan2(v.x(), v.z())
                : self.view().map(view -> Math.toRadians(-view.yaw())).orElse(0.);
        return Math.floorMod((int) Math.round(angle * 4 / Math.PI), 8);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    boolean matches(@InfoParam(ParamTag.ORIGIN) Coords center, @InfoParam(ParamTag.POSITION) int top,
            @InfoParam(ParamTag.DIRECTION) int direction, @InfoParam(ParamTag.AREA) WorldBounds world) {
        return this.center.equals(center) && this.top == top && this.direction == direction && this.world.equals(world);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    void advance(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame, TerrainCache cache) {
        // Stationary: only inspect a bounded slice of tokens. Volatile and missing columns
        // are not trusted by a request, but also do not trigger endless speculative rereads.
        for (int i = 0; i < CACHED_COLUMNS_PER_SLICE; i++) {
            frame.checkTime();
            int index = order[cursor];
            if (visited[index] == null || !visited[index].current()) {
                int x = center.x() + index % SIDE - RADIUS;
                int z = center.z() + index / SIDE - RADIUS;
                var min = new Coords(x, center.y() - PREFETCH_VERTICAL_RADIUS - 2, z);
                var range = new TerrainQueryParam(frame.self().dimensionKey(), min, new Coords(x, top, z));
                visited[index] = cache.observe(frame, range, true).getRevision();
            }
            cursor = (cursor + 1) % order.length;
        }
    }
}
