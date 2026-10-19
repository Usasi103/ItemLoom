package dev.keystone.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import dev.keystone.Keystone;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.sql.DataSource;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * HikariCP pools for the two backends the plugins support.
 *
 * <p>Mirrors what TabooLib's database module did, so an existing server keeps the same connection
 * behaviour:
 *
 * <ul>
 *   <li>SQLite: {@code jdbc:sqlite:<file>?journal_mode=WAL&busy_timeout=5000&synchronous=NORMAL}.
 *   <li>MySQL: {@code host/port/user/password/database} from the given section, plus TabooLib's
 *       default URL flags. A {@code flags} list in the section (which TabooLib ignored) is merged
 *       over the defaults, key by key.
 *   <li>Pool settings come from {@code plugins/<Name>/datasource.yml} when TabooLib left one
 *       there, otherwise from the defaults that file shipped with. The file is never created.
 * </ul>
 *
 * <p>The SQLite and MySQL drivers are provided by the Paper server itself. Pools are returned as
 * {@link DataSource}; close them with {@link #close}.
 */
public final class DataSources {

    private DataSources() {}

    private static Map<String, String> defaultMysqlFlags() {
        Map<String, String> flags = new LinkedHashMap<>();
        flags.put("characterEncoding", "utf-8");
        flags.put("useSSL", "false");
        flags.put("allowPublicKeyRetrieval", "true");
        flags.put("useUnicode", "true");
        flags.put("connectionCollation", "utf8mb4_unicode_ci");
        return flags;
    }

    /**
     * A pool for {@code storage.type}: {@code sqlite} (at {@code sqliteFile}) or {@code mysql}
     * (from the {@code mysql} child of {@code storage}). Throws for any other type.
     */
    public static DataSource fromStorageSection(ConfigurationSection storage, File sqliteFile) {
        String type =
                storage == null
                        ? "sqlite"
                        : storage.getString("type", "sqlite").toLowerCase(Locale.ROOT);
        return switch (type) {
            case "sqlite" -> sqlite(sqliteFile);
            case "mysql" -> mysql(storage.getConfigurationSection("mysql"));
            default ->
                    throw new IllegalStateException("storage.type 只能为 sqlite / mysql，当前为 " + type);
        };
    }

    public static DataSource sqlite(File file) {
        File parent = file.getAbsoluteFile().getParentFile();
        if (parent != null) {
            parent.mkdirs();
        }
        HikariConfig config = baseConfig();
        config.setJdbcUrl(
                "jdbc:sqlite:"
                        + file.getPath()
                        + "?journal_mode=WAL&busy_timeout=5000&synchronous=NORMAL");
        config.setDriverClassName("org.sqlite.JDBC");
        config.setPoolName(Keystone.name() + "-SQLite");
        return new HikariDataSource(config);
    }

    public static DataSource mysql(ConfigurationSection section) {
        String host = section == null ? "localhost" : section.getString("host", "localhost");
        String port = section == null ? "3306" : section.getString("port", "3306");
        String database = section == null ? "test" : section.getString("database", "test");
        Map<String, String> flags = defaultMysqlFlags();
        if (section != null) {
            for (String flag : section.getStringList("flags")) {
                int index = flag.indexOf('=');
                if (index > 0) {
                    flags.put(flag.substring(0, index).trim(), flag.substring(index + 1).trim());
                }
            }
        }
        StringBuilder query = new StringBuilder();
        for (Map.Entry<String, String> entry : flags.entrySet()) {
            if (!query.isEmpty()) {
                query.append('&');
            }
            query.append(entry.getKey()).append('=').append(entry.getValue());
        }
        YamlConfiguration settings = settings();
        HikariConfig config = baseConfig();
        config.setJdbcUrl(
                "jdbc:mysql://"
                        + host
                        + ":"
                        + port
                        + "/"
                        + database
                        + (query.isEmpty() ? "" : "?" + query));
        config.setUsername(section == null ? "root" : section.getString("user", "root"));
        config.setPassword(section == null ? "root" : section.getString("password", "root"));
        config.setDriverClassName(
                settings.getString("DefaultSettings.DriverClassName", "com.mysql.cj.jdbc.Driver"));
        config.setPoolName(Keystone.name() + "-MySQL");
        if (!settings.isConfigurationSection("DefaultSettings.DataSourceProperty")) {
            // The statement-cache defaults TabooLib's datasource.yml shipped with.
            config.addDataSourceProperty("prepStmtCacheSize", "250");
            config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
            config.addDataSourceProperty("cachePrepStmts", "true");
            config.addDataSourceProperty("useServerPrepStmts", "true");
        }
        return new HikariDataSource(config);
    }

    /** Closes a pool returned by this class (or any {@link AutoCloseable} data source). */
    public static void close(DataSource source) throws Exception {
        if (source instanceof AutoCloseable closeable) {
            closeable.close();
        }
    }

    private static YamlConfiguration settings() {
        File file = new File(Keystone.dataFolder(), "datasource.yml");
        return file.isFile() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
    }

    private static HikariConfig baseConfig() {
        YamlConfiguration settings = settings();
        HikariConfig config = new HikariConfig();
        config.setAutoCommit(settings.getBoolean("DefaultSettings.AutoCommit", true));
        config.setMinimumIdle(settings.getInt("DefaultSettings.MinimumIdle", 10));
        config.setMaximumPoolSize(settings.getInt("DefaultSettings.MaximumPoolSize", 10));
        config.setValidationTimeout(settings.getLong("DefaultSettings.ValidationTimeout", 5000));
        config.setConnectionTimeout(settings.getLong("DefaultSettings.ConnectionTimeout", 30000));
        config.setIdleTimeout(settings.getLong("DefaultSettings.IdleTimeout", 600000));
        config.setMaxLifetime(settings.getLong("DefaultSettings.MaxLifetime", 1800000));
        config.setKeepaliveTime(settings.getLong("DefaultSettings.KeepaliveTime", 300000));
        String testQuery = settings.getString("DefaultSettings.ConnectionTestQuery");
        if (testQuery != null) {
            config.setConnectionTestQuery(testQuery);
        }
        ConfigurationSection properties =
                settings.getConfigurationSection("DefaultSettings.DataSourceProperty");
        if (properties != null) {
            for (String key : properties.getKeys(false)) {
                config.addDataSourceProperty(key, properties.getString(key));
            }
        }
        return config;
    }
}
