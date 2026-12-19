package com.leafuke.minebackup.util;

import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Java 17 replacement for {@code Thread.ofPlatform()}.
 *
 * <p>Upstream targets Java 21 and uses the {@code Thread.Builder} API to create
 * named daemon threads. This port targets Java 17, which predates that API, so
 * the same behaviour is provided here with plain {@link Thread} construction.
 */
public final class Threads {
    private Threads() {
    }

    /** A daemon thread factory whose threads are named {@code name + sequence}. */
    public static ThreadFactory daemonFactory(String name) {
        return daemonFactory(name, 0);
    }

    /** A daemon thread factory starting its sequence at {@code start}. */
    public static ThreadFactory daemonFactory(String name, int start) {
        AtomicInteger sequence = new AtomicInteger(start);
        return runnable -> daemonThread(name + sequence.getAndIncrement(), runnable);
    }

    /** A single named daemon thread that has not been started yet. */
    public static Thread daemonThread(String name, Runnable runnable) {
        Thread thread = new Thread(runnable, name);
        thread.setDaemon(true);
        return thread;
    }
}
