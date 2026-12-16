package com.rentaltracker.logging;

import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.util.logging.Formatter;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.StreamHandler;

//Writes records to a stream in UTF-8 and flushes after each one
final class FlushingStreamHandler extends StreamHandler {

    FlushingStreamHandler(OutputStream out, Formatter formatter, Level level) {
        super(out, formatter);
        setLevel(level);
        try {
            setEncoding("UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public synchronized void publish(LogRecord record) {
        super.publish(record);
        flush();
    }
}
