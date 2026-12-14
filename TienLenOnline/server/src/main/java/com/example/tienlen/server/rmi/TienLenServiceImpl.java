package com.example.tienlen.server.rmi;

import com.example.tienlen.common.model.Card;
import com.example.tienlen.common.network.Message;
import com.example.tienlen.common.network.MessageType;
import com.example.tienlen.common.rmi.ITienLenClientCallback;
import com.example.tienlen.common.rmi.ITienLenService;
import com.example.tienlen.server.game.GameRoom;
import com.example.tienlen.server.game.RoomManager;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Hiện thực Remote Service thuần Java RMI cho trò chơi Tiến Lên Miền Nam.
 * - Quản lý toàn bộ phòng chơi, luật chơi, chia bài và trạng thái ván bài tại Server.
 * - Export trên cổng cố định (mặc định 1100) để dễ thông Firewall trên mạng LAN / Hotspot điện thoại.
 * - Tự động phát hiện và dọn dẹp các Client bị rớt mạng đột ngột sau 45 giây không phản hồi.
 */
public class TienLenServiceImpl extends UnicastRemoteObject implements ITienLenService {
    private static final long SESSION_IDLE_TIMEOUT_MS = 45_000L;

    private final RoomManager roomManager;
    private final int exportedPort;
    private final Map<String, RmiPlayerSession> sessions = new ConcurrentHashMap<>();
    private final ScheduledExecutorService cleanupScheduler;

    public TienLenServiceImpl(RoomManager roomManager) throws RemoteException {
        this(roomManager, 0);
    }

