package com.rentaltracker.logging;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// A test double: remembers the records instead of writing them, so that tests can check what was logged.
public final class RecordingLog implements EventLog {

    public record Entry(String level, String event, Map<String, Object> context) {
    }

    private final List<Entry> entries = new ArrayList<>();

    public List<Entry> entries() {
        return entries;
    }

    public List<Entry> byEvent(String event) {
        return entries.stream().filter(e -> e.event().equals(event)).toList();
    }

    @Override
    public void info(String event, Object... context) {
        add("INFO", event, null, context);
    }

    @Override
    public void warn(String event, Object... context) {
        add("WARN", event, null, context);
    }

    @Override
    public void error(String event, Throwable cause, Object... context) {
        add("ERROR", event, cause, context);
    }

    private void add(String level, String event, Throwable cause, Object[] context) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < context.length; i += 2) {
            map.put(String.valueOf(context[i]), context[i + 1]);
        }
        if (cause != null) {
            map.put("exception", cause.getClass().getSimpleName());
            map.put("detail", String.valueOf(cause.getMessage()));
        }
        entries.add(new Entry(level, event, map));
    }
}
