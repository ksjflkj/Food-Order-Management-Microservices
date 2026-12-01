package com.foodorder.notification.sse;

interface NotificationSseClusterQuota {
    Lease acquire();

    static NotificationSseClusterQuota disabled() {
        return () -> () -> { };
    }

    interface Lease extends AutoCloseable {
        @Override
        void close();
    }
}
