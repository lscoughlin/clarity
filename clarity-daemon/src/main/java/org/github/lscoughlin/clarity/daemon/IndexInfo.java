package org.github.lscoughlin.clarity.daemon;

/** Discovery metadata for one configured index. Its description may be absent. */
public record IndexInfo(int docs, String description) {}
