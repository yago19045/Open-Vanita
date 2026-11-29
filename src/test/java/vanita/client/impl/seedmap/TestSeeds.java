package vanita.client.impl.seedmap;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

import java.nio.file.Path;

/** The vanilla data, loaded once per test JVM (~10 s with the bootstrap). */
final class TestSeeds {

    static final long SEED = 123456789L;

    private static SeedData data;

    private TestSeeds() {
    }

    static synchronized SeedData data() {
        if (data == null) {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            // A fixed folder, not @TempDir: the template storage keeps a session.lock open until the JVM ends,
            // and Windows will not delete a locked folder.
            data = SeedData.load(Path.of("build", "seedmap-test"));
        }
        return data;
    }
}
