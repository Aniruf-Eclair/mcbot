package mcbot.forge.entity.simulate;

import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.Xoroshiro128PlusPlus;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

/** Best-effort capture of entity {@link RandomSource} internal state for rollback after forward ticks. */
final class ForgeEntityRandomState {
    static RandomSource entityRandom(net.minecraft.world.entity.Entity entity) {
        try {
            var field = net.minecraft.world.entity.Entity.class.getDeclaredField("random");
            field.setAccessible(true);
            return (RandomSource) field.get(entity);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not access entity RandomSource", e);
        }
    }
    private enum Kind {
        LEGACY_ATOMIC,
        XOROSHIRO,
        UNSUPPORTED
    }

    private final Kind kind;
    private final long legacySeedBits;
    private final long xoroshiroLo;
    private final long xoroshiroHi;

    private ForgeEntityRandomState(Kind kind, long legacySeedBits, long xoroshiroLo, long xoroshiroHi) {
        this.kind = kind;
        this.legacySeedBits = legacySeedBits;
        this.xoroshiroLo = xoroshiroLo;
        this.xoroshiroHi = xoroshiroHi;
    }

    static ForgeEntityRandomState capture(RandomSource random) {
        if (random instanceof LegacyRandomSource legacy) {
            return new ForgeEntityRandomState(Kind.LEGACY_ATOMIC, legacyAtomicSeed(legacy), 0L, 0L);
        }
        if (random instanceof XoroshiroRandomSource xoroshiro) {
            long[] pair = xoroshiroSeedPair(xoroshiro);
            return new ForgeEntityRandomState(Kind.XOROSHIRO, 0L, pair[0], pair[1]);
        }
        return new ForgeEntityRandomState(Kind.UNSUPPORTED, 0L, 0L, 0L);
    }

    void restore(RandomSource random) {
        switch (kind) {
            case LEGACY_ATOMIC -> {
                if (random instanceof LegacyRandomSource legacy) {
                    setLegacyAtomicSeed(legacy, legacySeedBits);
                }
            }
            case XOROSHIRO -> {
                if (random instanceof XoroshiroRandomSource xoroshiro) {
                    restoreXoroshiroSeedPair(xoroshiro, xoroshiroLo, xoroshiroHi);
                }
            }
            case UNSUPPORTED -> { }
            default -> { }
        }
    }

    private static long legacyAtomicSeed(LegacyRandomSource legacy) {
        try {
            var field = LegacyRandomSource.class.getDeclaredField("seed");
            field.setAccessible(true);
            return ((AtomicLong) field.get(legacy)).get();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not read LegacyRandomSource seed", e);
        }
    }

    private static void setLegacyAtomicSeed(LegacyRandomSource legacy, long bits) {
        try {
            var field = LegacyRandomSource.class.getDeclaredField("seed");
            field.setAccessible(true);
            ((AtomicLong) field.get(legacy)).set(bits);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not restore LegacyRandomSource seed", e);
        }
    }

    private static long[] xoroshiroSeedPair(XoroshiroRandomSource source) {
        try {
            var generatorField = XoroshiroRandomSource.class.getDeclaredField("randomNumberGenerator");
            generatorField.setAccessible(true);
            Xoroshiro128PlusPlus gen = (Xoroshiro128PlusPlus) generatorField.get(source);
            long lo = readLongField(gen, "seedLo");
            long hi = readLongField(gen, "seedHi");
            return new long[] {lo, hi};
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not read XoroshiroRandomSource state", e);
        }
    }

    private static long readLongField(Object target, String name) throws ReflectiveOperationException {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getLong(target);
    }

    private static void restoreXoroshiroSeedPair(XoroshiroRandomSource source, long lo, long hi) {
        try {
            var generatorField = XoroshiroRandomSource.class.getDeclaredField("randomNumberGenerator");
            generatorField.setAccessible(true);
            Xoroshiro128PlusPlus gen = (Xoroshiro128PlusPlus) generatorField.get(source);
            writeLongField(gen, "seedLo", lo);
            writeLongField(gen, "seedHi", hi);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not restore XoroshiroRandomSource state", e);
        }
    }

    private static void writeLongField(Object target, String name, long value) throws ReflectiveOperationException {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.setLong(target, value);
    }
}