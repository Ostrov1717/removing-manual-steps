package com.rentaltracker.logging;


//Application event log. Every record has an event name ("rental.created") and a context:
// a list of alternating key/value pairs ("rental_id", 42, "item_id", 7).
public interface EventLog {

    // A normal event: a key business action or an application lifecycle step.
    void info(String event, Object... context);

    // A recoverable problem: the operation was rejected and the application continues.
    void warn(String event, Object... context);

    // A failure: a database error or an unexpected exception.
    void error(String event, Throwable cause, Object... context);

    // Log that discards everything (null object): for tests and for code that has no logger yet.
    EventLog NOOP = new EventLog() {
        @Override
        public void info(String event, Object... context) {
        }

        @Override
        public void warn(String event, Object... context) {
        }

        @Override
        public void error(String event, Throwable cause, Object... context) {
        }
    };
}
