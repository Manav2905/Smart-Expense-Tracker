package com.expensetracker.util;

import java.util.ArrayList;
import java.util.List;

/**
 * Tiny CSV helpers (RFC 4180 subset) so we don't pull in a dependency just for
 * an export/import button.
 *
 * Supports:
 *   - fields containing commas, double quotes, or CR/LF (export wraps them in
 *     double quotes; embedded quotes are doubled)
 *   - lines split on a single LF or CRLF
 *   - parsing: quoted fields with embedded commas and escaped quotes ("")
 *
 * Does NOT support multi-line cell values on import (each input line is one
 * record). That's fine for this app's well-formed exports and typical
 * spreadsheet-saved CSVs.
 */
public final class Csv {

    private Csv() {}

    /** Escape one value for inclusion as a CSV field. */
    public static String escape(String raw) {
        if (raw == null) return "";
        boolean needsQuotes =
                raw.indexOf(',')  >= 0 ||
                raw.indexOf('"')  >= 0 ||
                raw.indexOf('\n') >= 0 ||
                raw.indexOf('\r') >= 0;
        if (!needsQuotes) return raw;
        return "\"" + raw.replace("\"", "\"\"") + "\"";
    }

    /**
     * Parse one CSV line into its fields. Whitespace is preserved.
     * Throws IllegalArgumentException on malformed input (e.g. unbalanced quotes).
     */
    public static List<String> parseLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        int i = 0;
        while (i < line.length()) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    // Doubled quote inside a quoted field -> literal ".
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        field.append('"');
                        i += 2;
                    } else {
                        inQuotes = false;
                        i++;
                    }
                } else {
                    field.append(c);
                    i++;
                }
            } else {
                if (c == ',') {
                    out.add(field.toString());
                    field.setLength(0);
                    i++;
                } else if (c == '"' && field.length() == 0) {
                    // Quotes are only special at the start of a field.
                    inQuotes = true;
                    i++;
                } else {
                    field.append(c);
                    i++;
                }
            }
        }
        if (inQuotes) {
            throw new IllegalArgumentException("Unterminated quoted field");
        }
        out.add(field.toString());
        return out;
    }
}
