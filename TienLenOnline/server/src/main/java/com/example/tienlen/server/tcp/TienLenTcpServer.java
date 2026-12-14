package com.example.tienlen.server.tcp;

import com.example.tienlen.common.network.NetworkUtil;
import com.example.tienlen.server.game.RoomManager;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * TCP Socket Server cho Tiến Lên Miền Nam Online.
 * Lắng nghe kết nối TCP trên cổng 8888, hỗ trợ nhiều laptop trong cùng mạng LAN / Hotspot.
 */
public class TienLenTcpServer {
    private final int port;
    private final RoomManager roomManager;
    private final ExecutorService threadPool = Executors.newCachedThreadPool();
    private ServerSocket serverSocket;
    private volatile boolean running = false;

    public TienLenTcpServer(int port) {
        this(port, new RoomManager());
    }

    public TienLenTcpServer(int port, RoomManager roomManager) {
        this.port = port;
        this.roomManager = roomManager;
    }

    public void start() {
        try {
            serverSocket = new ServerSocket(port);
            running = true;
            printBanner();

            while (running) {
                Socket socket = serverSocket.accept();
                ClientHandler handler = new ClientHandler(socket, roomManager);
                threadPool.execute(handler);
            }
        } catch (IOException e) {
            if (running) {
                System.err.println("[TCP SERVER] Lỗi ServerSocket: " + e.getMessage());
            }
        } finally {
            stop();
        }
    }

    private void printBanner() {
        String lanIp = NetworkUtil.getLocalLanIp();
        List<NetworkUtil.LanInterface> interfaces = NetworkUtil.getLanInterfaces();

        System.out.println("============================================================");
        System.out.println("   TIẾN LÊN ONLINE - TCP SOCKET SERVER (MẠNG LAN)           ");
        System.out.println("------------------------------------------------------------");
        System.out.println("  Cổng lắng nghe TCP : " + port);
        System.out.println("  IP LAN máy chủ     : " + lanIp);
        System.out.println("------------------------------------------------------------");
        System.out.println("  HƯỚNG DẪN CHƠI 2 - 4 LAPTOP QUA HOTSPOT ĐIỆN THOẠI:");
        System.out.println("  1. Kết nối tất cả 2-4 laptop vào cùng Wi-Fi Hotspot điện thoại.");
        System.out.println("  2. Trên máy chủ này (Client 1): Nhập IP 127.0.0.1 hoặc " + lanIp);
        System.out.println("  3. Trên các laptop khác       : Nhập IP " + lanIp);
        System.out.println("  4. Nếu laptop khác báo timeout: Mở Firewall cổng " + port + " trên máy chủ.");
        if (!interfaces.isEmpty()) {
            System.out.println("------------------------------------------------------------");
            System.out.println("  Danh sách card mạng phát hiện:");
            for (NetworkUtil.LanInterface lan : interfaces) {
                String mark = lan.ip().equals(lanIp) ? "  [*] " : "  [ ] ";
                System.out.println(mark + lan.describe());
            }
        }
        System.out.println("============================================================");
    }

    public void stop() {
        running = false;
        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException ignored) {
        }
        threadPool.shutdownNow();
        System.out.println("[TCP SERVER] Đã dừng TCP server.");
    }
}
