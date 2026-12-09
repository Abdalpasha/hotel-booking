package com.example.hotelbooking.booking;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;

@Component
public class BookingLock {
    private final Map<UUID, ReentrantLock> locks = new ConcurrentHashMap<>();

    public <T> T execute(UUID bookingId, Supplier<T> operation) {
        ReentrantLock lock = locks.computeIfAbsent(bookingId, id -> new ReentrantLock());
        lock.lock();
        try {
            return operation.get();
        } finally {
            lock.unlock();
        }
    }
}
