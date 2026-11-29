package vanita.client.impl.management.configs;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigFilesTest {

    @TempDir
    Path root;
    private ConfigFiles files;

    @BeforeEach
    void setUp() throws IOException {
        files = new ConfigFiles(root);
        files.createDirectories();
    }

    @Test
    void everyTypeHasItsFolder() {
        for (ConfigType type : ConfigType.values()) assertTrue(Files.isDirectory(root.resolve(type.folder())));
        assertEquals(root.resolve("visuals").resolve("pvp.json"), files.file(ConfigType.VISUALS, "pvp"));
    }

    @Test
    void looseConfigsMoveToAllButNeverOverwrite() throws IOException {
        Files.writeString(root.resolve("default.json"), "{}");
        Files.writeString(root.resolve("pvp.json"), "{\"loose\":1}");
        Files.writeString(files.file(ConfigType.ALL, "pvp"), "{\"kept\":1}");

        List<String> left = files.migrate();

        assertTrue(files.exists(ConfigType.ALL, "default"));
        assertFalse(Files.exists(root.resolve("default.json")));
        assertEquals(List.of("pvp"), left);
        assertEquals("{\"kept\":1}", Files.readString(files.file(ConfigType.ALL, "pvp")));
        assertTrue(Files.exists(root.resolve("pvp.json")));
        assertEquals(List.of("pvp"), files.migrate());
    }

    @Test
    void entriesListEveryTypeOrOne() throws IOException {
        Files.writeString(files.file(ConfigType.ALL, "b"), "{}");
        Files.writeString(files.file(ConfigType.ALL, "a"), "{}");
        Files.writeString(files.file(ConfigType.COLORS, "a"), "{}");
        Files.writeString(files.dir(ConfigType.COLORS).resolve("notes.txt"), "x");

        List<ConfigFiles.Entry> all = files.entries(null);
        assertEquals(3, all.size());
        assertEquals(ConfigType.ALL, all.get(0).type());
        assertEquals("a", all.get(0).name());
        assertEquals("b", all.get(1).name());
        assertEquals(ConfigType.COLORS, all.get(2).type());
        assertEquals(1, files.entries(ConfigType.COLORS).size());
        assertEquals(List.of("a", "b"), files.names(ConfigType.ALL));
    }

    @Test
    void renameAndDelete() throws IOException {
        Files.writeString(files.file(ConfigType.BINDS, "old"), "{}");
        Files.writeString(files.file(ConfigType.BINDS, "taken"), "{}");

        assertFalse(files.rename(ConfigType.BINDS, "old", "taken"));
        assertTrue(files.rename(ConfigType.BINDS, "old", "new"));
        assertTrue(files.exists(ConfigType.BINDS, "new"));
        assertFalse(files.exists(ConfigType.BINDS, "old"));
        assertTrue(files.delete(ConfigType.BINDS, "new"));
        assertFalse(files.delete(ConfigType.BINDS, "new"));
    }

    @Test
    void aCaseOnlyRenameWorksOnEveryFileSystem() throws IOException {
        Files.writeString(files.file(ConfigType.ALL, "pvp"), "{\"kept\":1}");

        assertTrue(files.rename(ConfigType.ALL, "pvp", "PvP"));
        assertEquals(List.of("PvP"), files.names(ConfigType.ALL));
        assertEquals("{\"kept\":1}", Files.readString(files.file(ConfigType.ALL, "PvP")));
    }

    @Test
    void anyNameThatStaysAFileInItsFolderIsValid() {
        for (String name : List.of("pvp", "pvp 2", "my-cfg.v1", "Grim+NCP", "configuração", "a b", "x(1)",
                "best!", "#1", ".hidden", "a.b")) {
            assertTrue(ConfigFiles.validName(name), name);
        }
    }

    @Test
    void namesThatWouldLeaveTheFolderOrBreakOnWindowsAreInvalid() {
        assertFalse(ConfigFiles.validName(null));
        for (String name : List.of("", "  ", ".", "..", "../x", "x..y", "a/b", "a\b", "a:b", "a*b", "a?b", "a\"b",
                "a<b", "a>b", "a|b", "a\tb", "a\nb", "a\u0000b", "a\u001fb", "name.", "name ")) {
            assertFalse(ConfigFiles.validName(name), name);
        }
    }
}
