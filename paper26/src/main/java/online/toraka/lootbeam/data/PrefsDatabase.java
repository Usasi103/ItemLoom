package online.toraka.lootbeam.data;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import javax.sql.DataSource;

/**
 * The {@code lootbeam_player} table (in {@code plugins/LootBeam/data.db}) in plain JDBC. Every
 * statement is the one the TabooLib table DSL generated, so the standalone plugin's database is
 * read and written unchanged and a new install creates byte-identical DDL.
 */
public final class PrefsDatabase {

    public static final String TABLE = "lootbeam_player";

    static final String CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS `lootbeam_player` ( `id` INTEGER NOT NULL PRIMARY KEY,"
                    + " `uuid` TEXT(36) UNIQUE NOT NULL, `beams` INTEGER, `sounds` INTEGER,"
                    + " `updated_at` INTEGER )";
    static final String SELECT = "SELECT * FROM `lootbeam_player` WHERE `uuid` = ?";
    static final String UPDATE =
            "UPDATE `lootbeam_player` SET `beams` = ?, `sounds` = ?, `updated_at` = ? WHERE"
                    + " `uuid` = ?";
    static final String INSERT =
            "INSERT INTO `lootbeam_player` (`uuid`, `beams`, `sounds`, `updated_at`) VALUES (?, ?,"
                    + " ?, ?)";

    /** A stored row: the two switches. */
    public record Row(boolean beams, boolean sounds) {}

    private final DataSource source;

    public PrefsDatabase(DataSource source) {
        this.source = source;
    }

    /** {@code CREATE TABLE IF NOT EXISTS} (the old {@code createTable}). */
    public void createTable() throws SQLException {
        try (Connection c = source.getConnection();
                Statement s = c.createStatement()) {
            s.executeUpdate(CREATE_TABLE);
        }
    }

    /** The first row for {@code uuid}, or null when the player has none. */
    public Row load(UUID uuid) throws SQLException {
        try (Connection c = source.getConnection();
                PreparedStatement s = c.prepareStatement(SELECT)) {
            s.setObject(1, uuid.toString());
            try (ResultSet r = s.executeQuery()) {
                if (!r.next()) {
                    return null;
                }
                return new Row(r.getInt("beams") != 0, r.getInt("sounds") != 0);
            }
        }
    }

    /** Update-then-insert by {@code uuid}, as the DSL version did. */
    public void upsert(UUID uuid, int beams, int sounds, long now) throws SQLException {
        try (Connection c = source.getConnection()) {
            int updated;
            try (PreparedStatement s = c.prepareStatement(UPDATE)) {
                s.setObject(1, beams);
                s.setObject(2, sounds);
                s.setObject(3, now);
                s.setObject(4, uuid.toString());
                updated = s.executeUpdate();
            }
            if (updated > 0) {
                return;
            }
            try (PreparedStatement s = c.prepareStatement(INSERT)) {
                s.setObject(1, uuid.toString());
                s.setObject(2, beams);
                s.setObject(3, sounds);
                s.setObject(4, now);
                s.executeUpdate();
            }
        }
    }
}
