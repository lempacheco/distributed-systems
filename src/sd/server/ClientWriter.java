package sd.server;

import sd.common.TaggedConnection;
import sd.common.TaggedConnection.Frame;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public class ClientWriter implements Runnable {

    private static final int MAX_QUEUED = 64;

    private final TaggedConnection conn; 
    private final Queue<Frame> queue = new ArrayDeque<>();
    private final ReentrantLock lock = new ReentrantLock(); 
    private final Condition notEmpty = lock.newCondition(); 
    private final Condition notFull = lock.newCondition();
    private boolean closed = false;

    public ClientWriter(TaggedConnection conn) {
        this.conn = conn;
    }

    public void enqueue(Frame f){
        lock.lock(); 
        try{
            if (closed) return; 
            queue.add(f); 
            notEmpty.signal();
        } finally{
            lock.unlock();
        }
    }

    // Only the ClientSession may wait here: agent workers must never wait for a slow client.
    public void awaitRoom() throws InterruptedException {
        lock.lock();
        try {
            while (queue.size() >= MAX_QUEUED && !closed) {
                notFull.await();
            }
        } finally {
            lock.unlock();
        }
    }

    public void close(){
        lock.lock();
        try {
            closed = true;
            notEmpty.signal();
            notFull.signal();
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void run(){
        try {
            while(true) {
                Frame f; 
                lock.lock();
                try {
                    while(queue.isEmpty() && !closed){
                        notEmpty.await();
                    }
                    if (queue.isEmpty() && closed) return;
                    f = queue.poll();
                    if (queue.size() < MAX_QUEUED) notFull.signal();
                } finally {
                    lock.unlock();
                }
                conn.send(f);    // outside the lock so a slow client does not block enqueue()
            }
        } catch (IOException | InterruptedException e) {
            // client disconnected during a send, or the thread was interrupted
        } finally {
            close();
            try { 
                conn.close(); 
            } catch (IOException ignored) {}
        }
    }

}

