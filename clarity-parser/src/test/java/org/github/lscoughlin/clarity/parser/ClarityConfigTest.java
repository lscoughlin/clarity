package org.github.lscoughlin.clarity.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ClarityConfigTest {

    @Test
    void parsesDocumentedShape() {
        String yaml =
                """
                index:
                  my_docs:
                    index_path: /tmp/clarity/my_docs
                    description: " User guides and API comments. "
                    markdown:
                      - doc/**/*.md
                    asciidoc:
                      - docs/**/*.adoc
                    yaml:
                      - doc/**/*.yaml
                    source:
                      kind: [java, pascal, go, rust, swift]
                      include:
                        - src/main/java/**/*.java
                """;

        ClarityConfig config = ClarityConfig.parse(yaml);

        ClarityConfig.IndexConfig docs = config.index().get("my_docs");
        assertEquals("/tmp/clarity/my_docs", docs.indexPath());
        assertEquals("User guides and API comments.", docs.description());
        assertEquals(List.of("doc/**/*.md"), docs.markdown());
        assertEquals(List.of("docs/**/*.adoc"), docs.asciidoc());
        assertEquals(List.of("doc/**/*.yaml"), docs.yaml());
        assertEquals(List.of("java", "pascal", "go", "rust", "swift"), docs.source().kind());
        assertEquals(List.of("src/main/java/**/*.java"), docs.source().include());
    }

    @Test
    void missingListsDefaultToEmpty() {
        ClarityConfig config = ClarityConfig.parse("index:\n  tiny:\n    index_path: /tmp/x\n");

        ClarityConfig.IndexConfig tiny = config.index().get("tiny");
        assertNull(tiny.description());
        assertTrue(tiny.markdown().isEmpty());
        assertTrue(tiny.asciidoc().isEmpty());
        assertTrue(tiny.yaml().isEmpty());
    }

    @Test
    void asciidocRoundTripsThroughCanonicalConstructor() {
        ClarityConfig.IndexConfig index =
                new ClarityConfig.IndexConfig(
                        "/tmp/x",
                        List.of("doc/**/*.md"),
                        List.of("docs/**/*.adoc"),
                        List.of("data/**/*.yaml"),
                        null);

        assertEquals(List.of("docs/**/*.adoc"), index.asciidoc());
        assertEquals(
                index,
                new ClarityConfig.IndexConfig(
                        "/tmp/x",
                        List.of("doc/**/*.md"),
                        List.of("docs/**/*.adoc"),
                        List.of("data/**/*.yaml"),
                        null));
    }

    @Test
    void fourArgConstructorYieldsEmptyAsciidoc() {
        ClarityConfig.IndexConfig index =
                new ClarityConfig.IndexConfig(
                        "/tmp/x", List.of("doc/**/*.md"), List.of("data/**/*.yaml"), null);

        assertTrue(index.asciidoc().isEmpty());
        assertEquals(List.of("doc/**/*.md"), index.markdown());
        assertEquals(List.of("data/**/*.yaml"), index.yaml());
    }

    @Test
    void asciidocNullBecomesEmpty() {
        ClarityConfig.IndexConfig index =
                new ClarityConfig.IndexConfig("/tmp/x", null, null, null, null);

        assertTrue(index.asciidoc().isEmpty());
    }

    @Test
    void unknownKeysFailFast() {
        assertThrows(
                RuntimeException.class,
                () -> ClarityConfig.parse("index:\n  tiny:\n    index_path: /tmp/x\n    bogus_key: 1\n"));
    }

    @Test
    void daemonSectionParses() {
        ClarityConfig config =
                ClarityConfig.parse("index: {}\ndaemon:\n  lock_file: /tmp/x/daemon.lock\n");

        assertEquals("/tmp/x/daemon.lock", config.daemon().lockFile());
    }

    @Test
    void absentDaemonSectionDefaults() {
        ClarityConfig config = ClarityConfig.parse("index: {}\n");

        assertNotNull(config.daemon());
        assertNull(config.daemon().lockFile());
    }
}
