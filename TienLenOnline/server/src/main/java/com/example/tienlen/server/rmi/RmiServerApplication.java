package com.example.tienlen.server.rmi;

import com.example.tienlen.common.network.NetworkUtil;
import com.example.tienlen.common.rmi.ITienLenService;
import com.example.tienlen.server.game.RoomManager;

/**
 * Điểm khởi chạy chính cho Tiến Lên Online Server (thuần Java RMI).
 * Hỗ trợ truyền --host=<IP> nếu muốn chỉ định thủ công IP card Wi-Fi/LAN.
 */
public final class RmiServerApplication {
    private RmiServerApplication() {
    }

    public static void main(String[] args) {
        String host = NetworkUtil.resolveServerHostname(args);
        TienLenRmiServer server = new TienLenRmiServer(
                ITienLenService.DEFAULT_RMI_PORT,
                ITienLenService.DEFAULT_SERVICE_PORT,
                new RoomManager(),
                host
        );

        Runtime.getRuntime().addShutdownHook(new Thread(server::stop, "RmiServer-Shutdown"));
        server.start();
    }
}