    public TienLenServiceImpl(RoomManager roomManager, int servicePort) throws RemoteException {
        super(servicePort);
        this.roomManager = roomManager;
        this.exportedPort = servicePort;
        this.cleanupScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "RmiSessionCleanup");
            t.setDaemon(true);
            return t;
        });
        this.cleanupScheduler.scheduleAtFixedRate(this::cleanupStaleSessions, 15, 15, TimeUnit.SECONDS);
    }

    public int getExportedPort() {
        return exportedPort;
    }

    @Override
    public String ping() throws RemoteException {
        return "PONG|RMI|" + System.currentTimeMillis();
    }

    @Override
    public synchronized String registerPlayer(String playerName, ITienLenClientCallback callback) throws RemoteException {
        String playerId = UUID.randomUUID().toString().substring(0, 8);
        String name = (playerName != null && !playerName.isBlank()) ? playerName.trim() : "Player_" + playerId;
        RmiPlayerSession session = new RmiPlayerSession(playerId, name, callback);
        sessions.put(playerId, session);
        System.out.println("[RMI SERVER] Client kết nối: " + name + " (ID: " + playerId + ")");

        Message ack = new Message(MessageType.CONNECT_ACK);
        ack.setPlayerId(playerId);
        ack.setPlayerName(name);
        ack.setPayload("Kết nối thành công tới Tiến Lên RMI Server!");
        session.sendMessage(ack);

        return playerId;
    }

    @Override
    public synchronized void createRoom(String roomId, String playerId, int maxPlayers) throws RemoteException {
        RmiPlayerSession session = sessions.get(playerId);
        if (session == null) return;
        session.touch();

        if (session.getCurrentRoom() != null) {
            session.getCurrentRoom().removePlayer(session);
            session.setCurrentRoom(null);
        }

        int targetMax = Math.max(2, Math.min(maxPlayers > 0 ? maxPlayers : 4, 4));
        if (roomId != null && !roomId.isBlank() && roomManager.hasRoom(roomId)) {
            Message err = new Message(MessageType.ERROR_MSG);
            err.setPayload("Phòng mã " + roomId + " đã tồn tại, vui lòng chọn mã khác!");
            session.sendMessage(err);
            return;
        }

        GameRoom room = roomManager.createRoom(roomId, targetMax);
        session.setCurrentRoom(room);
        room.addPlayer(session);
    }

    @Override
    public synchronized void joinRoom(String roomId, String playerId, int maxPlayers) throws RemoteException {
        RmiPlayerSession session = sessions.get(playerId);
        if (session == null) return;
        session.touch();

        if (session.getCurrentRoom() != null) {
            session.getCurrentRoom().removePlayer(session);
            session.setCurrentRoom(null);
        }

        int targetMax = Math.max(2, Math.min(maxPlayers > 0 ? maxPlayers : 4, 4));
        GameRoom targetRoom;
        if (roomId == null || roomId.isBlank()) {
            targetRoom = roomManager.findAvailableRoom(targetMax);
            if (targetRoom == null) {
                targetRoom = roomManager.createRoom(null, targetMax);
            }
        } else {
            targetRoom = roomManager.findRoom(roomId);
            if (targetRoom == null) {
                Message err = new Message(MessageType.ERROR_MSG);
                err.setPayload("Không tìm thấy phòng chơi có mã: " + roomId);
                session.sendMessage(err);
                return;
            }
        }

        session.setCurrentRoom(targetRoom);
        targetRoom.addPlayer(session);
    }

    @Override
    public synchronized void startGame(String roomId, String playerId) throws RemoteException {
        RmiPlayerSession session = sessions.get(playerId);
        if (session != null) {
            session.touch();
            if (session.getCurrentRoom() != null) {
                session.getCurrentRoom().requestStartGame(session);
            }
        }
    }

    @Override
    public synchronized void playCards(String roomId, String playerId, List<Card> cards) throws RemoteException {
        RmiPlayerSession session = sessions.get(playerId);
        if (session != null) {
            session.touch();
            if (session.getCurrentRoom() != null) {
                session.getCurrentRoom().handlePlayCards(session, cards);
            }
        }
    }

    @Override
    public synchronized void passTurn(String roomId, String playerId) throws RemoteException {
        RmiPlayerSession session = sessions.get(playerId);
        if (session != null) {
            session.touch();
            if (session.getCurrentRoom() != null) {
                session.getCurrentRoom().handlePassTurn(session);
            }
        }
    }

    @Override
    public synchronized void leaveRoom(String roomId, String playerId) throws RemoteException {
        RmiPlayerSession session = sessions.get(playerId);
        if (session != null) {
            session.touch();
            if (session.getCurrentRoom() != null) {
                session.getCurrentRoom().removePlayer(session);
                session.setCurrentRoom(null);
            }
        }
    }

    @Override
    public synchronized void disconnect(String playerId) throws RemoteException {
        RmiPlayerSession session = sessions.remove(playerId);
        if (session != null) {
            if (session.getCurrentRoom() != null) {
                session.getCurrentRoom().removePlayer(session);
                session.setCurrentRoom(null);
            }
            session.close();
            System.out.println("[RMI SERVER] Client ngắt kết nối: " + session.getPlayerName() + " (" + playerId + ")");
        }
    }

    @Override
    public List<Message> pollEvents(String playerId) throws RemoteException {
        RmiPlayerSession session = sessions.get(playerId);
        if (session != null) {
            return session.drainEvents();
        }
        return Collections.emptyList();
    }

    private void cleanupStaleSessions() {
        long now = System.currentTimeMillis();
        List<String> staleIds = new ArrayList<>();
        for (Map.Entry<String, RmiPlayerSession> entry : sessions.entrySet()) {
            RmiPlayerSession s = entry.getValue();
            if (now - s.getLastSeenMillis() > SESSION_IDLE_TIMEOUT_MS) {
                staleIds.add(entry.getKey());
            }
        }
        for (String id : staleIds) {
            try {
                System.out.println("[RMI SERVER] Dọn dẹp phiên mất tín hiệu quá 45s: " + id);
                disconnect(id);
            } catch (Exception ignored) {
            }
        }
    }

    public void shutdown() {
        cleanupScheduler.shutdownNow();
        for (RmiPlayerSession session : sessions.values()) {
            session.close();
        }
        sessions.clear();
    }
}
