package mcbot.common.information;

import java.util.List;
import mcbot.common.information.domain.InfoRule;

/** A capability declares only guaranteed relations. Providers need a public no-argument constructor. */
public interface InfoRelationProvider<R> {
    /** Concrete type of the completed result, including a boxed type for primitive returns. */
    Class<R> resultType();

    List<InfoRule<R>> rules();
}
