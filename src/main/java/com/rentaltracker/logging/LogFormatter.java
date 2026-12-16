package com.rentaltracker.logging;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.logging.Formatter;
import java.util.logging.Level;
import java.util.logging.LogRecord;

// Formats a record as one line:
// 2026-03-15T02:14:08Z | INFO | rental.created | rental_id=42 item_id=7 renter_id=3
public final class LogFormatter extends Formatter {

    private final boolean stackTraces;

    // param stackTraces whether to append the stack trace of the exception after the line
    // (useful in the file, but clutters the console with the menu)
    public LogFormatter(boolean stackTraces) {
        this.stackTraces = stackTraces;
    }

    @Override
    public String format(LogRecord record) {
        StringBuilder line = new StringBuilder(128);
        line.append(DateTimeFormatter.ISO_INSTANT.format(record.getInstant().truncatedTo(ChronoUnit.SECONDS)))
                .append(" | ").append(levelName(record.getLevel()))
                .append(" | ").append(record.getMessage());

        Object[] parameters = record.getParameters();
        if (parameters != null && parameters.length == 1
                && parameters[0] instanceof Map<?, ?> context && !context.isEmpty()) {
            line.append(" | ");
            boolean first = true;
            for (Map.Entry<?, ?> entry : context.entrySet()) {
                if (!first) {
                    line.append(' ');
                }
                first = false;
                line.append(entry.getKey()).append('=').append(value(entry.getValue()));
            }
        }
        line.append(System.lineSeparator());

        if (stackTraces && record.getThrown() != null) {
            StringWriter trace = new StringWriter();
            record.getThrown().printStackTrace(new PrintWriter(trace));
            line.append(trace);
        }
        return line.toString();
    }

    // Java's levels are named SEVERE / WARNING; the format uses the usual ERROR / WARN.
    static String levelName(Level level) {
        if (level == Level.SEVERE) {
            return "ERROR";
        }
        if (level == Level.WARNING) {
            return "WARN";
        }
        return level.getName();
    }

    static String value(Object value) {
        String text = String.valueOf(value);
        if (!needsQuotes(text)) {
            return text;
        }
        StringBuilder quoted = new StringBuilder(text.length() + 2).append('"');
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> quoted.append("\\\"");
                case '\\' -> quoted.append("\\\\");
                case '\n' -> quoted.append("\\n");
                case '\r' -> quoted.append("\\r");
                case '\t' -> quoted.append("\\t");
                default -> quoted.append(c);
            }
        }
        return quoted.append('"').toString();
    }

    private static boolean needsQuotes(String text) {
        if (text.isEmpty()) {
            return true;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || c == '"' || c == '=' || Character.isISOControl(c)) {
                return true;
            }
        }
        return false;
    }
}
