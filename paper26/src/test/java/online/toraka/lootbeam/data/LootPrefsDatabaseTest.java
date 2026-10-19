package online.toraka.lootbeam.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.itemloom.paper.beam.data.SqliteSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;

/** {@code lootbeam_player} in the standalone LootBeam's {@code data.db}: same DDL, same rows. */
class LootPrefsDatabaseTest {

    /** {@code sqlite_master.sql} of the deployed {@code plugins/LootBeam/data.db} (2026-09-28). */
    static final String DEPLOYED_DDL =
            "CREATE TABLE `lootbeam_player` ( `id` INTEGER NOT NULL PRIMARY KEY, `uuid` TEXT(36)"
                    + " UNIQUE NOT NULL, `beams` INTEGER, `sounds` INTEGER, `updated_at` INTEGER )";

    @TempDir Path directory;

    private final UUID alice = UUID.fromString("effbf872-d214-4d27-a7cc-6fe357409be6");
    private final UUID bob = UUID.fromString("00000000-0000-4000-8000-000000000002");

    @Test
    void newInstallCreatesTheDeployedDdl() throws Exception {
        SqliteSource source = new SqliteSource(directory.resolve("data.db"));
        PrefsDatabase database = new PrefsDatabase(source);
        database.createTable();
        assertEquals(DEPLOYED_DDL, source.ddl(PrefsDatabase.TABLE));
    }

    @Test
    void readsTheDeployedRowAndUpsertsByUuid() throws Exception {
        SqliteSource source = new SqliteSource(directory.resolve("data.db"));
        source.execute(DEPLOYED_DDL);
        source.execute(
                "INSERT INTO `lootbeam_player` (`uuid`, `beams`, `sounds`, `updated_at`) VALUES ('"
                        + alice
                        + "', 1, 1, 1790183132697)");
        PrefsDatabase database = new PrefsDatabase(source);
        database.createTable();
        PrefsDatabase.Row row = database.load(alice);
        assertTrue(row.beams());
        assertTrue(row.sounds());
        assertNull(database.load(bob));

        database.upsert(alice, 0, 1, 5L);
        database.upsert(bob, 1, 0, 6L);
        assertFalse(database.load(alice).beams());
        assertTrue(database.load(alice).sounds());
        assertTrue(database.load(bob).beams());
        assertFalse(database.load(bob).sounds());
        try (Connection c = source.getConnection();
                Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT COUNT(*) FROM `lootbeam_player`")) {
            assertTrue(r.next());
            assertEquals(2, r.getInt(1));
        }
    }
}
