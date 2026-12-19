package mcbot.common.compat;

/** Shared fuzzy JSON normalization entry points for modules that do not need a custom subclass. */
public final class JsonCompatibility {
  public static final DefaultJsonArgumentNormalizer ARGUMENTS = DefaultJsonArgumentNormalizer.INSTANCE;
  public static final DefaultJsonNameMatcher NAMES = DefaultJsonNameMatcher.INSTANCE;

  private JsonCompatibility() {}
}