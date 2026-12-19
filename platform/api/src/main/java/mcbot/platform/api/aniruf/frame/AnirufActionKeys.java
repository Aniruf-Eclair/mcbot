package mcbot.platform.api.aniruf.frame;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockParam;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookParam;

/** Built-in {@link AnirufActionKey} catalog (commit order = ascending {@link AnirufActionKey#phase()}). */
public final class AnirufActionKeys {

    public static final AnirufActionKey<AnirufLookParam> LOOK =
            key("aniruf.action.look", 10, AnirufLookParam.class, (ports, p) -> ports.motion().look(ports.self(), p));

    public static final AnirufActionKey<AnirufBodyTurnParam> BODY_TURN = key(
            "aniruf.action.body_turn",
            20,
            AnirufBodyTurnParam.class,
            (ports, p) -> ports.motion().turnBody(ports.self(), p));

    /** @deprecated Prefer {@link mcbot.platform.api.aniruf.control.AnirufControlSink} on {@link mcbot.platform.api.aniruf.driver.AnirufTickSink}. */
    @Deprecated
    public static final AnirufActionKey<AnirufLocomotionParam> LOCOMOTION = key(
            "aniruf.action.locomotion",
            30,
            AnirufLocomotionParam.class,
            (ports, p) -> ports.motion().applyLocomotion(ports.self(), p));

    public static final AnirufActionKey<AnirufJumpParam> JUMP =
            key("aniruf.action.jump", 40, AnirufJumpParam.class, (ports, p) -> ports.motion().jump(ports.self(), p));

  /** @deprecated Prefer {@link mcbot.platform.api.aniruf.activity.AnirufActivitySink#meleePress}. */
    @Deprecated
    public static final AnirufActionKey<AnirufAttackEntityParam> ATTACK_ENTITY = key(
            "aniruf.action.attack_entity",
            50,
            AnirufAttackEntityParam.class,
            (ports, p) -> ports.attack().attackEntity(ports.self(), p));

    /** @deprecated Prefer {@link mcbot.platform.api.aniruf.activity.AnirufActivitySink#dig}. */
    @Deprecated
    public static final AnirufActionKey<AnirufBreakBlockParam> BREAK_BLOCK = key(
            "aniruf.action.break_block",
            60,
            AnirufBreakBlockParam.class,
            (ports, p) -> ports.attack().breakBlock(ports.self(), p));

    /** @deprecated Prefer {@link mcbot.platform.api.aniruf.activity.AnirufActivitySink#use}. */
    @Deprecated
    public static final AnirufActionKey<AnirufUseParam> USE =
            key("aniruf.action.use", 70, AnirufUseParam.class, (ports, p) -> ports.interact().use(ports.self(), p));

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public static boolean isPulse(AnirufActionKey<?> key) {
        return key == LOOK || key == BODY_TURN || key == JUMP;
    }

    private AnirufActionKeys() {}

    static {
        AnirufActionKeyRegistry.registerBuiltin(LOOK);
        AnirufActionKeyRegistry.registerBuiltin(BODY_TURN);
        AnirufActionKeyRegistry.registerBuiltin(LOCOMOTION);
        AnirufActionKeyRegistry.registerBuiltin(JUMP);
        AnirufActionKeyRegistry.registerBuiltin(ATTACK_ENTITY);
        AnirufActionKeyRegistry.registerBuiltin(BREAK_BLOCK);
        AnirufActionKeyRegistry.registerBuiltin(USE);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    private static <P> AnirufActionKey<P> key(
            @InfoParam(ParamTag.IDENTITY) String id,
            @InfoParam(ParamTag.STATUS) int phase, Class<P> paramType, Committer<P> committer) {
        return new SimpleKey<>(id, phase, paramType, committer);
    }

    @FunctionalInterface
    private interface Committer<P> {
        @InfoMethod({MethodTag.SELF, MethodTag.STATE})
        void commit(AnirufAccessPorts ports, @InfoParam(ParamTag.GOAL) P param);
    }

    private static final class SimpleKey<P> implements AnirufActionKey<P> {
        @InfoParam(ParamTag.IDENTITY)
        private final String id;
        @InfoParam(ParamTag.STATUS)
        private final int phase;
        private final Class<P> paramType;
        private final Committer<P> committer;

        SimpleKey(@InfoParam(ParamTag.IDENTITY) String id,
                @InfoParam(ParamTag.STATUS) int phase, Class<P> paramType, Committer<P> committer) {
            this.id = id;
            this.phase = phase;
            this.paramType = paramType;
            this.committer = committer;
        }

        @InfoMethod({MethodTag.SELF, MethodTag.STATE})
        @Override
        public String id() {
            return id;
        }

        @InfoMethod({MethodTag.SELF, MethodTag.STATE})
        @Override
        public int phase() {
            return phase;
        }

        @InfoMethod({MethodTag.SELF, MethodTag.STATE})
        @Override
        public Class<P> paramType() {
            return paramType;
        }

        @InfoMethod({MethodTag.SELF, MethodTag.STATE})
        @Override
        public void commit(AnirufAccessPorts ports, @InfoParam(ParamTag.GOAL) P param) {
            committer.commit(ports, param);
        }
    }
}