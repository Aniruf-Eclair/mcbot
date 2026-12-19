package mcbot.forge.server.perception;

import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.exception.ForgeException;
import mcbot.forge.world.raycast.ForgeWorldRaycastRead;
import mcbot.forge.world.terrain.ForgeLoadedTerrain;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.server.perception.PerceptionEvents;
import mcbot.platform.api.server.perception.domain.PerceptionFact.*;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastParam;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.VanillaGameEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** One event bridge per bound-session owner. Capture pose immediately, commit after cancellation
 * and vanilla mutations have settled. Nothing schedules a world scan or loads a chunk. */
public final class ForgePerceptionEvents implements PerceptionEvents, PerceptionEvents.Subscription {
    private static final int MAX_SOUNDS = 48;
    private static final int MAX_CHANGES = 16;
    private static final int MAX_RAYS = 8;
    private static final int MAX_DAMAGE = 8;
    private final MinecraftServer server;
    private final AnirufSession session;
    private final ForgeWorldRaycastRead rays;
    private final ArrayDeque<Runnable> pending = new ArrayDeque<>();
    private Listener listener;
    private int sounds, changes, rayCount, damage;
    private boolean limited;

    public ForgePerceptionEvents(MinecraftServer server, AnirufSession session) {
        this.server = server;
        this.session = session;
        rays = new ForgeWorldRaycastRead(() -> server);
    }

    @Override
    public Subscription subscribe(Listener listener) {
        if (this.listener != null || listener == null) throw ForgeException.invalidState("Expected one event listener");
        this.listener = listener;
        MinecraftForge.EVENT_BUS.register(this);
        return this;
    }

    @Override
    public void close() {
        if (listener == null) return;
        MinecraftForge.EVENT_BUS.unregister(this);
        listener = null;
        pending.clear();
    }

    @InfoMethod({SELF, STATE})
    private ServerPlayer observer(@InfoParam(DIMENSION) ServerLevel level) {
        if (!server.isSameThread() || level.getServer() != server || listener == null) return null;
        var binding = session.bound().orElse(null);
        if (binding == null || !binding.dimensionKey().equals(ForgeEntityRefs.dimensionKey(level))) return null;
        return level.getEntity(binding.uuid()) instanceof ServerPlayer player && !player.isRemoved() ? player : null;
    }

    @InfoMethod({SELF, STATE})
    private Pose pose(@InfoParam(SUBJECT) ServerPlayer viewer) {
        return new Pose(session.bound().orElseThrow(), (long) server.getTickCount(),
                point(viewer.getEyePosition()), viewer.getYRot(), viewer.getXRot());
    }

    @InfoMethod({ENVIRONMENT, STATE})
    private static VecCoords point(@InfoParam(POSITION) Vec3 pos) {
        return new VecCoords(pos.x, pos.y, pos.z);
    }

    @InfoMethod({BLOCK, STATE})
    private static Coords cell(@InfoParam(POSITION) BlockPos pos) {
        return new Coords(pos.getX(), pos.getY(), pos.getZ());
    }

    @InfoMethod({ENVIRONMENT, EVENT})
    private void defer(@InfoParam(SUBJECT) Pose pose, Runnable commit) {
        pending.addLast(() -> {
            if (session.bound().orElse(null) == pose.getBinding()) commit.run();
        });
    }

