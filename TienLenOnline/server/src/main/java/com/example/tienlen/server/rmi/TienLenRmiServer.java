package com.example.tienlen.server.rmi;

import com.example.tienlen.common.network.NetworkUtil;
import com.example.tienlen.common.rmi.ITienLenService;
import com.example.tienlen.server.game.RoomManager;

import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.List;

/**
 * Khởi động và quản lý Java RMI Registry và Remote Service cho Tiến Lên Online.
 * Tối ưu cho mạng LAN / Điểm phát sóng di động (Hotspot điện thoại với 2-4 laptop):
 * - Tự động chọn đúng IP Wi-Fi thật (lọc bỏ VMware, VirtualBox, Radmin VPN...)
 * - Cố định cổng Registry (1099) và Service Object (1100) để dễ mở Windows Firewall
 * - Cấu hình timeout RMI (5s) tránh treo khi mất mạng đột ngột
 */
public class TienLenRmiServer {
    private final int registryPort;
    private final int preferredServicePort;
    private final RoomManager roomManager;
    private final String customHost;

    private Registry registry;
    private TienLenServiceImpl service;
    private String primaryLanIp;
    private int actualServicePort;

    public TienLenRmiServer(int registryPort) {
        this(registryPort, registryPort == ITienLenService.DEFAULT_RMI_PORT
                ? ITienLenService.DEFAULT_SERVICE_PORT : 0, new RoomManager(), null);
    }

    public TienLenRmiServer(int registryPort, RoomManager roomManager) {
        this(registryPort, registryPort == ITienLenService.DEFAULT_RMI_PORT
                ? ITienLenService.DEFAULT_SERVICE_PORT : 0, roomManager, null);
    }

    public TienLenRmiServer(int registryPort, int preferredServicePort, RoomManager roomManager, String customHost) {
        this.registryPort = registryPort;
        this.preferredServicePort = preferredServicePort;
        this.roomManager = roomManager;
        this.customHost = customHost;
    }

    public void start() {
        try {
            // Giới hạn timeout TCP của Java RMI tránh treo vô hạn khi mất kết nối mạng LAN
            System.setProperty("sun.rmi.transport.tcp.responseTimeout", "5000");
            System.setProperty("sun.rmi.transport.connectionTimeout", "5000");
            System.setProperty("sun.rmi.transport.tcp.handshakeTimeout", "5000");

            // Gán IP Wi-Fi / LAN thật vào java.rmi.server.hostname để stub trả về đúng IP trong mạng Hotspot
            if (customHost != null && !customHost.isBlank()) {
                this.primaryLanIp = customHost.trim();
            } else {
                this.primaryLanIp = NetworkUtil.resolveServerHostname(null);
            }
            System.setProperty("java.rmi.server.hostname", primaryLanIp);

            try {
                registry = LocateRegistry.createRegistry(registryPort);
            } catch (Exception e) {
                registry = LocateRegistry.getRegistry(registryPort);
            }

            // Export Remote Object trên cổng cố định (1100), nếu đang bận thì fallback sang cổng động
            try {
                service = new TienLenServiceImpl(roomManager, preferredServicePort);
                actualServicePort = preferredServicePort;
            } catch (RemoteException portBusy) {
                service = new TienLenServiceImpl(roomManager, 0);
                actualServicePort = 0;
            }

            registry.rebind(ITienLenService.SERVICE_NAME, service);
            printBanner();
        } catch (Exception e) {
            System.err.println("[RMI SERVER] Lỗi khởi động RMI Server: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public void stop() {
        try {
            if (registry != null) {
                registry.unbind(ITienLenService.SERVICE_NAME);
            }
        } catch (Exception ignored) {
        }
        if (service != null) {
            service.shutdown();
            try {
                UnicastRemoteObject.unexportObject(service, true);
            } catch (Exception ignored) {
            }
        }
        System.out.println("[RMI SERVER] Đã dừng RMI server.");
    }

    private void printBanner() {
        List<NetworkUtil.LanInterface> interfaces = NetworkUtil.getLanInterfaces();
        String servicePortLabel = actualServicePort > 0 ? String.valueOf(actualServicePort) : "Tự động";

        System.out.println("============================================================");
        System.out.println("   TIẾN LÊN ONLINE - JAVA RMI SERVER (THUẦN RMI / LAN)      ");
        System.out.println("------------------------------------------------------------");
        System.out.println("  Cổng RMI Registry : " + registryPort);
        System.out.println("  Cổng RMI Service  : " + servicePortLabel);
        System.out.println("  Tên dịch vụ RMI   : " + ITienLenService.SERVICE_NAME);
        System.out.println("  IP LAN đã gắn     : " + primaryLanIp);
        System.out.println("------------------------------------------------------------");
        System.out.println("  HƯỚNG DẪN CHƠI 2 - 4 LAPTOP QUA HOTSPOT ĐIỆN THOẠI:");
        System.out.println("  1. Kết nối tất cả 2-4 laptop vào cùng Wi-Fi Hotspot điện thoại.");
        System.out.println("  2. Trên máy chủ này (Client 1): Nhập IP 127.0.0.1 hoặc " + primaryLanIp);
        System.out.println("  3. Trên các laptop khác       : Nhập IP " + primaryLanIp);
        System.out.println("  4. Nếu laptop khác báo timeout: Mở Firewall cổng " + registryPort
                + (actualServicePort > 0 ? " & " + actualServicePort : "") + " trên máy chủ.");
        if (!interfaces.isEmpty()) {
            System.out.println("------------------------------------------------------------");
            System.out.println("  Danh sách card mạng phát hiện (xếp theo độ ưu tiên):");
            for (NetworkUtil.LanInterface lan : interfaces) {
                String mark = lan.ip().equals(primaryLanIp) ? "  [*] " : "  [ ] ";
                System.out.println(mark + lan.describe());
            }
            System.out.println("  (Muốn ép IP khác: chạy kèm --host=<IP> hoặc -Djava.rmi.server.hostname=<IP>)");
        }
        System.out.println("============================================================");
    }

    public String getPrimaryLanIp() {
        return primaryLanIp;
    }

    public RoomManager getRoomManager() {
        return roomManager;
    }
}
