package vanita.client.impl.seedmap;

import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;

/** The 20 End gateways around the exit portal, in the order dragon kills open them (EndDragonFight). */
public final class EndGateways {

    public static final int Y = 75;
    private static final int COUNT = 20;

    public record Gateway(int order, int x, int z) {
    }

    private EndGateways() {
    }

    public static List<Gateway> of(long seed) {
        List<Integer> slots = new ArrayList<>(COUNT);
        for (int i = 0; i < COUNT; i++) slots.add(i);
        // Util.shuffle with RandomSource.create(seed), as the dragon fight does.
        RandomSource random = RandomSource.create(seed);
        for (int j = slots.size(); j > 1; j--) slots.set(j - 1, slots.set(random.nextInt(j), slots.get(j - 1)));
        List<Gateway> gateways = new ArrayList<>(COUNT);
        for (int n = 0; n < COUNT; n++) {
            int i = slots.get(COUNT - 1 - n); // The fight takes them off the end of the list.
            int x = (int) Math.floor(96.0 * Math.cos(2.0 * (-Math.PI + (Math.PI / 20) * i)));
            int z = (int) Math.floor(96.0 * Math.sin(2.0 * (-Math.PI + (Math.PI / 20) * i)));
            gateways.add(new Gateway(n + 1, x, z));
        }
        return gateways;
    }
}
