package com.example.tienlen.server.rmi;

import com.example.tienlen.common.network.Message;
import com.example.tienlen.common.rmi.ITienLenClientCallback;
import com.example.tienlen.server.game.GameRoom;
import com.example.tienlen.server.game.IPlayerSession;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Phiên người chơi kết nối qua Java RMI.
 * - Gửi RMI Callback bất đồng bộ theo đúng thứ tự FIFO (tránh làm treo Server hay 3 máy còn lại
 *   nếu 1 máy Client bật Windows Firewall chặn cổng vào).
 * - Khi Callback bị chặn, tự động tạm ngưng gọi lại 15 giây (circuit breaker) và Client vẫn nhận
 *   trọn vẹn thông điệp qua hàng đợi pollEvents() mà không bị lag.
 */
public class RmiPlayerSession implements IPlayerSession {
    private static final int MAX_PENDING_EVENTS = 250;
    private static final long CALLBACK_RETRY_COOLDOWN_MS = 15_000L;

    private final String playerId;
    private String playerName;
    private volatile ITienLenClientCallback callback;
    private volatile GameRoom currentRoom;

    private final Queue<Message> pendingEvents = new ConcurrentLinkedQueue<>();
    private final AtomicInteger pendingCount = new AtomicInteger(0);
    private final ExecutorService callbackExecutor;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private volatile boolean callbackHealthy = true;
    private volatile long lastCallbackFailAt = 0L;
    private volatile long lastSeenMillis = System.currentTimeMillis();

    public RmiPlayerSession(String playerId, String playerName, ITienLenClientCallback callback) {
        this.playerId = playerId;
        this.playerName = playerName;
        this.callback = callback;
        this.callbackExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "RmiCallback-" + playerId);
            t.setDaemon(true);
            return t;
        });
    }

    @Override
    public String getPlayerId() {
        return playerId;
    }

    @Override
    public String getPlayerName() {
        return playerName;
    }

    @Override
    public void setPlayerName(String playerName) {
        this.playerName = playerName;
    }

    @Override
    public GameRoom getCurrentRoom() {
        return currentRoom;
    }

    @Override
    public void setCurrentRoom(GameRoom currentRoom) {
        this.currentRoom = currentRoom;
    }

    public void setCallback(ITienLenClientCallback callback) {
        this.callback = callback;
        this.callbackHealthy = (callback != null);
        this.lastCallbackFailAt = 0L;
    }

    public void touch() {
        this.lastSeenMillis = System.currentTimeMillis();
    }

    public long getLastSeenMillis() {
        return lastSeenMillis;
    }

    public boolean isCallbackHealthy() {
        return callbackHealthy;
    }

    @Override
    public void sendMessage(Message message) {
        if (closed.get() || message == null) {
            return;
        }

        // Lưu bản sao vào hàng đợi dự phòng (giới hạn dung lượng để tránh tràn bộ nhớ)
        pendingEvents.add(message);
        if (pendingCount.incrementAndGet() > MAX_PENDING_EVENTS) {
            if (pendingEvents.poll() != null) {
                pendingCount.decrementAndGet();
            }
        }

        ITienLenClientCallback targetCallback = this.callback;
        if (targetCallback == null) {
            return;
        }

        // Nếu callback đang bị Firewall chặn thì chờ hết cooldown mới thử lại, không làm nghẽn luồng
        if (!callbackHealthy) {
            long elapsed = System.currentTimeMillis() - lastCallbackFailAt;
            if (elapsed < CALLBACK_RETRY_COOLDOWN_MS) {
                return;
            }
        }

        // Gửi RMI Callback bất đồng bộ trên thread riêng của từng phiên (giữ nguyên thứ tự FIFO)
        if (!callbackExecutor.isShutdown()) {
            callbackExecutor.execute(() -> {
                if (closed.get()) return;
                try {
                    targetCallback.onMessage(message);
                    callbackHealthy = true;
                    touch();
                } catch (Exception ex) {
                    if (callbackHealthy) {
                        System.out.println("[RMI SERVER] Callback tới " + playerName + " (" + playerId
                                + ") không phản hồi (có thể do Firewall Client) -> Chuyển dự phòng sang pollEvents.");
                    }
                    callbackHealthy = false;
                    lastCallbackFailAt = System.currentTimeMillis();
                }
            });
        }
    }

    public List<Message> drainEvents() {
        touch();
        List<Message> events = new ArrayList<>();
        Message m;
        while ((m = pendingEvents.poll()) != null) {
            pendingCount.decrementAndGet();
            events.add(m);
        }
        return events;
    }

    public void close() {
        if (closed.compareAndSet(false, true)) {
            callback = null;
            pendingEvents.clear();
            pendingCount.set(0);
            callbackExecutor.shutdownNow();
        }
    }
}
