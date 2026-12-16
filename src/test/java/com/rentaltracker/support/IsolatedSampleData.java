package com.rentaltracker.support;

import com.rentaltracker.infrastracture.Database;
import com.rentaltracker.infrastracture.SampleData;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.function.Supplier;

// Runs SampleData.load(...) with a replaced "db/sample-data.sql" resource, without changing production code.
//
// SampleData reads its script through SampleData.class.getResourceAsStream(...), which asks the class loader of
// SampleData. Here SampleData is loaded a second time by a tiny class loader that answers that one resource
// request from the given supplier; every other class (Database, SampleDataException, ...) still comes from the
// normal class path, so exceptions and types are the same as in the application.
// (Coverage is still counted: JaCoCo merges classes with identical bytes, whichever loader defined them.)
public final class IsolatedSampleData {

    private static final String CLASS_NAME = SampleData.class.getName();
    private static final String RESOURCE = "db/sample-data.sql";

    private IsolatedSampleData() {
    }

    // `script` returns the stream for the resource (null = "resource not found").
    public static void load(Database database, Supplier<InputStream> script) throws Throwable {
        ClassLoader loader = new ClassLoader(SampleData.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.equals(CLASS_NAME)) {
                    return super.loadClass(name, resolve);
                }
                synchronized (getClassLoadingLock(name)) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                            byte[] bytes = in.readAllBytes();
                            loaded = defineClass(name, bytes, 0, bytes.length);
                        } catch (IOException e) {
                            throw new ClassNotFoundException(name, e);
                        }
                    }
                    return loaded;
                }
            }

            @Override
            public InputStream getResourceAsStream(String name) {
                return RESOURCE.equals(name) ? script.get() : super.getResourceAsStream(name);
            }
        };

        Method load = loader.loadClass(CLASS_NAME).getMethod("load", Database.class);
        try {
            load.invoke(null, database);
        } catch (InvocationTargetException e) {
            throw e.getCause();   // the real exception thrown by SampleData
        }
    }
}
