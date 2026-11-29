package vanita.client.impl.management.managers;

public final class UpdateNotifier {
    private static volatile boolean updateAvailable = false;

    private UpdateNotifier() {}

    public static void init() {
    }

    public static boolean isUpdateAvailable() {
        return updateAvailable;
    }
}
