package mcbot.forge.entity.vision;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.function.Function;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import mcbot.platform.api.entity.vision.domain.VisionContact;
import mcbot.platform.api.entity.vision.domain.VisionSupplement;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.LookOrientation;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.VisionCone;
import mcbot.platform.api.entity.vision.constant.VisionLimits;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionPick;
import mcbot.platform.api.entity.vision.domain.VisionPickKind;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.entities.WorldEntitiesRead;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryParam;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastParam;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Single server-thread query. No live entity or world state escapes. */
final class ForgeVisionSamples {
    // Coprime to 49, 25 and 49*25. Short slices cover multiple bearings and elevations.
    private static final int GRID_STRIDE = 463;

    @InfoParam(ParamTag.GOAL)
    private final VisionQueryParam param;
    @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION})
    private final VecCoords origin;
    @InfoParam(ParamTag.ORIENTATION)
    private final float yaw;
    @InfoParam(ParamTag.ORIENTATION)
    private final float pitch;
    @InfoParam(ParamTag.POSITION)
    private final Vec3 eye;
    private final WorldRaycastRead rays;
    @InfoParam(ParamTag.REFERENCE)
    private final Map<BlockRef, Map<InteractBlockFace, RaycastResult>> blockSamples = new LinkedHashMap<>();

    ForgeVisionSamples(
            @InfoParam(ParamTag.GOAL) VisionQueryParam param,
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) VecCoords origin,
            @InfoParam(ParamTag.ORIENTATION) float yaw,
            @InfoParam(ParamTag.ORIENTATION) float pitch, WorldRaycastRead rays) {
        this.param = param;
        this.origin = origin;
        this.yaw = yaw;
        this.pitch = pitch;
        this.eye = new Vec3(origin.x(), origin.y(), origin.z());
        this.rays = rays;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    <T> VisionQueryResult query(WorldEntitiesRead world, Function<EntityRef, T> resolve,
            Function<T, AABB> bounds, Function<T, Boolean> hostileToObserver) {
        return query(world, resolve, bounds, hostileToObserver, ignored -> true, (entity, detail) -> {});
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    <T> VisionQueryResult query(WorldEntitiesRead world, Function<EntityRef, T> resolve,
            Function<T, AABB> bounds, Function<T, Boolean> hostileToObserver, Predicate<T> living,
            BiConsumer<T, VisionContact> describe) {
        return query(world, resolve, bounds, hostileToObserver, living, describe, ignored -> null);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    <T> VisionQueryResult query(WorldEntitiesRead world, Function<EntityRef, T> resolve,
            Function<T, AABB> bounds, Function<T, Boolean> hostileToObserver, Predicate<T> living,
            BiConsumer<T, VisionContact> describe, Function<T, LookOrientation> look) {
        var supplement = new VisionSupplement();
        var result = new VisionQueryResult(origin, yaw, pitch,
                param.isPickRay() ? Optional.of(pick()) : Optional.empty(),
                param.getMaxHits() == 0 ? List.of()
                        : entities(world, resolve, bounds, hostileToObserver, living, describe, look, supplement),
                blocks());
        result.supplement().setContacts(supplement.getContacts());
        result.supplement().setPartial(supplement.isPartial());
        return result;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    private RaycastResult cast(@InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3 end, boolean pickEntities) {
        return rays.cast(new RaycastParam(param.getObserver().dimensionKey(), origin, exact(end), null,
                param.getMaxRange(), true, pickEntities, false, param.getObserver()));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    private VisionPick pick() {
        RaycastResult hit = cast(endpoint(yaw, pitch), true);
        return switch (hit.kind()) {
            case ENTITY -> new VisionPick(VisionPickKind.ENTITY, Optional.empty(), hit.entity(), Optional.of(hit.hitPos()));
            case BLOCK, FLUID -> new VisionPick(VisionPickKind.BLOCK, hit.block(), Optional.empty(), Optional.of(hit.hitPos()));
            case MISS, UNLOADED -> VisionPick.miss();
        };
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    private <T> List<VisionEntityHit> entities(WorldEntitiesRead world, Function<EntityRef, T> resolve,
            Function<T, AABB> bounds, Function<T, Boolean> hostileToObserver, Predicate<T> living,
            BiConsumer<T, VisionContact> describe, Function<T, LookOrientation> look,
            @InfoParam(ParamTag.EVIDENCE) VisionSupplement supplement) {
        var margin = param.getMargin();
        // Bound pending side samples while walking the original broad phase. No second world scan.
        Comparator<Map.Entry<EntityRef, Vec3>> nearest = Comparator.comparingDouble(
                entry -> eye.distanceToSqr(entry.getValue()));
        var fringe = margin == null ? null : new PriorityQueue<>(nearest.reversed());
        Map<EntityRef, T> confirmed = margin == null ? null : new LinkedHashMap<>();
        var budget = param.getEntityRayBudget();
        if (budget != null && !budget.hasTime()) return List.of();
        // Both half-angles are optional. The broad phase must cover even observers looking behind.
        double r = param.getMaxRange() + 1.0e-6;
        var query = new WorldEntitiesQueryParam(param.getObserver().dimensionKey(),
                exact(eye.subtract(r, r, r)), exact(eye.add(r, r, r)), param.getObserver(), true,
                param.getCandidateLimit() == null ? VisionLimits.MAX_ENTITY_CANDIDATES : param.getCandidateLimit());
        List<VisionEntityHit> hits = new ArrayList<>();
        for (var row : world.query(query).getEntries()) {
            if (budget != null && !budget.hasTime()) break;
            EntityRef ref = row.getEntity();
            if (ref.equals(param.getObserver())) continue;
            T candidate = resolve.apply(ref);
            if (candidate == null) continue;
            AABB box = bounds.apply(candidate);
            if (box == null) continue;
            Vec3 sample = visiblePoint(box);
            if (sample != null) {
                if (confirmed != null) confirmed.put(ref, candidate);
                hits.add(new VisionEntityHit(ref, eye.distanceTo(sample), exact(sample),
                        hostileToObserver.apply(candidate), param.isCheckLineOfSight() ? look.apply(candidate) : null));
            } else if (margin != null && living.test(candidate)) {
                var point = box.getCenter();
                double distance = eye.distanceTo(point);
                if (distance <= param.getMaxRange() && (distance <= margin.getNearRadius()
                        || peripheral(point))) {
                    fringe.add(Map.entry(ref, point));
                    if (fringe.size() > margin.getLimit()) {
                        fringe.remove();
                        supplement.setPartial(true);
                    }
                }
            }
        }
        hits.sort(Comparator.comparingDouble(VisionEntityHit::distance));
        var selected = List.copyOf(hits.subList(0, Math.min(hits.size(), param.getMaxHits())));
        if (margin == null) return selected;
        var contacts = new ArrayList<VisionContact>();
        for (var hit : selected) {
            T entity = confirmed.get(hit.entity());
            if (entity == null) continue;
            var contact = new VisionContact(hit.entity(), exact(bounds.apply(entity).getCenter()), false, false, true);
            describe.accept(entity, contact);
            contacts.add(contact);
        }
        // Never spend a secondary ray before the full centre pass. Prefer the nearest contacts.
        for (var row : fringe.stream().sorted(nearest).toList()) {
            if (budget != null && !budget.trySpare()) {
                supplement.setPartial(true);
                break;
            }
            Vec3 point = row.getValue();
            var kind = cast(point, false).kind();
            if (kind == RaycastHitKind.UNLOADED) {
                supplement.setPartial(true);
                continue;
            }
            boolean blocked = kind != RaycastHitKind.MISS;
            boolean seen = !blocked && peripheral(point);
            if (!seen && eye.distanceTo(point) > margin.getNearRadius()) continue;
            T entity = resolve.apply(row.getKey());
            if (entity == null) continue;
            var contact = new VisionContact(row.getKey(), exact(point), blocked, seen, false);
            describe.accept(entity, contact);
            contacts.add(contact);
        }
        supplement.setContacts(List.copyOf(contacts));
        return selected;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    private boolean peripheral(@InfoParam(ParamTag.POSITION) Vec3 point) {
        return !inView(point) && VisionCone.withinFov(yaw, pitch, eye.x, eye.y, eye.z, point.x, point.y,
                point.z, param.getMargin().getHalfHorizontalFov(), param.getHalfVerticalFov());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private Vec3 visiblePoint(@InfoParam(ParamTag.AREA) AABB box) {
        Vec3 nearest = new Vec3(Math.max(box.minX, Math.min(box.maxX, eye.x)),
                Math.max(box.minY, Math.min(box.maxY, eye.y)),
                Math.max(box.minZ, Math.min(box.maxZ, eye.z)));
        if (eye.distanceTo(nearest) > param.getMaxRange()) return null;
        if (visible(nearest)) return nearest;
        Vec3 center = box.getCenter();
        if (visible(center)) return center;
        for (int i = 0; i < 8; i++) {
            Vec3 corner = new Vec3((i & 1) == 0 ? box.minX : box.maxX,
                    (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ);
            Vec3 sample = corner.lerp(center, 0.1);
            if (visible(sample)) return sample;
        }
        return null;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private boolean visible(@InfoParam(ParamTag.POSITION) Vec3 point) {
        if (eye.distanceTo(point) > param.getMaxRange() || !inView(point)) return false;
        if (!param.isCheckLineOfSight()) return true;
        var budget = param.getEntityRayBudget();
        return (budget == null || budget.tryAcquire()) && cast(point, false).kind() == RaycastHitKind.MISS;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    private boolean inView(@InfoParam(ParamTag.POSITION) Vec3 point) {
        return VisionCone.withinFov(yaw, pitch, eye.x, eye.y, eye.z, point.x, point.y, point.z,
                param.getHalfHorizontalFov(), param.getHalfVerticalFov());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    private List<VisionBlockHit> blocks() {
        BlockRef target = param.getBlockTarget();
        int limit = param.getMaxBlockHits() == null ? 0 : param.getMaxBlockHits();
        if (target == null && limit == 0) return List.of();
        if (target != null) {
            sampleTarget(target);
            limit = 1;
        } else {
            scan();
        }
        return blockSamples.entrySet().stream().map(entry -> {
            Map<InteractBlockFace, VecCoords> faces = new EnumMap<>(InteractBlockFace.class);
            entry.getValue().forEach((face, ray) -> faces.put(face, ray.hitPos()));
            var nearest = entry.getValue().values().stream().min(Comparator.comparingDouble(RaycastResult::distance))
                    .orElseThrow();
            return new VisionBlockHit(entry.getKey(), nearest.distance(), Map.copyOf(faces), nearest.hasBlockEntity());
        }).sorted(Comparator.comparingDouble(VisionBlockHit::getDistance)).limit(limit).toList();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private void scan() {
        double horizontal = param.getHalfHorizontalFov() == null ? 180 : param.getHalfHorizontalFov();
        double vertical = param.getHalfVerticalFov() == null ? 180 : param.getHalfVerticalFov();
        double low = Math.max(-90, pitch - vertical);
        double high = Math.min(90, pitch + vertical);
        int columns = horizontal == 0 ? 0 : VisionLimits.HORIZONTAL_STEPS;
        int rows = low == high ? 0 : VisionLimits.VERTICAL_STEPS;
        int size = (columns + 1) * (rows + 1);
        var slice = param.getBlockRaySlice();
        int slot = slice == null ? 0 : slice.getNextOffset();
        int stride = slice == null ? 1 : GRID_STRIDE;
        // Slot zero covers the crosshair even when the pitch range is asymmetric.
        for (; slot <= size; slot++) {
            double bearing = yaw, elevation = pitch;
            if (slot != 0) {
                int index = (slot - 1) * stride % size;
                int x = index % (columns + 1), y = index / (columns + 1);
                if (columns > 0) bearing = yaw - horizontal + 2 * horizontal * x / columns;
                if (rows > 0) elevation = low + (high - low) * y / rows;
                if (bearing == yaw && elevation == pitch) continue;
            }
            if (slice != null && !slice.tryAcquire()) break;
            sample(endpoint(bearing, elevation));
        }
        if (slice != null) slice.finish(slot, slot > size);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    private Vec3 endpoint(@InfoParam(ParamTag.DIRECTION) double bearing, double elevation) {
        double y = Math.toRadians(bearing);
        double p = Math.toRadians(elevation);
        double range = param.getMaxRange();
        double horizontal = Math.cos(p) * range;
        return eye.add(-Math.sin(y) * horizontal, -Math.sin(p) * range, Math.cos(y) * horizontal);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private void sampleTarget(@InfoParam({ParamTag.TARGET, ParamTag.REFERENCE}) BlockRef target) {
        var cell = target.block();
        // Aim just inside the face. The native outline decides which face is actually visible.
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                double u = 0.1 + i * 0.4;
                double v = 0.1 + j * 0.4;
                for (int side = 0; side < 2; side++) {
                    double edge = side == 0 ? 0.001 : 0.999;
                    probe(new Vec3(cell.x() + edge, cell.y() + u, cell.z() + v));
                    probe(new Vec3(cell.x() + u, cell.y() + edge, cell.z() + v));
                    probe(new Vec3(cell.x() + u, cell.y() + v, cell.z() + edge));
                }
            }
        }
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    private void probe(@InfoParam(ParamTag.POSITION) Vec3 point) {
        if (!inView(point)) return;
        double distance = eye.distanceTo(point);
        if (distance > param.getMaxRange() + Math.sqrt(3)) return;
        sample(distance > param.getMaxRange() ? eye.lerp(point, param.getMaxRange() / distance) : point);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private void sample(@InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3 end) {
        RaycastResult ray = cast(end, false);
        if (ray.kind() != RaycastHitKind.BLOCK || ray.face().isEmpty()) return;
        BlockRef block = ray.block().orElseThrow();
        if (param.getBlockTarget() != null && !block.equals(param.getBlockTarget())) return;
        blockSamples.computeIfAbsent(block, key -> new EnumMap<>(InteractBlockFace.class))
                .merge(ray.face().get(), ray, (a, b) -> a.distance() <= b.distance() ? a : b);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    private static VecCoords exact(@InfoParam(ParamTag.POSITION) Vec3 point) {
        return new VecCoords(point.x, point.y, point.z);
    }
}
