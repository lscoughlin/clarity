package org.github.lscoughlin.clarity.parser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits an AsciiDoc document into one {@link Chunk} per {@code =}
 * section, mirroring {@link MarkdownChunker}. This is a line-based
 * chunker, not a renderer: it keeps section structure and readable
 * text, strips comments, block delimiters and attribute entries, and
 * exposes the document header (title plus attribute entries) as the
 * {@code frontmatter} map carried by every chunk. Never throws on
 * malformed input; an unclosed block simply runs to end of file.
 */
public final class AsciiDocChunker {

    private static final Pattern FENCE = Pattern.compile("^(-{4,}|\\.{4,})$");
    private static final Pattern DELIMITER =
            Pattern.compile("^(={4,}|\\*{4,}|_{4,}|\\+{4,}|--|\\|===)$");
    private static final Pattern HEADING = Pattern.compile("^(={1,6}) +(\\S.*)$");
    private static final Pattern ANCHOR = Pattern.compile("^\\[\\[.*\\]\\]$");
    private static final Pattern BLOCK_ATTRIBUTE = Pattern.compile("^\\[.*\\]$");
    private static final Pattern BLOCK_TITLE = Pattern.compile("^\\.(?=\\S)(?!\\.)");
    private static final Pattern ATTRIBUTE = Pattern.compile("^:(!?)([^:\\s]+?)(!?):(\\s.*)?$");
    private static final Pattern MACRO = Pattern.compile("^([a-z]+)::(\\S*)\\[(.*)\\]$");

    private static final Pattern LINK_MACRO =
            Pattern.compile("(?:link|xref):(\\S+?)\\[([^\\]]*)\\]");
    private static final Pattern URL_MACRO = Pattern.compile("(https?://\\S+?)\\[([^\\]]*)\\]");
    private static final Pattern XREF = Pattern.compile("<<([^,>]+)(?:,([^>]*))?>>");
    private static final Pattern INLINE_ANCHOR = Pattern.compile("\\[\\[[^\\]]*\\]\\]");
    private static final Pattern EMPHASIS =
            Pattern.compile("(?<![\\w*_`])([*_`])(\\S(?:.*?\\S)?)\\1(?![\\w*_`])");
    private static final Pattern WHITESPACE_RUN = Pattern.compile("\\s+");

    private AsciiDocChunker() {}

    public static List<Chunk> chunk(String sourcePath, String content) {
        var lines = content.lines().toList();
        var header = parseHeader(lines);

        var sections = new ArrayList<Section>();
        var headingStack = new ArrayList<String>();
        var levels = new ArrayList<Integer>();
        var blockStack = new ArrayList<String>();
        var section = new Section(List.of(), 1);
        sections.add(section);
        String fence = null;
        var inComment = false;

        for (var i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            var lineNo = i + 1;
            if (header.consumed().contains(i)) {
                continue;
            }
            // Rules apply top to bottom; the first match wins.
            if (inComment) {
                if (line.equals("////")) {
                    inComment = false;
                }
                continue;
            }
            if (fence != null) {
                if (line.equals(fence)) {
                    fence = null;
                } else {
                    section.lines.add(line);
                }
                continue;
            }
            if (line.equals("////")) {
                inComment = true;
                continue;
            }
            if (line.startsWith("//")) {
                continue;
            }
            if (FENCE.matcher(line).matches()) {
                fence = line;
                continue;
            }
            if (DELIMITER.matcher(line).matches()) {
                // Tracked for structure only; content inside is ordinary body text.
                if (!blockStack.isEmpty() && blockStack.getLast().equals(line)) {
                    blockStack.removeLast();
                } else {
                    blockStack.add(line);
                }
                continue;
            }
            var heading = HEADING.matcher(line);
            if (heading.matches()) {
                var level = heading.group(1).length();
                while (!levels.isEmpty() && levels.getLast() >= level) {
                    levels.removeLast();
                    headingStack.removeLast();
                }
                levels.add(level);
                headingStack.add(heading.group(2).strip());
                section = new Section(List.copyOf(headingStack), lineNo);
                sections.add(section);
                continue;
            }
            if (ANCHOR.matcher(line).matches() || BLOCK_ATTRIBUTE.matcher(line).matches()) {
                continue;
            }
            if (BLOCK_TITLE.matcher(line).find()) {
                section.lines.add(cleanup(line.substring(1)));
                continue;
            }
            if (ATTRIBUTE.matcher(line).matches()) {
                // Header attributes were collected by parseHeader; others are dropped.
                continue;
            }
            var macro = MACRO.matcher(line);
            if (macro.matches()) {
                var brackets = macro.group(3);
                if ("image".equals(macro.group(1)) && !brackets.isEmpty()) {
                    var alt = brackets.split(",", 2)[0].strip();
                    if (!alt.isEmpty()) {
                        section.lines.add(cleanup(alt));
                    }
                }
                continue;
            }
            section.lines.add(cleanup(line));
        }

        var chunks = new ArrayList<Chunk>();
        for (var s : sections) {
            var text = render(s.lines);
            if (s.headingPath.isEmpty() && text.isEmpty()) {
                continue;
            }
            chunks.add(
                    new Chunk(sourcePath, s.headingPath, text, s.startLine, header.frontmatter()));
        }
        return chunks;
    }

