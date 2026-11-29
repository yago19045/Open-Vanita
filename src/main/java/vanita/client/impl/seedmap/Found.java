package vanita.client.impl.seedmap;

/**
 * A structure on the map. {@code extra} is the stronghold ring (1..8) or the gateway's opening order (1..20);
 * 0 otherwise. {@code type} is null only for a structure the map leaves out.
 */
public record Found(StructureType type, int x, int z, int extra) {

    public double distance(double fromX, double fromZ) {
        double dx = x - fromX;
        double dz = z - fromZ;
        return Math.sqrt(dx * dx + dz * dz);
    }
}
