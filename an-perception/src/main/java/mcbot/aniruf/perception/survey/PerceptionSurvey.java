package mcbot.aniruf.perception.survey;

import java.util.Map;
import mcbot.aniruf.perception.block.domain.BlockParam;
import mcbot.aniruf.perception.block.domain.BlockResult;
import mcbot.aniruf.perception.group.GroupWindow;
import mcbot.aniruf.perception.group.domain.GroupParam;
import mcbot.aniruf.perception.survey.domain.ContactView;
import mcbot.aniruf.status.domain.StatusResult;
import mcbot.aniruf.perception.survey.domain.LoadoutView;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.perception.environment.LandscapeQuery;
import mcbot.aniruf.perception.environment.domain.LandscapeSnapshot;
import mcbot.aniruf.perception.events.domain.RecentEventsResult;
import mcbot.platform.api.world.environment.domain.ClimateResult;
import static mcbot.aniruf.perception.survey.SurveyDirectionFilter.direction;
import static mcbot.aniruf.perception.survey.constant.SurveyLimits.*;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.perception.look.domain.LookAtResult;
import mcbot.aniruf.perception.survey.domain.SurroundingsView;
import mcbot.aniruf.perception.survey.domain.RecentView;
import mcbot.aniruf.perception.survey.domain.SpatialView;
import mcbot.platform.api.entity.vision.domain.VisionContact;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.vision.domain.VisionParam;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.aniruf.perception.threat.domain.ThreatParam;
import mcbot.aniruf.perception.threat.domain.ThreatResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.perception.block.domain.BlockView;
import mcbot.aniruf.perception.environment.domain.EnvironmentResult;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.aniruf.perception.exception.PerceptionException;
import mcbot.aniruf.perception.nearby.domain.NearbyEntityView;
import mcbot.aniruf.perception.nearby.domain.NearbyParam;
import mcbot.aniruf.perception.nearby.domain.NearbyResult;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.scene.domain.SceneObservationFrame;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.aniruf.perception.survey.domain.PerceptionParam;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.BlockSectionView;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.BodyView;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.Cell;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.EntityView;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.Issue;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.VisibleBlockView;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.VisibleEntityView;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.aniruf.perception.visible.VisibleQuery;
import mcbot.aniruf.perception.visible.domain.VisibleParam;
import mcbot.aniruf.perception.visible.domain.VisibleResult;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.constant.VisionLimits;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

