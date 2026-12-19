package mcbot.aniruf.perception.events;

import static mcbot.common.information.enums.ParamTag.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import mcbot.aniruf.perception.events.domain.RecentEventsResult.Block;
import mcbot.aniruf.perception.events.domain.RecentEventsResult.Opening;
import mcbot.aniruf.perception.events.domain.RecentEventsResult.Structure;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.platform.api.server.perception.domain.PerceptionFact.BlockChange;

/** Only observed cells, only face adjacency. No assumption that a recorded gap is still open. */
final class LocalChanges {
    private LocalChanges() {}

    @InfoMethod({MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    static Opening opening(@InfoParam(EVIDENCE) BlockChange fact) {
        if (!fact.isSelf() || fact.isPlaced() || fact.getSurroundingAir() == null) return null;
        var air = new HashSet<>(fact.getSurroundingAir());
        var cut = fact.getPosition();
        var adjacent = neighbors(cut);
        Coords first = null;
        for (var p : adjacent) {
            if (air.contains(p)) {
                first = p;
                break;
            }
        }
        if (first == null) return null;
        // Remove the pre-break component. Any remaining neighbor was isolated within this shell.
        var queue = new ArrayDeque<Coords>();
        queue.add(first);
        air.remove(first);
        while (!queue.isEmpty()) {
            for (var p : neighbors(queue.removeFirst())) if (air.remove(p)) queue.addLast(p);
        }
        for (var p : adjacent) {
            if (air.contains(p)) return new Opening(cut, first, p, fact.getPose().getTick());
        }
        return null;
    }

    @InfoMethod({MethodTag.STRUCTURE, MethodTag.MEMORY})
    static List<Structure> structures(@InfoParam(EVIDENCE) Iterable<Block> newestFirst) {
        var cells = new LinkedHashMap<Coords, Block>();
        for (var change : newestFirst) cells.putIfAbsent(change.getPosition(), change);
        cells.values().removeIf(block -> !block.isPlaced());
        var results = new ArrayList<Structure>();
        var queue = new ArrayDeque<Coords>();
        while (!cells.isEmpty()) {
            var seed = cells.keySet().iterator().next();
            long latest = cells.remove(seed).getTick();
            int count = 0;
            int x = seed.x(), y = seed.y(), z = seed.z(), maxX = x, maxY = y, maxZ = z;
            queue.add(seed);
            while (!queue.isEmpty()) {
                var p = queue.removeFirst();
                count++;
                x = Math.min(x, p.x());
                y = Math.min(y, p.y());
                z = Math.min(z, p.z());
                maxX = Math.max(maxX, p.x());
                maxY = Math.max(maxY, p.y());
                maxZ = Math.max(maxZ, p.z());
                for (var neighbor : neighbors(p)) {
                    if (cells.remove(neighbor) != null) queue.addLast(neighbor);
                }
            }
            if (count > 1) results.add(new Structure(new Coords(x, y, z), new Coords(maxX, maxY, maxZ), count, latest));
        }
        return results;
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.STATE})
    private static Coords[] neighbors(@InfoParam(POSITION) Coords p) {
        int x = p.x(), y = p.y(), z = p.z();
        return new Coords[]{new Coords(x - 1, y, z), new Coords(x + 1, y, z),
                new Coords(x, y - 1, z), new Coords(x, y + 1, z),
                new Coords(x, y, z - 1), new Coords(x, y, z + 1)};
    }
}
