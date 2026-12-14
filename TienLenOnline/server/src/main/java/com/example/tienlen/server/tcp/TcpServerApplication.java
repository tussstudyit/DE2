package com.example.tienlen.server.tcp;

import com.example.tienlen.common.network.NetworkProtocol;
import com.example.tienlen.server.game.RoomManager;

/**
 * Điểm khởi chạy độc lập cho Tiến Lên Online Server sử dụng giao thức TCP Socket (cổng 8888).
 */
public final class TcpServerApplication {
    private TcpServerApplication() {
    }

    public static void main(String[] args) {
        TienLenTcpServer server = new TienLenTcpServer(NetworkProtocol.TCP.getDefaultPort(), new RoomManager());
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop, "TcpServer-Shutdown"));
        server.start();
    }
}