@RequiredArgsConstructor
@AllArgsConstructor
public final class PerceptionSurvey implements AnirufQuery<PerceptionParam, PerceptionResult> {
    private final PerceptionQueries queries;
    private final SceneReferenceResolver references;
    private final WorldRaycastRead rays;
    @InfoParam(ParamTag.EVIDENCE)
    private LookAtResult lookAt;

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    public static PerceptionParam validate(@InfoParam(ParamTag.GOAL) PerceptionParam param) {
        return validate(param, new ArrayList<>());
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    private static PerceptionParam validate(@InfoParam(ParamTag.GOAL) PerceptionParam param,
            @InfoParam(ParamTag.DIAGNOSTIC) List<Issue> issues) {
        if (param == null) throw new PerceptionException("Missing perception parameters");
        var requested = param.getSections();
        if (requested == null || requested.isEmpty()) {
            issues.add(new Issue("sections", requested == null ? "MISSING" : "EMPTY"));
            requested = DEFAULT_SECTIONS;
        }
        var sections = new LinkedHashSet<>(requested);
        if (sections.size() != requested.size()) issues.add(new Issue("sections", "DUPLICATE"));
        if (sections.contains(PerceptionSection.block)
                && (param.getX() == null || param.getY() == null || param.getZ() == null)) {
            sections.remove(PerceptionSection.block);
            if (sections.isEmpty()) throw new PerceptionException("block section requires x, y, and z");
            issues.add(new Issue("block", "INCOMPLETE_COORDINATES"));
        }
        boolean block = sections.contains(PerceptionSection.block);
        var direction = param.getDirection();
        if (direction != null && !sections.contains(PerceptionSection.visible)) {
            issues.add(new Issue("direction", "IGNORED"));
            direction = null;
        }
        double radius = param.getRadius() == null ? DEFAULT_RADIUS : param.getRadius();
        if (!Double.isFinite(radius) || radius <= 0 || radius > MAX_RADIUS) {
            throw new PerceptionException("radius must be in (0, " + MAX_RADIUS + "]");
        }
        return new PerceptionParam(List.copyOf(sections), radius, direction, block ? param.getX() : null,
                block ? param.getY() : null, block ? param.getZ() : null);
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<PerceptionResult> prepare(@InfoParam(ParamTag.GOAL) PerceptionParam param) {
        var issues = new ArrayList<Issue>();
        var validated = validate(param, issues);
        return new Cursor(validated, List.copyOf(issues));
    }

    private final class Cursor implements QuerySampler<PerceptionResult> {
        @InfoParam(ParamTag.GOAL)
        private final PerceptionParam param;
        @InfoParam(ParamTag.DIAGNOSTIC)
        private final List<Issue> issues;
        @InfoParam(ParamTag.CATEGORY)
        private final Set<PerceptionSection> sections;
        @InfoParam(ParamTag.RANGE)
        private final double radius;
        @InfoParam(ParamTag.RESULT)
        private EnvironmentResult surroundings;
        @InfoParam(ParamTag.RESULT)
        private NearbyResult around;
        @InfoParam(ParamTag.EVIDENCE)
        private SpatialView senses;
        @InfoParam(ParamTag.RESULT)
        private VisibleResult sight;
        @InfoParam(ParamTag.THREAT)
        private ThreatResult risks;
        @InfoParam(ParamTag.TREND)
        private Map<EntityRef, Boolean> approach;
        @InfoParam(ParamTag.EVIDENCE)
        private SurveyLandmarks.Read landmarks;
        @InfoParam(ParamTag.EVIDENCE)
        private BlockResult inspected;
        private final GroupWindow window;
        @InfoParam(ParamTag.EVIDENCE)
        private List<NearbyResult> groupSamples;
        @InfoParam(ParamTag.EVIDENCE)
        private ContactView.Drops drops;
        @InfoParam(ParamTag.EVIDENCE)
        private VisibleResult threatSight;
        @InfoParam(ParamTag.EVIDENCE)
        private BodyView bodyView;
        @InfoParam(ParamTag.GOAL)
        private final VisionParam request;
        private final SurveyTiming timing;
        private final boolean sliced;
        private SurveyScan scan;
        private final LandscapeQuery.Scan landscape;
        @InfoParam(ParamTag.EVIDENCE)
        private LandscapeSnapshot terrain;
        @InfoParam(ParamTag.EVIDENCE)
        private ClimateResult climate;
        @InfoParam(ParamTag.PREVIOUS)
        private RecentEventsResult events;
        @InfoParam(ParamTag.EVIDENCE)
        private LoadoutView.Inventory inventory;
        @InfoParam(ParamTag.EVIDENCE)
        private LoadoutView.Equipment equipment;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private Long firstTick;
        @InfoParam(ParamTag.REASON)
        private String partial;

        Cursor(@InfoParam(ParamTag.GOAL) PerceptionParam param, @InfoParam(ParamTag.DIAGNOSTIC) List<Issue> issues) {
            this.param = param;
            this.issues = issues;
            sections = EnumSet.copyOf(param.getSections());
            radius = param.getRadius();
            window = sections.contains(PerceptionSection.groups)
                    ? queries.getGroup().window(new GroupParam(new NearbyParam(radius, GROUP_LIMIT), GROUP_SAMPLES))
                    : null;
            if ((sections.contains(PerceptionSection.environment) || sections.contains(PerceptionSection.climate))
                    && queries.getLandscape() == null) throw new PerceptionException("Climate reader unavailable");
            if ((sections.contains(PerceptionSection.inventory) || sections.contains(PerceptionSection.equipment))
                    && queries.getSelf() == null) throw new PerceptionException("Inventory reader unavailable");
            if (sections.contains(PerceptionSection.events) && queries.getEvents() == null)
                throw new PerceptionException("Event history unavailable");
            if (sections.contains(PerceptionSection.environment) && rays == null)
                throw new PerceptionException("Terrain rays unavailable");
            landscape = sections.contains(PerceptionSection.environment) ? queries.getLandscape().start(radius) : null;
            request = sections.contains(PerceptionSection.visible)
                    ? VisibleQuery.request(new VisibleParam(radius, FRONT_HORIZONTAL_DEGREES / 2f,
                            FRONT_VERTICAL_DEGREES / 2f, ENTITY_LIMIT, VisionLimits.MAX_BLOCK_HITS)) : null;
            timing = request == null ? null : new SurveyTiming();
            sliced = request != null && queries.getVisible().supportsBlockRaySlices();
        }

        @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
        @Override
        public boolean current(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
            return scan == null || scan.current(frame, queries.getPosture());
        }

        @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
        @Override
        public void prefetch(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
            if (scan == null || scan.finished()) return;
            // Don't start a requested nearby pass from idle. Its entity samples belong to the normal tick.
            if (scan.getSamples() == null && sections.contains(PerceptionSection.nearby) && around == null) return;
            long start = System.nanoTime();
            try {
                if (current(frame)) scan.sample(frame, rays, queries.getBlock(), true);
            } finally {
                timing.end(start, true);
            }
        }

        @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
        @Override
        public QueryStep<PerceptionResult> sample(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
            if (window != null && groupSamples == null) {
                groupSamples = window.sample(frame);
                if (groupSamples == null) return QueryStep.defer();
            }
            // The terrain grid has its own observation clock. Do not age or restart a visible scan while it runs.
            if (landscape != null && terrain == null) {
                if (!landscape.sample(frame, SurveyTiming.budget(frame))) return QueryStep.defer();
                terrain = landscape.snapshot();
                if (sliced) return QueryStep.defer();
            }
            long start = timing == null ? 0 : System.nanoTime();
            PerceptionResult result;
            try {
                if (sliced) {
                    if (firstTick == null) firstTick = frame.tick();
                    long age = frame.tick() - firstTick;
                    boolean noSample = age >= GRID_TICKS && scan != null && scan.getSamples() == null;
                    if (scan != null && (noSample || age >= SURVEY_TICKS || !current(frame))) {
                        if (scan.getSamples() != null) timing.collect(scan.getSamples());
                        scan = null;
                        sight = null;
                        landmarks = null;
                        around = null;
                        surroundings = null;
                        inspected = null;
                        bodyView = null;
                        if (noSample) {
                            partial = "RAY_BUDGET";
                        } else if (age >= GRID_TICKS || timing.restarts >= MAX_RESTARTS) {
                            partial = age >= SURVEY_TICKS ? "SURVEY_BUDGET" : "VIEW_CHANGED";
                        } else {
                            partial = null;
                            timing.restarts++;
                        }
                    }
                    if (scan == null && partial == null) {
                        scan = new SurveyScan(queries.getVisible().startField(request), param, timing,
                                queries.getMemory());
                    }
                    if (scan != null && !scan.finished()) {
                        // Keep entity identities and the first LOS sample on the same tick when possible.
                        if (around == null && scan.getSamples() == null && sections.contains(PerceptionSection.nearby)) {
                            if (!SurveyTiming.budget(frame).getAsBoolean()) return QueryStep.defer();
                            around = queries.getNearby().read(frame, new NearbyParam(radius, ENTITY_LIMIT));
                        }
                        return scan.advance(frame, age, rays, queries.getBlock());
                    }
                    if (scan != null) {
                        sight = scan.getSamples().getSight();
                        risks = scan.getRisks();
                        approach = scan.getApproach();
                        landmarks = scan.getSamples().getRead();
                        partial = scan.getPartial();
                    }
                }
                if (!otherSections(frame)) return QueryStep.defer();
                if (sections.contains(PerceptionSection.drops) && drops == null)
                    drops = ContactSurvey.drops(queries, frame, radius);
                if (sections.contains(PerceptionSection.inventory)) inventory = queries.getSelf().inventory(frame);
                if (sections.contains(PerceptionSection.equipment)) equipment = queries.getSelf().equipment(frame);
                if (sections.contains(PerceptionSection.climate)) climate = terrain == null
                        ? queries.getLandscape().readClimate(frame) : terrain.getClimate();
                if (sections.contains(PerceptionSection.events)) events = queries.getEvents().read(frame);
                queries.getMemory().advance(frame.self(), frame.tick());
                result = project(frame.self());
            } finally {
                if (timing != null) timing.end(start, false);
            }
            if (timing != null) {
                if (scan != null) timing.collect(scan.getSamples());
                timing.report(result, sight, partial, sliced, landmarks,
                        around != null && around.isTruncated());
            }
            // Capture only detached samples. Never hand this cursor or the session to the worker.
            var grid = terrain;
            var samples = groupSamples;
            if (grid != null || samples != null) {
                return QueryStep.compute(result, survey -> {
                    if (grid != null) survey = survey.withEnvironment(LandscapeQuery.analyze(grid));
                    if (samples != null) {
                        var groups = ContactSurvey.groups(samples);
                        survey = survey.withGroups(groups).withTruncated(survey.isTruncated() || groups.isTruncated());
                    }
                    return survey;
                });
            }
            return QueryStep.ready(result);
        }

        @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
        private boolean otherSections(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
            if (surroundings == null && (sections.contains(PerceptionSection.body)
                    || sections.contains(PerceptionSection.visible))) {
                surroundings = queries.getEnvironment().read(frame);
            }
            if (sections.contains(PerceptionSection.threats) && request == null && threatSight == null) {
                var entities = VisibleQuery.request(new VisibleParam(radius, FRONT_HORIZONTAL_DEGREES / 2f,
                        FRONT_VERTICAL_DEGREES / 2f, ENTITY_LIMIT, 0));
                threatSight = ContactSurvey.field(queries.getVisible(), frame, entities);
                if (threatSight == null) return false;
                risks = queries.getMemory().threats.assess(new ThreatParam(frame.self(), threatSight.getSampleTick(),
                        threatSight.getObservation()));
            }
            if (sections.contains(PerceptionSection.block) && inspected == null) {
                var target = new BlockRef(frame.self().dimensionKey(),
                        new Coords((int) Math.floor(param.getX()), (int) Math.floor(param.getY()),
                                (int) Math.floor(param.getZ())));
                inspected = queries.getBlock().read(frame, new BlockParam(target, radius,
                        FRONT_HORIZONTAL_DEGREES / 2f, FRONT_VERTICAL_DEGREES / 2f));
            }
            if (request != null && !sliced && sight == null) {
                long start = System.nanoTime();
                sight = queries.getVisible().read(frame, request);
                var view = sight.getObservation();
                risks = queries.getMemory().threats.assess(new ThreatParam(frame.self(), sight.getSampleTick(), view));
                approach = queries.getMemory().visualMotion.sample(frame.self(), sight.getSampleTick(),
                        view.eye(), view.supplement());
                timing.field(start, null, false);
                landmarks = new SurveyLandmarks(frame.self().dimensionKey(), param, sight)
                        .legacy(frame, queries.getBlock(), rays, timing);
            }
            if (frame.remaining() == 0 && (sections.contains(PerceptionSection.nearby)
                    || sections.contains(PerceptionSection.visible))) {
                return false;
            }
            if (sections.contains(PerceptionSection.nearby) && around == null) {
                around = queries.getNearby().read(frame, new NearbyParam(radius, ENTITY_LIMIT));
                if (request == null) senses = SpatialSenses.nearby(frame, around, queries.getPosture().snapshot(frame),
                        rays, queries.getMemory().nearbyMotion);
            }
            if (sections.contains(PerceptionSection.body) && bodyView == null) {
                this.bodyView = bodyView(frame, surroundings);
            }
            return true;
        }

        @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
        private PerceptionResult project(@InfoParam(ParamTag.REFERENCE) AnirufRef binding) {
            boolean truncated = partial != null || terrain != null && terrain.isTruncated()
                    || events != null && events.isTruncated();
            mcbot.platform.api.entity.EntityView camera = null;
            BodyView bodyOut = bodyView;
            if (bodyOut != null && bodyOut.getEffectsOmitted() != null) truncated = true;
            List<EntityView> nearbyList = null;
            List<VisibleEntityView> visibleEntities = null;
            List<VisibleBlockView> visibleBlocks = null;
            BlockSectionView blockView = null;
            ContactView.Threats threats = null;
            if (drops != null && drops.isTruncated()) truncated = true;
            if (threatSight != null) threats = ContactSurvey.threats(threatSight, binding, references, null, risks);

            if (sections.contains(PerceptionSection.nearby) && around != null) {
                nearbyList = new ArrayList<>();
                for (var entry : around.getEntities()) {
                    if (nearbyList.size() >= COMBINED_ENTRY_LIMIT) {
                        truncated = true;
                        break;
                    }
                    var location = entry.getLocation();
                    var ref = location.getEntity();
                    if (!observedIdentity(binding, ref)) continue;
                    var snapshot = entry.getSnapshot();
                    var type = snapshot == null ? null : snapshot.identity().typeKey();
                    var frame = new SceneObservationFrame(around.getSampleTick(), around.getOrigin(),
                            around.getYaw(), around.getPitch());
                    var direction = direction(frame, location.getPosition());
                    var id = references.entity(binding, frame, ref);
                    nearbyList.add(new EntityView(type, location.getDistance(), direction, id, location));
                }
                if (around.isTruncated()) truncated = true;
            }

            if (sections.contains(PerceptionSection.visible) && sight != null) {
                visibleEntities = new ArrayList<>();
                visibleBlocks = new ArrayList<>();
                var vision = sight.getObservation();
                camera = new mcbot.platform.api.entity.EntityView(vision.yaw(), vision.pitch(), vision.eye(),
                        Optional.empty(), Optional.empty());
                var visionFrame = new SceneObservationFrame(sight.getSampleTick(), vision.eye(), vision.yaw(),
                        vision.pitch());
                var index = new LinkedHashMap<EntityRef, NearbyEntityView>();
                if (around != null) {
                    for (var entry : around.getEntities()) index.put(entry.getLocation().getEntity(), entry);
                }
                var visibleRefs = new HashSet<EntityRef>();
                var confirmed = new LinkedHashMap<EntityRef, String>();
                var central = new LinkedHashMap<EntityRef, VisionContact>();
                for (var detail : vision.supplement().getContacts()) {
                    if (detail.isCentral()) central.put(detail.getEntity(), detail);
                }
                for (var hit : vision.entityHits().stream().limit(ENTITY_LIMIT).toList()) {
                    if (visibleEntities.size() + visibleBlocks.size() >= COMBINED_ENTRY_LIMIT) {
                        truncated = true;
                        break;
                    }
                    var ref = hit.entity();
                    if (!observedIdentity(binding, ref) || !visibleRefs.add(ref)) continue;
                    var near = index.remove(ref);
                    RelativeDirection dir;
                    VecCoords point;
                    double distance;
                    String type;
                    if (near != null && around != null
                            && around.getSampleTick().equals(sight.getSampleTick())) {
                        var location = near.getLocation();
                        point = location.getPosition();
                        distance = location.getDistance();
                        type = near.getSnapshot() == null ? null : near.getSnapshot().identity().typeKey();
                        dir = direction(visionFrame, point);
                    } else {
                        point = hit.hitPos();
                        distance = hit.distance();
                        type = null;
                        dir = direction(visionFrame, point);
                    }
                    if (type == null && central.containsKey(ref)) type = central.get(ref).getType();
                    if (!SurveyDirectionFilter.matches(dir, param.getDirection())) continue;
                    var id = references.entity(binding, visionFrame, ref);
                    confirmed.put(ref, id);
                    if (type != null) queries.getMemory().remember(ref, new RecentView.Sighting(sight.getSampleTick(), type, dir, distance));
                    var assessment = risks.getAssessments().get(ref);
                    var vigilance = risks.getVigilance().get(ref);
                    var mode = mcbot.aniruf.perception.threat.ThreatObservation.modeAtSample(
                            assessment, vigilance, hit.hostileToObserver());
                    var contact = central.get(ref);
                    VecCoords velocity = contact == null ? null : contact.getVelocity();
                    Long velocityTick = velocity == null ? null : sight.getSampleTick();
                    visibleEntities.add(new VisibleEntityView(type, distance, dir, Visibility.VISIBLE, id, hit,
                            assessment == null ? null : assessment.getScore(), hit.look(), vigilance, mode,
                            eyeDelta(vision.eye(), point), velocity, velocityTick));
                }
                if (sections.contains(PerceptionSection.threats))
                    threats = ContactSurvey.threats(sight, binding, references, confirmed, risks);
                senses = SpatialSenses.project(binding, visionFrame, vision.supplement(), confirmed,
                        param.getDirection(), radius, approach);
                boolean dimensionKnown = surroundings != null
                        && surroundings.getFeet().getStatus() != TerrainStatus.UNKNOWN_DIMENSION;
                for (var sample : landmarks.getFront()) {
                    var cell = sample.getBlock();
                    var point = sample.getHit();
                    var id = dimensionKnown
                            ? references.landmark(binding, visionFrame, point.getPoint(), cell.getRef(), cell.getTypeKey())
                            : null;
                    visibleBlocks.add(new VisibleBlockView(cell.getTypeKey(), point.getDistance(),
                            point.getDirection(), id, cell.getRef()));
                }
                // Unconfirmed nearby rows may fill spare slots after actual vision hits.
                if (around != null) {
                    for (var entry : index.values()) {
                        if (visibleEntities.size() + visibleBlocks.size() >= COMBINED_ENTRY_LIMIT) {
                            truncated = true;
                            break;
                        }
                        var location = entry.getLocation();
                        var ref = location.getEntity();
                        if (!observedIdentity(binding, ref)) continue;
                        var dir = direction(new SceneObservationFrame(around.getSampleTick(), around.getOrigin(),
                                around.getYaw(), around.getPitch()), location.getPosition());
                        if (!SurveyDirectionFilter.matches(dir, param.getDirection())) continue;
                        visibleEntities.add(new VisibleEntityView(
                                entry.getSnapshot() == null ? null : entry.getSnapshot().identity().typeKey(),
                                location.getDistance(), dir, Visibility.NOT_OBSERVED, null, null, null, null, null,
                                null, null, null, null));
                    }
                }
                if (sight.isEntityLimitReached() || sight.isEntityRaysTruncated() || sight.isBlockLimitReached()
                        || landmarks.isTruncated()) {
                    truncated = true;
                }
            }

            if (threats != null && threats.isTruncated()) truncated = true;
            if (inspected != null) {
                var hit = inspected.getHit();
                blockView = new BlockSectionView(cell(inspected.getBlock()), inspected.getSampleTick(),
                        inspected.getBlock().getDetails(), inspected.getVisibility(),
                        hit == null ? null : hit.getDistance(), hit == null ? null : hit.getFaces());
            }

            var report = new ArrayList<>(issues);
            if (terrain != null && radius > LandscapeQuery.MAX_RANGE)
                report.add(new Issue("environment", "RADIUS_LIMIT_" + LandscapeQuery.MAX_RANGE));
            if (partial != null) report.add(new Issue("visible", partial));
            if (sliced && sight != null && sight.isEntityRaysTruncated()) {
                report.add(new Issue("visible", "ENTITY_RAY_BUDGET"));
            }
            var summary = landmarks == null ? null : landmarks.getSummary();
            if (summary != null && lookAt != null && lookAt.isTurned()) {
                summary = new SurroundingsView(summary.isSampleOnly(), true, summary.getFrontHorizontalDegrees(),
                        summary.getFrontVerticalDegrees(), summary.getUnknownRays(), summary.getSightDistance(),
                        summary.getLandmarks());
            }
            queries.getMemory().remember(senses);
            return new PerceptionResult(param, List.copyOf(report), truncated, lookAt, bodyOut,
                    nearbyList == null ? List.of() : List.copyOf(nearbyList),
                    visibleEntities == null ? List.of() : List.copyOf(visibleEntities),
                    visibleBlocks == null ? List.of() : List.copyOf(visibleBlocks), blockView,
                    around == null && sight == null ? null : binding, around == null ? null : around.getSampleTick(),
                    around == null ? null : around.getOrigin(), sight == null ? null : sight.getSampleTick(),
                    camera, summary, senses, sections.contains(PerceptionSection.recent) ? queries.getMemory().recent() : null,
                    climate, null, events, inventory, equipment, drops, null, threats);
        }
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    private BodyView bodyView(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.RESULT) EnvironmentResult environment) {
        var snapshot = queries.getPosture().snapshot(frame);
        var placement = snapshot.placement();
        var position = placement.position();
        var view = snapshot.view().orElse(null);
        var status = queries.getSelf() == null ? null : queries.getSelf().status(frame);
        Integer omitted = null;
        if (status != null && status.getEffects() != null && status.getEffects().size() > EFFECT_LIMIT) {
            omitted = status.getEffects().size() - EFFECT_LIMIT;
            status = new StatusResult(status.getSampleTick(), status.getHealth(), status.getMaxHealth(),
                    status.getFoodLevel(), status.getSaturationLevel(), status.getAirSupply(), status.getMaxAirSupply(),
                    status.getArmorValue(), List.copyOf(status.getEffects().subList(0, EFFECT_LIMIT)));
        }
        return new BodyView(frame.self().dimensionKey(),
                new Vec3d(position.x(), position.y(), position.z()),
                view == null ? null : view.yaw(),
                view == null ? null : view.pitch(),
                cell(environment.getBelowFeet()), cell(environment.getFeet()),
                cell(environment.getHead()), cell(environment.getOverhead()), frame.tick(),
                queries.getPosture().geometry(frame).getPose(), snapshot.kinematics(),
                status, omitted);
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    private static Cell cell(@InfoParam(ParamTag.SUBJECT) BlockView block) {
        return new Cell(block.getStatus(), block.getTypeKey(), block.getAir());
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    private static boolean observedIdentity(@InfoParam(ParamTag.REFERENCE) AnirufRef binding,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef entity) {
        return !binding.uuid().equals(entity.uuid()) && binding.dimensionKey().equals(entity.dimensionKey());
    }

    private static VecCoords eyeDelta(VecCoords eye, VecCoords target) {
        if (eye == null || target == null) return null;
        return VecCoords.of(target.x() - eye.x(), target.y() - eye.y(), target.z() - eye.z());
    }
}
