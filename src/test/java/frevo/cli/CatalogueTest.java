package frevo.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class CatalogueTest {

    /** Fails after a change of a component's settings or texts; the message says how to bring the document up to date. */
    @Test
    void theDocumentOfTheComponentsIsUpToDate() throws Exception {
        String stored = Files.readString(Path.of("docs/COMPONENTS.md")).replace("\r", "");
        assertEquals(Catalogue.markdown().strip(), stored.strip(),
                "run ./frevo list --markdown > docs/COMPONENTS.md (without FREVO_CLASSPATH)");
    }
}
