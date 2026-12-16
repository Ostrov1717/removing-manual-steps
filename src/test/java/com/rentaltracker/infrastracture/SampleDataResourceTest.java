package com.rentaltracker.infrastracture;

import com.rentaltracker.support.IsolatedSampleData;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

// Failures while reading the sample-data resource. They happen before the database is touched,
// so no database file is needed (the Database object is never opened).
class SampleDataResourceTest {

    private final Database neverOpened = new Database("never-opened.db");

    @Test
    void missingResource_isReportedWithItsName() {
        SampleDataException e = assertThrows(SampleDataException.class,
                () -> IsolatedSampleData.load(neverOpened, () -> null));

        assertEquals("Sample data file not found: /db/sample-data.sql", e.getMessage());
    }

    @Test
    void unreadableResource_isReportedWithTheIoErrorAsCause() {
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("disk error");
            }
        };

        SampleDataException e = assertThrows(SampleDataException.class,
                () -> IsolatedSampleData.load(neverOpened, () -> broken));

        assertEquals("Cannot read sample data file", e.getMessage());
        assertInstanceOf(IOException.class, e.getCause());
        assertEquals("disk error", e.getCause().getMessage());
    }
}
