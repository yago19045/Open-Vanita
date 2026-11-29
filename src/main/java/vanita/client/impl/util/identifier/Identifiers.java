package vanita.client.impl.util.identifier;

import vanita.client.EntryPoint;
import net.minecraft.resources.Identifier;

public final class Identifiers {

    private Identifiers() {}

    public static Identifier of(String path) {
        return Identifier.fromNamespaceAndPath(EntryPoint.MOD_ID, path);
    }
}