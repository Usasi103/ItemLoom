package dev.itemloom.paper.beam.config;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class ReloadValuesTest {
    @Test
    void acceptedStringsAreUsedInsteadOfGetterDefaults() {
        var yaml = new YamlConfiguration();
        yaml.set("enabled", "false");
        yaml.set("distance", "64.5");
        yaml.set("ticks", "12");
        assertFalse(ReloadValues.bool(null, yaml, "enabled", true));
        assertEquals(64.5, ReloadValues.decimal(null, yaml, "distance", 32));
        assertEquals(12, ReloadValues.integer(null, yaml, "ticks", 10));
        yaml.set("enabled", 0);
        assertFalse(ReloadValues.bool(null, yaml, "enabled", true));
    }
}
