package vanita.client.impl.setting;

/** A setting other settings can be placed under with {@link Setting#in(ParentSetting)}. */
public interface ParentSetting {

    boolean isExpanded();

    void setExpanded(boolean expanded);

    /** True once any setting was placed under this one. */
    boolean hasChildren();

    /** Called by {@link Setting#in(ParentSetting)}. */
    void onChildAdded();

    String getPath();

    boolean isVisible();
}
