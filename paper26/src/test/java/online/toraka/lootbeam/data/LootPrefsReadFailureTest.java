package online.toraka.lootbeam.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.itemloom.paper.beam.data.PrefsLoad;
import dev.itemloom.paper.beam.data.SqliteSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** User rule 2026-09-29 for {@code LootBeam/data.db}: failed reads are never saved over the row. */
class LootPrefsReadFailureTest {

    @TempDir Path directory;

    private final UUID alice = UUID.fromString("effbf872-d214-4d27-a7cc-6fe357409be6");
    private final UUID bob = UUID.fromString("00000000-0000-4000-8000-000000000002");

    @Test
    void notFoundFoundAndFailedAreThreeAnswers() throws Exception {
        SqliteSource source = new SqliteSource(directory.resolve("data.db"));
        PrefsDatabase database = new PrefsDatabase(source);
        database.createTable();

        PrefsLoad<PlayerPrefs> none = PrefsStore.attempt(database, alice);
        assertEquals(PrefsLoad.Outcome.NOT_FOUND, none.outcome());
        assertFalse(none.prefs().isReadOnly());
        assertTrue(none.prefs().getBeams());

        database.upsert(alice, 0, 1, 5L);
        PrefsLoad<PlayerPrefs> found = PrefsStore.attempt(database, alice);
        assertEquals(PrefsLoad.Outcome.FOUND, found.outcome());
        assertFalse(found.prefs().getBeams());
        assertTrue(found.prefs().getSounds());

        source.execute("ALTER TABLE lootbeam_player RENAME TO lootbeam_player_gone");
        PrefsLoad<PlayerPrefs> failed = PrefsStore.attempt(database, alice);
        assertEquals(PrefsLoad.Outcome.FAILED, failed.outcome());
        assertTrue(failed.prefs().isReadOnly());
        assertTrue(failed.prefs().getBeams(), "the stand-in shows the defaults");
        assertThrows(IllegalStateException.class, () -> failed.prefs().setBeams(false));
        assertThrows(IllegalStateException.class, () -> failed.prefs().setSounds(false));
    }

    @Test
    void readOnlyPrefsAreNeverSubmitted() throws Exception {
        Path file = directory.resolve("refuse.db");
        PrefsDatabase database = new PrefsDatabase(new SqliteSource(file));
        database.createTable();
        database.upsert(alice, 0, 0, 7L);

        AtomicInteger executed = new AtomicInteger();
        assertFalse(
                PrefsStore.submit(
                        task -> {
                            executed.incrementAndGet();
                            task.run();
                        },
                        database,
                        PlayerPrefs.unavailable(alice),
                        () -> {}));
        assertEquals(0, executed.get());
        assertEquals("0|0|7", row(file, alice));

        assertTrue(PrefsStore.submit(Runnable::run, database, PrefsStore.defaults(bob), () -> {}));
        assertEquals("0|0|7", row(file, alice));
        assertTrue(row(file, bob).startsWith("1|1|"));
    }

    /** beams|sounds|updated_at of {@code uuid}'s row. */
    private static String row(Path file, UUID uuid) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file);
                Statement s = c.createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT beams, sounds, updated_at FROM lootbeam_player WHERE uuid"
                                        + " = '"
                                        + uuid
                                        + "'")) {
            assertTrue(r.next());
            return r.getString(1) + "|" + r.getString(2) + "|" + r.getString(3);
        }
    }
}
