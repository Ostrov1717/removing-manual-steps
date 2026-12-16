package com.rentaltracker.transport;

import java.util.NoSuchElementException;

// The input has ended: the user pressed Ctrl+D or closed the pipe. There is nothing more to ask, the application ends.
public class InputClosedException extends NoSuchElementException {

    public InputClosedException() {
        super("input closed");
    }
}
