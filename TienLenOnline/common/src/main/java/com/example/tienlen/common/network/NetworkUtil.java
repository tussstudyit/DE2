package com.example.tienlen.common.network;

import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

/**
 * Tiện ích dò tìm địa chỉ IP mạng LAN / Wi-Fi Hotspot chính xác cho Java RMI.
 * Tự động lọc bỏ các card mạng ảo (VMware, VirtualBox, Radmin VPN, Hyper-V, WSL, Docker...)
 * để các laptop bắt chung điểm phát sóng điện thoại luôn kết nối đúng IP thật.
 */
public final class NetworkUtil {

    private static final String[] VIRTUAL_KEYWORDS = {
            "vmware", "vmnet", "virtualbox", "vbox", "virtual",
            "radmin", "zerotier", "hamachi", "tailscale", "wireguard", "openvpn", "vpn",
            "hyper-v", "vethernet", "wsl", "docker", "podman",
            "loopback", "pseudo", "npcap", "tap-", "tun", "bluetooth", "teredo", "isatap"
    };

    private static final String[] WIFI_KEYWORDS = {
            "wi-fi", "wifi", "wireless", "wlan", "802.11", "airport", "wlp"
    };

    private static final String[] ETHERNET_KEYWORDS = {
            "ethernet", "eth", "enp", "eno", "realtek", "intel(r) ethernet", "gigabit", "lan"
    };

    private NetworkUtil() {
    }

    public record LanInterface(String ip, String name, String displayName, boolean wifi, boolean virtualAdapter, int score) {
        public String describe() {
            String tag = wifi ? "Wi-Fi" : (virtualAdapter ? "Ảo/VPN" : "LAN");
            return ip + " [" + tag + " - " + displayName + "]";
        }
    }

    /**
     * Xác định IP hostname cho RMI Server:
     * 1. Ưu tiên đối số --host=<IP> hoặc thuộc tính JVM -Djava.rmi.server.hostname=<IP>
     * 2. Tự động chọn IP Wi-Fi / LAN thật tốt nhất (ưu tiên Hotspot điện thoại, lọc card ảo)
     */
    public static String resolveServerHostname(String[] args) {
        if (args != null) {
            for (int i = 0; i < args.length; i++) {
                String arg = args[i];
                if (arg == null) continue;
                if (arg.startsWith("--host=")) {
                    String value = arg.substring("--host=".length()).trim();
                    if (!value.isBlank()) return value;
                } else if ("--host".equals(arg) && i + 1 < args.length) {
                    String value = args[i + 1].trim();
                    if (!value.isBlank()) return value;
                }
            }
        }

        String configured = System.getProperty("java.rmi.server.hostname");
        if (configured != null && !configured.isBlank() && !"127.0.0.1".equals(configured.trim())) {
            return configured.trim();
        }

        return getLocalLanIp();
    }

    /**
     * Dò tìm địa chỉ IPv4 LAN chính (ưu tiên Wi-Fi thật / Hotspot điện thoại, lọc bỏ card ảo).
     */
    public static String getLocalLanIp() {
        List<LanInterface> candidates = getLanInterfaces();
        if (!candidates.isEmpty()) {
            return candidates.get(0).ip();
        }

        String routedIp = findRoutedLocalIp("8.8.8.8", 10002);
        if (routedIp != null) {
            return routedIp;
        }

        return "127.0.0.1";
    }

    /**
     * Tìm đúng IP cục bộ của máy Client cùng lớp mạng với máy Server (dùng cho RMI Callback).
     * Ví dụ: Server là 192.168.43.10 (Hotspot) -> Client tự chọn đúng IP 192.168.43.x thay vì IP VMware.
     */
    public static String getLocalLanIpForTarget(String targetHost) {
        if (targetHost == null || targetHost.isBlank()
                || "127.0.0.1".equals(targetHost.trim())
                || "localhost".equalsIgnoreCase(targetHost.trim())) {
            return "127.0.0.1";
        }

        String routed = findRoutedLocalIp(targetHost.trim(), 1099);
        if (routed != null && !routed.startsWith("127.") && !routed.equals("0.0.0.0")) {
            return routed;
        }

        return getLocalLanIp();
    }

