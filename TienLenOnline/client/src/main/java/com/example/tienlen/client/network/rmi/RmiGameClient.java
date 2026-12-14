package com.example.tienlen.client.network.rmi;

import com.example.tienlen.client.network.GameClientTransport;
import com.example.tienlen.common.model.Card;
import com.example.tienlen.common.network.Message;
import com.example.tienlen.common.network.NetworkProtocol;
import com.example.tienlen.common.network.NetworkUtil;
import com.example.tienlen.common.rmi.ITienLenClientCallback;
import com.example.tienlen.common.rmi.ITienLenService;
import javafx.application.Platform;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Client thuần Java RMI tối ưu cho mạng LAN / Điểm phát sóng điện thoại (2 - 4 laptop):
 * - Thiết lập timeout TCP cho RMI (5 giây) tránh treo ứng dụng khi sai IP hoặc rớt Wi-Fi.
 * - Tự động chọn đúng IP Wi-Fi cùng lớp mạng Hotspot với Server khi xuất RMI Callback.
 * - Thực thi các lời gọi từ xa trên luồng nền (không làm đơ giao diện JavaFX).
 * - Nhận thông báo tức thì qua RMI Callback + có luồng Poller/Heartbeat dự phòng chống Firewall.
 */
public class RmiGameClient implements GameClientTransport {
    private static final int MAX_TRACKED_MSG_IDS = 2000;
    private static final long POLL_INTERVAL_CALLBACK_OK_MS = 350L;
    private static final long POLL_INTERVAL_FALLBACK_MS = 100L;

    static {
        // Giảm timeout mặc định của Java RMI để phản hồi lỗi nhanh khi test mạng LAN
        System.setProperty("sun.rmi.transport.tcp.responseTimeout", "5000");
        System.setProperty("sun.rmi.transport.connectionTimeout", "5000");
        System.setProperty("sun.rmi.transport.tcp.handshakeTimeout", "5000");
    }

    private volatile ITienLenService service;
    private volatile ITienLenClientCallback callback;
    private volatile Thread pollerThread;
    private volatile ExecutorService remoteExecutor;
    private volatile boolean connected = false;
    private volatile boolean callbackReceived = false;

    private String connectedHost;
    private String myPlayerId;
    private String myPlayerName;
    private String currentRoomId;

    // Bộ chống trùng lặp thông điệp (giới hạn kích thước tránh phình bộ nhớ)
    private final Set<String> processedMessageIds = ConcurrentHashMap.newKeySet();
    private final Deque<String> processedMessageOrder = new ConcurrentLinkedDeque<>();
    private final AtomicBoolean disconnecting = new AtomicBoolean(false);

    private Consumer<Message> onConnectSuccess;
    private Consumer<Message> onRoomInfo;
    private Consumer<Message> onGameStarted;
    private Consumer<Message> onRoundUpdate;
    private Consumer<Message> onNewRound;
    private Consumer<Message> onTurnAlert;
    private Consumer<Message> onGameOver;
    private Consumer<String> onError;
    private Runnable onDisconnected;

    /**
     * Kiểm tra kết nối nhanh tới RMI Server (dùng cho nút "Thử" trên màn hình Lobby).
     */
    public static String pingServer(String host) throws Exception {
        String safeHost = (host == null || host.isBlank()) ? "127.0.0.1" : host.trim();
        Registry registry = LocateRegistry.getRegistry(safeHost, ITienLenService.DEFAULT_RMI_PORT);
        ITienLenService remote = (ITienLenService) registry.lookup(ITienLenService.SERVICE_NAME);
        return remote.ping();
    }

    @Override
    public NetworkProtocol getProtocol() {
        return NetworkProtocol.RMI;
    }

    @Override
    public void connect(String host, String playerName) throws Exception {
        connect(host, ITienLenService.DEFAULT_RMI_PORT, playerName);
    }

