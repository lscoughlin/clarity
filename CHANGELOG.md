# Changelog

## 1.2.1

- Add an optional `description` field to each index in `.clarity/config.yaml`.
  The MCP `list_indexes` tool returns descriptions alongside index names
  and document counts so clients can choose which index to search.
- Bundle the CLI and daemon jars with the launcher in `clarity.zip`.

## 1.2.0

- Add AsciiDoc support: a new `asciidoc:` list of globs per index.
  Documents are chunked by `=` section with the same heading
  breadcrumb as Markdown. The title and header attributes become
  frontmatter metadata. Comments, block delimiters and attribute
  lines are stripped. `include::`, attribute substitution and
  conditionals are not resolved.
- Files indexed under `asciidoc:` use a distinct checksum, so moving
  a file between `markdown:` and `asciidoc:` re-parses it.

## 1.1.0

- Add `--idle-timeout=<duration>` to `clarity daemon`. Use seconds, or
  the suffix `s`, `m` or `h`. The value `0` never stops the daemon when
  idle. The default stays 10 minutes.
- Add the environment variable `CLARITY_DAEMON_IDLE_TIMEOUT`. The
  option wins over the variable. A bad value exits with status 2.
- Log `idle timeout disabled` at start when the timeout is 0. The
  `idle timeout reached` log line now includes the configured value.
- SIGTERM now stops the daemon cleanly: it finishes running queries,
  removes the socket file and exits with status 0.
- README: add an options table and a "Run as a sidecar" section.

## 1.0.0

- First release.