    /**
     * Trả về danh sách các card mạng IPv4 đang hoạt động, đã sắp xếp từ ưu tiên cao nhất đến thấp nhất.
     */
    public static List<LanInterface> getLanInterfaces() {
        String defaultRoutedIp = findRoutedLocalIp("8.8.8.8", 10002);
        List<LanInterface> result = new ArrayList<>();

        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface ni = interfaces.nextElement();
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }

                String name = ni.getName() != null ? ni.getName() : "";
                String displayName = ni.getDisplayName() != null ? ni.getDisplayName() : name;
                String combined = (name + " " + displayName).toLowerCase(Locale.ROOT);

                boolean isVirtual = ni.isVirtual() || ni.isPointToPoint() || containsAny(combined, VIRTUAL_KEYWORDS);
                boolean isWifi = !isVirtual && containsAny(combined, WIFI_KEYWORDS);
                boolean isEthernet = !isVirtual && !isWifi && containsAny(combined, ETHERNET_KEYWORDS);

                Enumeration<InetAddress> addresses = ni.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress addr = addresses.nextElement();
                    if (addr.isLoopbackAddress() || !(addr instanceof Inet4Address)) {
                        continue;
                    }

                    String ip = addr.getHostAddress();
                    if (ip.startsWith("169.254.") || ip.equals("0.0.0.0")) {
                        continue; // Bỏ qua APIPA (không có DHCP)
                    }

                    boolean virtualByIp = isVirtual
                            || ip.startsWith("26.")       // Radmin VPN
                            || ip.startsWith("192.168.56."); // VirtualBox Host-Only

                    int score = scoreInterface(ip, isWifi, isEthernet, virtualByIp, ip.equals(defaultRoutedIp));
                    result.add(new LanInterface(ip, name, displayName, isWifi, virtualByIp, score));
                }
            }
        } catch (Exception ignored) {
        }

        result.sort(Comparator.comparingInt(LanInterface::score).reversed());
        return result;
    }

    /**
     * Trả về danh sách các địa chỉ IPv4 LAN thật (hoặc toàn bộ nếu không lọc được).
     */
    public static List<String> getAllLanIps() {
        List<LanInterface> all = getLanInterfaces();
        List<String> realIps = new ArrayList<>();
        for (LanInterface lan : all) {
            if (!lan.virtualAdapter() && !realIps.contains(lan.ip())) {
                realIps.add(lan.ip());
            }
        }
        if (!realIps.isEmpty()) {
            return realIps;
        }
        List<String> fallback = new ArrayList<>();
        for (LanInterface lan : all) {
            if (!fallback.contains(lan.ip())) {
                fallback.add(lan.ip());
            }
        }
        if (fallback.isEmpty()) {
            fallback.add("127.0.0.1");
        }
        return fallback;
    }

    private static int scoreInterface(String ip, boolean isWifi, boolean isEthernet, boolean isVirtual, boolean isDefaultRoute) {
        int score = 0;

        if (isVirtual) {
            score -= 500;
        } else {
            score += 300;
        }

        if (isWifi) {
            score += 200; // Ưu tiên cao nhất cho Wi-Fi (Hotspot điện thoại / Wi-Fi LAN)
        } else if (isEthernet) {
            score += 120;
        }

        // Dải mạng phổ biến của Hotspot điện thoại (Android: 192.168.43.x / 192.168.x.x, iPhone: 172.20.10.x)
        if (ip.startsWith("192.168.43.") || ip.startsWith("172.20.10.")) {
            score += 120;
        } else if (ip.startsWith("192.168.")) {
            score += 80;
        } else if (ip.startsWith("10.")) {
            score += 70;
        } else if (ip.matches("^172\\.(1[6-9]|2[0-9]|3[0-1])\\..*")) {
            score += 65;
        }

        if (isDefaultRoute && !isVirtual) {
            score += 90;
        }

        return score;
    }

    private static String findRoutedLocalIp(String targetHost, int targetPort) {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.connect(InetAddress.getByName(targetHost), targetPort);
            InetAddress localAddr = socket.getLocalAddress();
            if (localAddr instanceof Inet4Address
                    && !localAddr.isLoopbackAddress()
                    && !"0.0.0.0".equals(localAddr.getHostAddress())) {
                return localAddr.getHostAddress();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static boolean containsAny(String text, String[] keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }
}
