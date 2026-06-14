package com.expensetracker.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-logic tests for the CSV helper. No DB, no Jetty - just the parser
 * state machine and the quoting rules. These run in milliseconds.
 *
 * What we care about:
 *   - escape() only quotes when it has to (keeps files smaller and diff-able)
 *   - parseLine() handles embedded commas, doubled quotes, and trailing empty
 *   - escape -> parseLine round-trips for nasty inputs
 *   - unterminated quote is rejected (not silently swallowed)
 */
class CsvTest {

    @Test
    void escapePlainStringIsUnchanged() {
        assertEquals("hello",     Csv.escape("hello"));
        assertEquals("123.45",    Csv.escape("123.45"));
        assertEquals("",          Csv.escape(""));
        assertEquals("",          Csv.escape(null));
    }

    @Test
    void escapeQuotesWhenSpecialCharsPresent() {
        // comma -> wrap in quotes
        assertEquals("\"a,b\"",       Csv.escape("a,b"));
        // existing quote -> wrap AND double the quote
        assertEquals("\"she said \"\"hi\"\"\"", Csv.escape("she said \"hi\""));
        // newline -> wrap (CSV readers split on raw newlines otherwise)
        assertEquals("\"line1\nline2\"", Csv.escape("line1\nline2"));
        // carriage return -> wrap
        assertEquals("\"a\rb\"",      Csv.escape("a\rb"));
    }

    @Test
    void parseSimpleLine() {
        List<String> cells = Csv.parseLine("a,b,c");
        assertEquals(List.of("a", "b", "c"), cells);
    }

    @Test
    void parseHandlesEmbeddedCommaInsideQuotes() {
        List<String> cells = Csv.parseLine("\"a,b\",c");
        assertEquals(List.of("a,b", "c"), cells);
    }

    @Test
    void parseHandlesDoubledQuoteAsEscape() {
        List<String> cells = Csv.parseLine("\"she said \"\"hi\"\"\",ok");
        assertEquals(List.of("she said \"hi\"", "ok"), cells);
    }

    @Test
    void parseAllowsTrailingEmptyCell() {
        List<String> cells = Csv.parseLine("a,b,");
        assertEquals(List.of("a", "b", ""), cells);
    }

    @Test
    void parseRejectsUnterminatedQuote() {
        // "foo,bar  -> opening quote never closes
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> Csv.parseLine("\"foo,bar"));
        assertNotNull(ex.getMessage());
    }

    @Test
    void escapeThenParseRoundTrips() {
        // Field values that would tear an unaware parser to pieces.
        String[] nasty = {
                "plain",
                "with, comma",
                "with \"quote\"",
                "with\nnewline",
                "",
                "trailing space "
        };
        // Build "a,b,c..." then re-parse and confirm we got the originals.
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < nasty.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(Csv.escape(nasty[i]));
        }
        List<String> back = Csv.parseLine(sb.toString());
        assertEquals(nasty.length, back.size());
        for (int i = 0; i < nasty.length; i++) {
            assertEquals(nasty[i], back.get(i), "field " + i);
        }
    }
}
