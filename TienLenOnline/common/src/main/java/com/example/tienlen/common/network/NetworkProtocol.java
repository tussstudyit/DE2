package com.example.tienlen.common.network;

/**
 * Hai giao thức truyền thông mà hệ thống Tiến Lên Online hỗ trợ: Java RMI và TCP Socket.
 */
public enum NetworkProtocol {
    RMI("Java RMI", 1099),
    TCP("TCP Socket", 8888);

    private final String displayName;
    private final int defaultPort;

    NetworkProtocol(String displayName, int defaultPort) {
        this.displayName = displayName;
        this.defaultPort = defaultPort;
    }

    public String getDisplayName() {
        return displayName;
    }

    public int getDefaultPort() {
        return defaultPort;
    }

    @Override
    public String toString() {
        return displayName + " (" + defaultPort + ")";
    }
}
