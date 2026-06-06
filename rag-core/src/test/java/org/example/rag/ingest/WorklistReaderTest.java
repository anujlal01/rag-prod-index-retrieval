package org.example.rag.ingest;

import org.example.rag.model.IngestItem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies worklist parsing: locators, optional tenant column, and skipping blanks/comments. */
class WorklistReaderTest {

    @Test
    void test_read_parsesLocatorsAndTenant(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("worklist.txt");
        Files.writeString(f, "/data/a.md\n/data/b.md\tacme\n");

        List<IngestItem> items = WorklistReader.read(f);

        assertEquals(2, items.size());
        assertEquals("/data/a.md", items.get(0).locator());
        assertNull(items.get(0).tenant());           // no tenant column
        assertEquals("acme", items.get(1).tenant());  // tab-separated tenant parsed
    }

    @Test
    void test_read_skipsBlankAndCommentLines(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("worklist.txt");
        Files.writeString(f, "# a comment\n\n/data/only.md\n   \n");

        List<IngestItem> items = WorklistReader.read(f);

        assertEquals(1, items.size());
        assertEquals("/data/only.md", items.get(0).locator());
    }

    @Test
    void test_read_emptyFileYieldsNoItems(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("empty.txt");
        Files.writeString(f, "");
        assertTrue(WorklistReader.read(f).isEmpty());
    }
}