    public synchronized void connect(String host, int port, String playerName) throws Exception {
        int rmiPort = port > 0 ? port : ITienLenService.DEFAULT_RMI_PORT;
        String safeHost = (host == null || host.isBlank()) ? "127.0.0.1" : host.trim();

        if (connected) {
            disconnectSilent();
        }

        // Gán đúng IP cục bộ trên cùng card Wi-Fi / Hotspot hướng tới Server cho RMI Callback
        String clientLanIp = NetworkUtil.getLocalLanIpForTarget(safeHost);
        System.setProperty("java.rmi.server.hostname", clientLanIp);

        Registry registry = LocateRegistry.getRegistry(safeHost, rmiPort);
        ITienLenService lookedUp = (ITienLenService) registry.lookup(ITienLenService.SERVICE_NAME);

        // Xác thực thông cả cổng RMI Registry (1099) lẫn cổng Remote Object (1100)
        lookedUp.ping();

        this.service = lookedUp;
        this.connectedHost = safeHost;
        this.myPlayerName = playerName;
        this.callbackReceived = false;
        this.disconnecting.set(false);
        this.processedMessageIds.clear();
        this.processedMessageOrder.clear();

        // Xuất đối tượng RMI Callback nhận thông báo tức thì từ Server
        this.callback = new TienLenClientCallbackImpl(msg -> {
            callbackReceived = true;
            Platform.runLater(() -> dispatchMessage(msg));
        });

        // Đăng ký người chơi lên RMI Server
        this.myPlayerId = service.registerPlayer(playerName, callback);
        this.connected = true;

        this.remoteExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "RmiClient-Invoker");
            t.setDaemon(true);
            return t;
        });

        System.out.println("[RMI CLIENT] Đã kết nối tới " + safeHost + ":" + rmiPort
                + " (Client IP: " + clientLanIp + ", ID: " + myPlayerId + ")");

        // Luồng Poller: vừa làm Heartbeat giữ phiên sống, vừa đảm bảo nhận tin 100% khi Firewall chặn Callback
        pollerThread = new Thread(this::pollLoop, "RmiClient-Poller");
        pollerThread.setDaemon(true);
        pollerThread.start();
    }

    private void pollLoop() {
        int consecutiveFailures = 0;
        while (connected) {
            try {
                ITienLenService currentService = this.service;
                String currentPlayerId = this.myPlayerId;
                if (currentService != null && currentPlayerId != null) {
                    List<Message> pending = currentService.pollEvents(currentPlayerId);
                    consecutiveFailures = 0;
                    if (pending != null && !pending.isEmpty()) {
                        for (Message m : pending) {
                            Platform.runLater(() -> dispatchMessage(m));
                        }
                    }
                }
                long delay = callbackReceived ? POLL_INTERVAL_CALLBACK_OK_MS : POLL_INTERVAL_FALLBACK_MS;
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                break;
            } catch (Exception e) {
                consecutiveFailures++;
                if (connected && consecutiveFailures >= 3) {
                    System.out.println("[RMI CLIENT] Mất kết nối tới RMI Server: " + e.getMessage());
                    disconnect();
                    break;
                }
                try {
                    Thread.sleep(300);
                } catch (InterruptedException ie) {
                    break;
                }
            }
        }
    }

    private void dispatchMessage(Message message) {
        if (message == null || message.getType() == null) return;

        // Khử trùng lặp thông điệp giữa RMI Callback và Poller
        String msgId = message.getMessageId();
        if (msgId != null) {
            if (!processedMessageIds.add(msgId)) {
                return;
            }
            processedMessageOrder.addLast(msgId);
            while (processedMessageOrder.size() > MAX_TRACKED_MSG_IDS) {
                String oldest = processedMessageOrder.pollFirst();
                if (oldest != null) {
                    processedMessageIds.remove(oldest);
                }
            }
        }

        if (message.getRoomId() != null && !message.getRoomId().isBlank()) {
            this.currentRoomId = message.getRoomId();
        }

        switch (message.getType()) {
            case CONNECT_ACK -> {
                this.myPlayerId = message.getPlayerId();
                if (onConnectSuccess != null) onConnectSuccess.accept(message);
            }
            case ROOM_INFO -> {
                if (onRoomInfo != null) onRoomInfo.accept(message);
            }
            case GAME_STARTED -> {
                if (onGameStarted != null) onGameStarted.accept(message);
            }
            case ROUND_UPDATE -> {
                if (onRoundUpdate != null) onRoundUpdate.accept(message);
            }
            case NEW_ROUND -> {
                if (onNewRound != null) onNewRound.accept(message);
            }
            case TURN_ALERT -> {
                if (onTurnAlert != null) onTurnAlert.accept(message);
            }
            case GAME_OVER -> {
                if (onGameOver != null) onGameOver.accept(message);
            }
            case ERROR_MSG -> {
                if (onError != null) onError.accept(message.getPayload());
            }
            default -> System.out.println("[RMI CLIENT] Nhận thông điệp không xác định: " + message.getType());
        }
    }

    public void createRoom(String roomId, int maxPlayers) {
        this.currentRoomId = roomId;
        executeRemoteAsync(() -> service.createRoom(roomId, myPlayerId, maxPlayers));
    }

    public void joinRoom(String roomId, int maxPlayers) {
        this.currentRoomId = roomId;
        executeRemoteAsync(() -> service.joinRoom(roomId, myPlayerId, maxPlayers));
    }

    public void startGame() {
        executeRemoteAsync(() -> service.startGame(currentRoomId, myPlayerId));
    }

    public void playCards(List<Card> cards) {
        List<Card> copy = cards != null ? List.copyOf(cards) : List.of();
        executeRemoteAsync(() -> service.playCards(currentRoomId, myPlayerId, copy));
    }

    public void passTurn() {
        executeRemoteAsync(() -> service.passTurn(currentRoomId, myPlayerId));
    }

    public void leaveRoom() {
        String roomToLeave = currentRoomId;
        currentRoomId = null;
        executeRemoteAsync(() -> service.leaveRoom(roomToLeave, myPlayerId));
    }

    public void disconnect() {
        if (!disconnecting.compareAndSet(false, true)) {
            return;
        }
        cleanupResources();
        if (onDisconnected != null) {
            Platform.runLater(onDisconnected);
        }
    }

    public void disconnectSilent() {
        disconnecting.set(true);
        cleanupResources();
    }

    private void cleanupResources() {
        connected = false;
        Thread poller = this.pollerThread;
        this.pollerThread = null;
        if (poller != null) {
            poller.interrupt();
        }

        ExecutorService exec = this.remoteExecutor;
        this.remoteExecutor = null;
        if (exec != null) {
            exec.shutdownNow();
        }

        ITienLenService currentService = this.service;
        String currentPlayerId = this.myPlayerId;
        this.service = null;
        this.currentRoomId = null;

        if (currentService != null && currentPlayerId != null) {
            Thread notifyThread = new Thread(() -> {
                try {
                    currentService.disconnect(currentPlayerId);
                } catch (Exception ignored) {
                }
            }, "RmiClient-Disconnect");
            notifyThread.setDaemon(true);
            notifyThread.start();
        }

        ITienLenClientCallback currentCallback = this.callback;
        this.callback = null;
        if (currentCallback != null) {
            try {
                UnicastRemoteObject.unexportObject(currentCallback, true);
            } catch (Exception ignored) {
            }
        }
    }

    private void executeRemoteAsync(RemoteTask task) {
        if (!connected || service == null) return;
        ExecutorService exec = this.remoteExecutor;
        if (exec == null || exec.isShutdown()) return;

        exec.execute(() -> {
            if (!connected || service == null) return;
            try {
                task.execute();
            } catch (Exception e) {
                System.err.println("[RMI CLIENT] Lỗi gọi hàm từ xa RMI: " + e.getMessage());
                if (onError != null) {
                    Platform.runLater(() -> onError.accept("Lỗi gọi RMI tới server: " + formatRmiError(e)));
                }
            }
        });
    }

    public static String formatRmiError(Throwable ex) {
        if (ex == null) return "Không rõ nguyên nhân";
        Throwable root = ex;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        String msg = root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
        String lower = msg.toLowerCase();
        if (lower.contains("connection refused")) {
            return "Không kết nối được tới RMI Server (kiểm tra Server đã chạy chưa hoặc đúng IP LAN chưa).";
        }
        if (lower.contains("timed out") || lower.contains("timeout")) {
            return "Quá thời gian kết nối (kiểm tra chung Wi-Fi Hotspot và Windows Firewall cổng 1099/1100 trên máy chủ).";
        }
        if (lower.contains("unknown host")) {
            return "Địa chỉ IP Server không hợp lệ.";
        }
        return msg;
    }

    public boolean isConnected() {
        return connected;
    }

    public String getConnectedHost() {
        return connectedHost;
    }

    public String getMyPlayerId() {
        return myPlayerId;
    }

    public String getMyPlayerName() {
        return myPlayerName;
    }

    public void setOnConnectSuccess(Consumer<Message> onConnectSuccess) {
        this.onConnectSuccess = onConnectSuccess;
    }

    public void setOnRoomInfo(Consumer<Message> onRoomInfo) {
        this.onRoomInfo = onRoomInfo;
    }

    public void setOnGameStarted(Consumer<Message> onGameStarted) {
        this.onGameStarted = onGameStarted;
    }

    public void setOnRoundUpdate(Consumer<Message> onRoundUpdate) {
        this.onRoundUpdate = onRoundUpdate;
    }

    public void setOnNewRound(Consumer<Message> onNewRound) {
        this.onNewRound = onNewRound;
    }

    public void setOnTurnAlert(Consumer<Message> onTurnAlert) {
        this.onTurnAlert = onTurnAlert;
    }

    public void setOnGameOver(Consumer<Message> onGameOver) {
        this.onGameOver = onGameOver;
    }

    public void setOnError(Consumer<String> onError) {
        this.onError = onError;
    }

    public void setOnDisconnected(Runnable onDisconnected) {
        this.onDisconnected = onDisconnected;
    }

    @FunctionalInterface
    private interface RemoteTask {
        void execute() throws Exception;
    }
}
