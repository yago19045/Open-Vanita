package vanita.client.impl.setting.settings;

/** How a {@link RegistryListSetting} is read: everything but the list, or only the list. */
public enum ListMode {
    BlackList,
    WhiteList;

    public boolean allows(boolean listed) {
        return this == WhiteList ? listed : !listed;
    }
}
