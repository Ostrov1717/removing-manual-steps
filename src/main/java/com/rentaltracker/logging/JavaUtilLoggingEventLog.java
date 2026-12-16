package com.rentaltracker.logging;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.*;

public final class JavaUtilLoggingEventLog implements EventLog, AutoCloseable {

    private final Logger logger;
    private final List<Handler> handlers;

    private JavaUtilLoggingEventLog(Level level, List<Handler> handlers) {
        this.logger = Logger.getAnonymousLogger();
        this.logger.setUseParentHandlers(false);
        this.logger.setLevel(level);
        this.handlers = List.copyOf(handlers);
        for (Handler handler : this.handlers) {
            this.logger.addHandler(handler);
        }
    }

    public static JavaUtilLoggingEventLog create(Level level, List<Handler> handlers) {
        return new JavaUtilLoggingEventLog(level, handlers);
    }

    public static JavaUtilLoggingEventLog forFile(Path file, Level consoleLevel) {
        List<Handler> handlers = new ArrayList<>();

        Handler console = new ConsoleHandler();
        console.setFormatter(new LogFormatter(false));
        console.setLevel(consoleLevel);
        handlers.add(console);

        String fileProblem = null;
        try {
            handlers.add(new FlushingStreamHandler(
                    Files.newOutputStream(file, StandardOpenOption.CREATE, StandardOpenOption.APPEND),
                    new LogFormatter(true), Level.INFO));
        } catch (IOException | RuntimeException e) {
            fileProblem = e.toString();
        }

        JavaUtilLoggingEventLog log = new JavaUtilLoggingEventLog(Level.INFO, handlers);
        if (fileProblem != null) {
            log.warn("log.file_unavailable", "path", file, "reason", fileProblem);
        }
        return log;
    }

    @Override
    public void info(String event, Object... context) {
        write(Level.INFO, event, null, context);
    }

    @Override
    public void warn(String event, Object... context) {
        write(Level.WARNING, event, null, context);
    }

    @Override
    public void error(String event, Throwable cause, Object... context) {
        write(Level.SEVERE, event, cause, context);
    }

    private void write(Level level, String event, Throwable cause, Object[] context) {
        if (!logger.isLoggable(level)) {
            return;
        }
        LogRecord record = new LogRecord(level, event);
        record.setParameters(new Object[]{toMap(context, cause)});
        record.setThrown(cause);
        logger.log(record);
    }

    // The order of the keys is preserved. An unpaired trailing key is not an error: logging must not fail.
    private static Map<String, Object> toMap(Object[] context, Throwable cause) {
        Map<String, Object> fields = new LinkedHashMap<>();
        if (context != null) {
            for (int i = 0; i < context.length; i += 2) {
                fields.put(String.valueOf(context[i]), i + 1 < context.length ? context[i + 1] : "<missing>");
            }
        }
        if (cause != null) {
            fields.put("exception", cause.getClass().getSimpleName());
            fields.put("detail", String.valueOf(cause.getMessage()));
        }
        return fields;
    }

    // Closes the handlers (flushes the file)
    @Override
    public void close() {
        for (Handler handler : handlers) {
            logger.removeHandler(handler);
            handler.close();
        }
    }
}
