package com.foodorder.aichat.resilience;

interface AiStreamClusterQuota {
    Lease acquire();

    static AiStreamClusterQuota disabled() {
        return () -> () -> { };
    }

    interface Lease extends AutoCloseable {
        @Override
        void close();
    }
}