    @InfoMethod({ENVIRONMENT, EVENT})
    private void limit(@InfoParam(SUBJECT) Pose pose) {
        if (!limited) {
            limited = true;
            listener.limited(pose);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    @InfoMethod({ENVIRONMENT, EVENT})
    public void finish(@InfoParam(SAMPLE_TICK) TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer() != server) return;
        limited = false;
        sounds = changes = rayCount = damage = 0;
        for (int n = pending.size(); n > 0; n--) pending.removeFirst().run();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    @InfoMethod({SOUND, EVENT})
    public void step(@InfoParam(EVIDENCE) VanillaGameEvent event) {
        if (event.getVanillaEvent() != GameEvent.STEP || !(event.getLevel() instanceof ServerLevel level)) return;
        var viewer = observer(level);
        if (viewer == null || viewer == event.getCause() || event.getCause() != null && event.getCause().isSilent()) return;
        var point = event.getEventPosition();
        double range = GameEvent.STEP.getNotificationRadius();
        if (!audible(viewer, point, range)) return;
        var pose = pose(viewer);
        var source = event.getCause() == null ? null : ForgeEntityRefs.entityRef(event.getCause());
        defer(pose, () -> {
            if (!event.isCanceled()) {
                listener.sound(new Sound(pose, "step", source, point(point), range, true, "player"));
            }
        });
    }

    @InfoMethod({SOUND, OBSERVATION})
    private boolean audible(@InfoParam(SUBJECT) ServerPlayer viewer, @InfoParam(POSITION) Vec3 point,
            @InfoParam(RANGE) double range) {
        if (!(range > 0) || viewer.getEyePosition().distanceToSqr(point) > range * range) return false;
        if (sounds < MAX_SOUNDS) {
            sounds++;
            return true;
        }
        if (!limited) limit(pose(viewer));
        return false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    @InfoMethod({SOUND, EVENT})
    public void sound(@InfoParam(EVIDENCE) PlayLevelSoundEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getSound() == null
                || !(event.getNewVolume() > 0)) return;
        var viewer = observer(level);
        if (viewer == null || event.getSound().value().getLocation().getPath().endsWith(".step")) return;
        Entity emitter = null;
        Vec3 position;
        if (event instanceof PlayLevelSoundEvent.AtEntity source) {
            emitter = source.getEntity();
            if (viewer == emitter) return;
            position = emitter.position();
        } else if (event instanceof PlayLevelSoundEvent.AtPosition source) {
            position = source.getPosition();
            // Positional playback has no emitter. Suppress ambiguous sounds inside the listener.
            if (viewer.getBoundingBox().inflate(0.01).contains(position)) return;
        } else return;
        if (!audible(viewer, position, event.getSound().value().getRange(event.getNewVolume()))) return;
        var pose = pose(viewer);
        var ref = emitter == null ? null : ForgeEntityRefs.entityRef(emitter);
        defer(pose, () -> {
            if (event.isCanceled() || event.getSound() == null || !(event.getNewVolume() > 0)) return;
            var sound = event.getSound().value();
            if (!sound.getLocation().getPath().endsWith(".step")) {
                listener.sound(new Sound(pose, sound.getLocation().toString(), ref, point(position),
                        (double) sound.getRange(event.getNewVolume()), false, event.getSource().getName()));
            }
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    @InfoMethod({VITAL, EVENT})
    public void damage(@InfoParam(EVIDENCE) LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer target) || target != observer(target.serverLevel())) return;
        var pose = pose(target);
        if (damage++ >= MAX_DAMAGE) {
            limit(pose);
            return;
        }
        var type = event.getSource().typeHolder().unwrapKey().map(key -> key.location().toString())
                .orElse(event.getSource().getMsgId());
        defer(pose, () -> {
            if (!event.isCanceled() && event.getAmount() > 0) {
                listener.damage(new Damage(pose, type, event.getAmount()));
            }
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    @InfoMethod({ITEM, EVENT})
    public void toss(@InfoParam(EVIDENCE) ItemTossEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player) {
            item(player, event.getEntity(), event.getEntity().getItem(), event);
        }
    }

    @SubscribeEvent
    @InfoMethod({ITEM, EVENT})
    public void pickup(@InfoParam(EVIDENCE) PlayerEvent.ItemPickupEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            item(player, event.getOriginalEntity(), event.getStack(), null);
        }
    }

    @InfoMethod({ITEM, EVENT})
    private void item(@InfoParam(PARTICIPANT) ServerPlayer actor, @InfoParam(SUBJECT) ItemEntity ground,
            @InfoParam(DETAIL) ItemStack stack, @InfoParam(EVIDENCE) ItemTossEvent toss) {
        var viewer = observer(actor.serverLevel());
        if (viewer == null || stack.isEmpty() || ground.level() != viewer.level() || ground.isInvisible()) return;
        var position = point(ground.getBoundingBox().getCenter());
        var pose = pose(viewer);
        if (!witness(pose, viewer == actor, position, null)) return;
        var item = new Item(pose, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(),
                position, toss == null, viewer == actor);
        defer(pose, () -> {
            if (toss == null || !toss.isCanceled() && ground.isAddedToWorld()) listener.item(item);
        });
    }

    @InfoMethod({VISION, EVENT})
    private boolean witness(@InfoParam(SUBJECT) Pose pose, @InfoParam(PARTICIPANT) boolean self,
            @InfoParam(POSITION) VecCoords location, @InfoParam(TARGET) BlockPos block) {
        if (!self && !listener.watches(pose, location)) return false;
        if (changes >= MAX_CHANGES || !self && rayCount >= MAX_RAYS) {
            limit(pose);
            return false;
        }
        if (!self) {
            rayCount++;
            var ray = rays.cast(new RaycastParam(pose.getBinding().dimensionKey(), pose.getEye(),
                    location, null, 0, true, false, false, pose.getBinding().entity()));
            if (ray.kind() != RaycastHitKind.MISS && !(block != null && ray.kind() == RaycastHitKind.BLOCK
                    && ray.block().map(hit -> hit.block().equals(cell(block))).orElse(false))) return false;
        }
        changes++;
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    @InfoMethod({BLOCK, EVENT})
    public void place(@InfoParam(EVIDENCE) BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel level)) return;
        var viewer = observer(level);
        if (viewer == null) return;
        var pose = pose(viewer);
        var snapshots = event instanceof BlockEvent.EntityMultiPlaceEvent multi
                ? multi.getReplacedBlockSnapshots() : List.of(event.getBlockSnapshot());
        if (changes >= MAX_CHANGES || viewer != player && rayCount >= MAX_RAYS) {
            limit(pose);
            return;
        }
        var terrain = ForgeLoadedTerrain.of(level);
        int checked = 0;
        for (var snapshot : snapshots) {
            if (++checked > MAX_CHANGES) {
                limit(pose);
                break;
            }
            var pos = snapshot.getPos().immutable();
            if (terrain.status(pos) != TerrainStatus.LOADED) continue;
            var state = terrain.getBlockState(pos);
            if (state.isAir() || state.is(snapshot.getReplacedBlock().getBlock())
                    || !witness(pose, viewer == player, point(Vec3.atCenterOf(pos)), pos)) continue;
            defer(pose, () -> {
                var current = ForgeLoadedTerrain.of(level);
                if (!event.isCanceled() && current.status(pos) == TerrainStatus.LOADED
                        && current.getBlockState(pos).is(state.getBlock())) {
                    listener.block(new BlockChange(pose, cell(pos), BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),
                            true, viewer == player, null));
                }
            });
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    @InfoMethod({BLOCK, EVENT})
    public void breaking(@InfoParam(EVIDENCE) BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getState().isAir()) return;
        var viewer = observer(level);
        if (viewer == null) return;
        var pose = pose(viewer);
        var pos = event.getPos().immutable();
        boolean self = viewer == event.getPlayer();
        if (!witness(pose, self, point(Vec3.atCenterOf(pos)), pos)) return;
        var state = event.getState();
        var terrain = ForgeLoadedTerrain.of(level);
        var before = self && state.isSolidRender(terrain, pos) && !terrain.incomplete()
                ? air(terrain, pos) : null;
        defer(pose, () -> {
            if (event.isCanceled()) return;
            var current = ForgeLoadedTerrain.of(level);
            if (current.status(pos) != TerrainStatus.LOADED) return;
            var after = current.getBlockState(pos);
            if (after.is(state.getBlock())) return;
            var shell = before != null && after.isAir() && before.equals(air(current, pos)) ? before : null;
            listener.block(new BlockChange(pose, cell(pos), BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),
                    false, self, shell));
        });
    }

    @InfoMethod({TERRAIN, OBSERVATION})
    private static Set<Coords> air(@InfoParam(EVIDENCE) ForgeLoadedTerrain terrain, @InfoParam(POSITION) BlockPos cut) {
        var result = new HashSet<Coords>();
        for (var pos : BlockPos.betweenClosed(cut.offset(-1, -1, -1), cut.offset(1, 1, 1))) {
            if (pos.equals(cut)) continue;
            if (terrain.status(pos) != TerrainStatus.LOADED) return null;
            if (terrain.getBlockState(pos).isAir()) result.add(cell(pos));
        }
        return Set.copyOf(result);
    }
}
