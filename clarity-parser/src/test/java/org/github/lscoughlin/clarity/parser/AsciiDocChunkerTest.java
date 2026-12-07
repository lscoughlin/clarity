package org.github.lscoughlin.clarity.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AsciiDocChunkerTest {

    private static final String PATH = "docs/guide.adoc";

    @Test
    void goldenDocumentChunksSectionsHeaderAndInlineCleanup() {
        String doc =
                """
                :toc: left
                = Guide
                Ada Lovelace
                :tags: search, index
                :status: draft

                Intro with a link:https://x.test[site].

                == Setup
                // a comment
                [source,bash]
                ----
                = not a heading
                mvn verify
                ----

                === Details
                *Bold* text and <<setup,the setup>>.

                == Empty

                == Table
                |===
                | a | b
                |===
                """;

        Map<String, Object> expectedFrontmatter = new LinkedHashMap<>();
        expectedFrontmatter.put("title", "Guide");
        expectedFrontmatter.put("toc", "left");
        expectedFrontmatter.put("tags", "search, index");
        expectedFrontmatter.put("status", "draft");

        List<Chunk> chunks = AsciiDocChunker.chunk(PATH, doc);

        assertEquals(5, chunks.size());
        assertChunk(
                chunks.get(0), List.of("Guide"), "Intro with a site.", 2, expectedFrontmatter);
        assertChunk(
                chunks.get(1),
                List.of("Guide", "Setup"),
                "= not a heading\nmvn verify",
                9,
                expectedFrontmatter);
        assertChunk(
                chunks.get(2),
                List.of("Guide", "Setup", "Details"),
                "Bold text and the setup.",
                17,
                expectedFrontmatter);
        assertChunk(chunks.get(3), List.of("Guide", "Empty"), "", 20, expectedFrontmatter);
        assertChunk(chunks.get(4), List.of("Guide", "Table"), "a b", 22, expectedFrontmatter);
    }

    @Test
    void preHeadingProseIsOneLeadingChunk() {
        String doc = "Intro line.\n\n== Usage\nBody.\n";

        List<Chunk> chunks = AsciiDocChunker.chunk(PATH, doc);

        assertEquals(2, chunks.size());
        assertChunk(chunks.get(0), List.of(), "Intro line.", 1, Map.of());
        assertChunk(chunks.get(1), List.of("Usage"), "Body.", 3, Map.of());
    }

    @Test
    void noHeaderMeansEmptyFrontmatter() {
        String doc = "No header here.\n\n== Section\nText.\n";

        List<Chunk> chunks = AsciiDocChunker.chunk(PATH, doc);

        assertTrue(chunks.stream().allMatch(c -> c.frontmatter().isEmpty()));
    }

    @Test
    void blockCommentIsDropped() {
        String doc = "= T\n////\n== Hidden\nsecret\n////\nVisible.\n";

        List<Chunk> chunks = AsciiDocChunker.chunk(PATH, doc);

        assertEquals(1, chunks.size());
        assertChunk(chunks.get(0), List.of("T"), "Visible.", 1, Map.of("title", "T"));
    }

    @Test
    void unclosedListingBlockKeepsRestAsBody() {
        String doc = "= T\n== S\n----\n== not heading\nmore\n";

        List<Chunk> chunks = AsciiDocChunker.chunk(PATH, doc);

        assertEquals(2, chunks.size());
        assertChunk(chunks.get(1), List.of("T", "S"), "== not heading\nmore", 2, Map.of("title", "T"));
    }

    @Test
    void unclosedDelimitedBlockIsNotAnError() {
        String doc = "= T\n== S\n====\nInside.\n";

        List<Chunk> chunks = AsciiDocChunker.chunk(PATH, doc);

        assertEquals(2, chunks.size());
        assertEquals("Inside.", chunks.get(1).text());
    }

    @Test
    void unsetAttributeFormsAreIgnored() {
        String doc = "= T\n:draft!:\n:!old: x\n:kept: yes\n\nBody.\n";

        List<Chunk> chunks = AsciiDocChunker.chunk(PATH, doc);

        assertEquals(List.of("title", "kept"), List.copyOf(chunks.get(0).frontmatter().keySet()));
        assertEquals("yes", chunks.get(0).frontmatter().get("kept"));
    }

    @Test
    void explicitTitleAttributeOverridesDerivedTitle() {
        String doc = "= Derived\n:title: Explicit\n\nBody.\n";

        List<Chunk> chunks = AsciiDocChunker.chunk(PATH, doc);

        assertEquals(List.of("Derived"), chunks.get(0).headingPath());
        assertEquals("Explicit", chunks.get(0).frontmatter().get("title"));
    }

    @Test
    void imageMacroEmitsAltTextAndOtherMacrosAreDropped() {
        String doc = "= T\n\nimage::a.png[Alt text,300]\ninclude::part.adoc[]\nifdef::env[]\n";

        List<Chunk> chunks = AsciiDocChunker.chunk(PATH, doc);

        assertEquals(1, chunks.size());
        assertEquals("Alt text", chunks.get(0).text());
    }

    @Test
    void crlfInputIsSplitLikeLf() {
        String doc = "= T\r\n== S\r\nBody.\r\n";

        List<Chunk> chunks = AsciiDocChunker.chunk(PATH, doc);

        assertEquals(2, chunks.size());
        assertEquals("", chunks.get(0).text());
        assertChunk(chunks.get(1), List.of("T", "S"), "Body.", 2, Map.of("title", "T"));
    }

    @Test
    void emptyFileYieldsNoChunks() {
        assertEquals(List.of(), AsciiDocChunker.chunk(PATH, ""));
    }

    @Test
    void chunkingIsDeterministic() {
        String doc = "= T\n:a: 1\n== S\nBody *x*.\n";

        assertEquals(
                new ArrayList<>(AsciiDocChunker.chunk(PATH, doc)),
                new ArrayList<>(AsciiDocChunker.chunk(PATH, doc)));
    }

    private static void assertChunk(
            Chunk chunk,
            List<String> headingPath,
            String text,
            int startLine,
            Map<String, Object> frontmatter) {
        assertEquals(PATH, chunk.sourcePath());
        assertEquals(headingPath, chunk.headingPath());
        assertEquals(text, chunk.text());
        assertEquals(startLine, chunk.startLine());
        assertEquals(List.copyOf(frontmatter.keySet()), List.copyOf(chunk.frontmatter().keySet()));
        assertEquals(frontmatter, chunk.frontmatter());
    }
}
