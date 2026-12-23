package sd.client;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

import sd.common.TaggedConnection;
import sd.common.TaggedConnection.Frame;
import sd.common.MessageType;

public class Demultiplexer implements AutoCloseable {

    private final TaggedConnection conn;
    private final NotificationListener listener;

    private final ReentrantLock lock = new ReentrantLock();
    private final Map<Integer, Entry> entries = new HashMap<>();
    private IOException error = null;

    /** Frames that arrived and the condition its owner waits on. */
    private class Entry {
        final Queue<Frame> frames = new ArrayDeque<>();
        final Condition cond = lock.newCondition();
        int waiters = 0;
    }

    /** Single reader of the socket: delivers each frame to the mailbox of its tag. */
    private class Reader implements Runnable {

        @Override
        public void run() {
            try {
                while (true) {
                    Frame frame = conn.receive();

                    if (isNotification(frame.type)) {
                        notifyListener(frame);
                        continue; 
                    }

                    lock.lock();
                    try {
                        Entry e = getEntry(frame.tag);
                        e.frames.add(frame);
                        e.cond.signal();
                    } finally {
                        lock.unlock();
                    }
                }
            } catch (IOException ex) {
                fail(ex); 
            } catch (Throwable ex) {
                fail(new IOException("Reader thread failed", ex));
            }
        }
    }

    private void fail(IOException cause) {
        lock.lock();
        try {
            error = cause;
            for (Entry e : entries.values()) {
                e.cond.signalAll();
            }
        } finally {
            lock.unlock();
        }

        try {
            conn.close(); 
        } catch (IOException ignored) {}
    }

    @Override
    public void close() throws IOException {
        conn.close();
    }

    public Demultiplexer(TaggedConnection conn, NotificationListener listener) {
        this.conn = conn;
        this.listener = listener;
    }

    private Entry getEntry(int tag) {
        Entry e = entries.get(tag);
        if (e == null) {
            e = new Entry();
            entries.put(tag, e);
        }
        return e;
    }

    private boolean isNotification(int type) {
        return type == MessageType.NOTIF_BLOQUEADA.code 
            || type == MessageType.NOTIF_RETOMADA.code;
    }

    private void notifyListener(Frame frame) {
        if (listener == null) {
            return; 
        }

        try {
            if (frame.type == MessageType.NOTIF_BLOQUEADA.code) {
            listener.onTaskBlocked(frame.tag);
            } else {
                listener.onTaskResumed(frame.tag);
            }
        } catch (RuntimeException ignored) {

        }
    }

    public Frame receive(int tag) throws IOException, InterruptedException {

        lock.lock();
        try {
            Entry e = getEntry(tag);
            e.waiters++; 

            try {
                while (e.frames.isEmpty() && error == null) {
                    e.cond.await();
                }

                if (!e.frames.isEmpty()) {
                    return e.frames.poll();
                }

                throw new IOException("Connection to server lost", error);
            } finally {
                e.waiters--; 
                if (e.waiters == 0 && e.frames.isEmpty()) {
                    entries.remove(tag);
                }
            }
        } finally {
            lock.unlock(); 
        }
    }

    public void start() {
        Thread reader = new Thread(new Reader()); 
        reader.start();
    }

    public void send(Frame frame) throws IOException {
        conn.send(frame);  
    }

}