    /**
     * Scans the document header: optional blank and comment lines, then
     * attribute entries and an optional {@code = Title}, then (directly
     * after the title) an author and revision line and attribute entries
     * up to the first blank line. Prose before the title ends the search
     * without a title. Returns the derived frontmatter map and the indexes
     * of author/revision lines, which are dropped from body text.
     */
    private static Header parseHeader(List<String> lines) {
        var attributes = new ArrayList<Attribute>();
        var consumed = new HashSet<Integer>();
        String title = null;
        var n = lines.size();

        var i = 0;
        var titleIndex = -1;
        while (i < n) {
            var line = lines.get(i);
            var attribute = parseAttribute(line);
            if (line.isBlank()) {
                i++;
            } else if (line.equals("////")) {
                i = skipBlockComment(lines, i);
            } else if (line.startsWith("//")) {
                i++;
            } else if (attribute != null) {
                attributes.add(attribute);
                i++;
            } else {
                var heading = HEADING.matcher(line);
                if (heading.matches() && heading.group(1).length() == 1) {
                    titleIndex = i;
                    title = heading.group(2).strip();
                }
                break;
            }
        }

        if (titleIndex >= 0) {
            var j = titleIndex + 1;
            if (j < n && !isStructural(lines.get(j))) {
                consumed.add(j);
                j++;
                if (j < n && !isStructural(lines.get(j))) {
                    consumed.add(j);
                    j++;
                }
            }
            while (j < n && !lines.get(j).isBlank()) {
                var attribute = parseAttribute(lines.get(j));
                if (attribute == null) {
                    break;
                }
                attributes.add(attribute);
                j++;
            }
        }

        var frontmatter = new LinkedHashMap<String, Object>();
        if (title != null) {
            frontmatter.put("title", title);
        }
        for (var attribute : attributes) {
            if (!attribute.unset()) {
                frontmatter.put(attribute.name(), attribute.value());
            }
        }
        // Map.copyOf would lose the file order that the golden test pins.
        return new Header(Collections.unmodifiableMap(frontmatter), consumed);
    }

    /** True for lines that can never be an author or revision line. */
    private static boolean isStructural(String line) {
        return line.isBlank()
                || line.startsWith("//")
                || ATTRIBUTE.matcher(line).matches()
                || FENCE.matcher(line).matches()
                || DELIMITER.matcher(line).matches()
                || HEADING.matcher(line).matches()
                || ANCHOR.matcher(line).matches()
                || BLOCK_ATTRIBUTE.matcher(line).matches();
    }

    /** Returns the index just past the closing {@code ////}, or the line count if unclosed. */
    private static int skipBlockComment(List<String> lines, int open) {
        for (var k = open + 1; k < lines.size(); k++) {
            if (lines.get(k).equals("////")) {
                return k + 1;
            }
        }
        return lines.size();
    }

    private static Attribute parseAttribute(String line) {
        Matcher m = ATTRIBUTE.matcher(line);
        if (!m.matches()) {
            return null;
        }
        var unset = !m.group(1).isEmpty() || !m.group(3).isEmpty();
        var value = m.group(4) == null ? "" : m.group(4).strip();
        return new Attribute(m.group(2), value, unset);
    }

    /** Applies the inline cleanup rules, in contract order. */
    private static String cleanup(String line) {
        var text = line;
        if (text.startsWith("|")) {
            text = WHITESPACE_RUN.matcher(text.replace('|', ' ')).replaceAll(" ").strip();
        }
        text = replace(LINK_MACRO, text, m -> preferText(m.group(2), m.group(1)));
        text = replace(URL_MACRO, text, m -> preferText(m.group(2), m.group(1)));
        text = replace(XREF, text, m -> preferText(m.group(2), m.group(1)));
        text = INLINE_ANCHOR.matcher(text).replaceAll("");
        text = replace(EMPHASIS, text, m -> m.group(2));
        return text.stripTrailing();
    }

    private static String preferText(String text, String fallback) {
        return text == null || text.isEmpty() ? fallback : text;
    }

    private static String replace(Pattern pattern, String text, Function<Matcher, String> fn) {
        var m = pattern.matcher(text);
        var out = new StringBuilder();
        var last = 0;
        while (m.find()) {
            out.append(text, last, m.start());
            out.append(fn.apply(m));
            last = m.end();
        }
        out.append(text, last, text.length());
        return out.toString();
    }

    /** Joins kept lines, collapses blank runs to one blank line, and trims the ends. */
    private static String render(List<String> lines) {
        var kept = new ArrayList<String>();
        for (var line : lines) {
            var blank = line.isBlank();
            if (blank && !kept.isEmpty() && kept.getLast().isEmpty()) {
                continue;
            }
            kept.add(blank ? "" : line);
        }
        return String.join("\n", kept).strip();
    }

    private static final class Section {
        final List<String> headingPath;
        final int startLine;
        final List<String> lines = new ArrayList<>();

        Section(List<String> headingPath, int startLine) {
            this.headingPath = headingPath;
            this.startLine = startLine;
        }
    }

    private record Attribute(String name, String value, boolean unset) {}

    private record Header(Map<String, Object> frontmatter, Set<Integer> consumed) {}
}
