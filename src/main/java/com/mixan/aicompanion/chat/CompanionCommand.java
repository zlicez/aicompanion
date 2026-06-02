package com.mixan.aicompanion.chat;

import java.util.Locale;
import java.util.Map;

/**
 * One command the companion decided to perform, parsed from the LLM reply. A flat verb plus a small
 * bag of string arguments (e.g. {@code target}, {@code block}, {@code item}, {@code count}, {@code name}).
 * Kept intentionally flat and string-typed so a local 7B can produce it reliably; the server validates
 * every argument.
 */
public record CompanionCommand(String verb, Map<String, String> args) {

    /** Argument value, or empty string if absent. */
    public String arg(String key) {
        String v = args.get(key);
        return v == null ? "" : v.trim();
    }

    /** Integer argument, or {@code def} if absent/unparseable. */
    public int intArg(String key, int def) {
        String v = arg(key);
        if (v.isEmpty()) {
            return def;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** First non-empty argument among the given keys, or empty string. */
    public String firstArg(String... keys) {
        for (String k : keys) {
            String v = arg(k);
            if (!v.isEmpty()) {
                return v;
            }
        }
        return "";
    }

    /** Normalized (lowercased, trimmed) verb; "none" if blank. */
    public String normalizedVerb() {
        String v = verb == null ? "" : verb.trim().toLowerCase(Locale.ROOT);
        return v.isEmpty() ? "none" : v;
    }
}
