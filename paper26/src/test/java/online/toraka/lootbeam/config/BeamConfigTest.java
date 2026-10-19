package online.toraka.lootbeam.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

class BeamConfigTest {

    @Test
    void overrideIdsUseStarAsTheOnlyWildcardIgnoringCase() {
        Pattern art = BeamConfig.wildcardRegex("torakaarch:art_*");
        assertTrue(art.matcher("torakaarch:art_golden_mask").matches());
        assertTrue(art.matcher("TorakaArch:Art_X").matches());
        // The artifact table is not an artifact.
        assertFalse(art.matcher("torakaarch:artifact_table").matches());
        Pattern middle = BeamConfig.wildcardRegex("prism:hextech_*_ascended");
        assertTrue(middle.matcher("prism:hextech_sword_ascended").matches());
        assertFalse(middle.matcher("prism:hextech_sword").matches());
        // Regex metacharacters in the id stay literal.
        Pattern dotted = BeamConfig.wildcardRegex("ns:a.b");
        assertFalse(dotted.matcher("ns:axb").matches());
        assertTrue(
                BeamConfig.wildcardRegex("mineral_pack_v1:*")
                        .matcher("mineral_pack_v1:x")
                        .matches());
    }
}
