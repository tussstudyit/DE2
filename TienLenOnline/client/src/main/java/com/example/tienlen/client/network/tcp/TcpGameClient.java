package com.example.tienlen.client.network.tcp;

import com.example.tienlen.client.network.GameClientTransport;
import com.example.tienlen.common.model.Card;
import com.example.tienlen.common.network.JsonUtil;
import com.example.tienlen.common.network.Message;
import com.example.tienlen.common.network.MessageType;
import com.example.tienlen.common.network.NetworkProtocol;
import javafx.application.Platform;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Client giao tiếp với Tiến Lên Server qua TCP Socket (JSON từng dòng).
 * Hỗ trợ kiểm tra thông mạng PING/PONG và tự động đẩy sự kiện lên JavaFX Application Thread.
 */
public class TcpGameClient implements GameClientTransport {
    private static final int CONNECT_TIMEOUT_MS = 4000;
    private static final int PING_TIMEOUT_MS = 2500;

    private Socket socket;
    private PrintWriter out;
    private BufferedReader in;
    private Thread readerThread;
    private volatile boolean connected = false;
    private final AtomicBoolean disconnecting = new AtomicBoolean(false);

    private String connectedHost;
    private String myPlayerId;
    private String myPlayerName;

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
     * Kiểm tra kết nối nhanh tới TCP Server bằng gói tin PING -> PONG.
     */
    public static String pingServer(String host) throws Exception {
        String safeHost = (host == null || host.isBlank()) ? "127.0.0.1" : host.trim();
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(safeHost, NetworkProtocol.TCP.getDefaultPort()), PING_TIMEOUT_MS);
            s.setSoTimeout(PING_TIMEOUT_MS);
            PrintWriter writer = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
            BufferedReader reader = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            writer.println(JsonUtil.toJson(new Message(MessageType.PING)));
            String line = reader.readLine();
            if (line == null) {
                throw new IOException("TCP Server đóng kết nối không phản hồi.");
            }
            Message resp = JsonUtil.fromJson(line, Message.class);
            if (resp.getType() != MessageType.PONG) {
                throw new IOException("Phản hồi không hợp lệ từ TCP Server.");
            }
            return resp.getPayload();
        }
    }

    @Override
    public NetworkProtocol getProtocol() {
        return NetworkProtocol.TCP;
    }

    @Override
    public synchronized void connect(String host, String playerName) throws Exception {
        String safeHost = (host == null || host.isBlank()) ? "127.0.0.1" : host.trim();
        if (connected) {
            disconnectSilent();
        }

        Socket tcpSocket = new Socket();
        tcpSocket.connect(new InetSocketAddress(safeHost, NetworkProtocol.TCP.getDefaultPort()), CONNECT_TIMEOUT_MS);
        tcpSocket.setSoTimeout(CONNECT_TIMEOUT_MS);

        PrintWriter writer = new PrintWriter(new OutputStreamWriter(tcpSocket.getOutputStream(), StandardCharsets.UTF_8), true);
        BufferedReader reader = new BufferedReader(new InputStreamReader(tcpSocket.getInputStream(), StandardCharsets.UTF_8));

        // Handshake CONNECT_REQ -> CONNECT_ACK
        Message req = new Message(MessageType.CONNECT_REQ);
        req.setPlayerName(playerName);
        writer.println(JsonUtil.toJson(req));

        String ackLine = reader.readLine();
        if (ackLine == null) {
            tcpSocket.close();
            throw new IOException("TCP Server đóng kết nối trong lúc bắt tay.");
        }
        Message ack = JsonUtil.fromJson(ackLine, Message.class);
        if (ack.getType() != MessageType.CONNECT_ACK) {
            tcpSocket.close();
            throw new IOException("Phản hồi kết nối TCP không hợp lệ.");
        }

        // Bỏ timeout đọc sau khi đã handshake để chờ nhận gói tin dài hạn
        tcpSocket.setSoTimeout(0);

        this.socket = tcpSocket;
        this.out = writer;
        this.in = reader;
        this.connectedHost = safeHost;
        this.myPlayerId = ack.getPlayerId();
        this.myPlayerName = ack.getPlayerName() != null ? ack.getPlayerName() : playerName;
        this.connected = true;
        this.disconnecting.set(false);

        System.out.println("[TCP CLIENT] Đã kết nối tới " + safeHost + ":" + NetworkProtocol.TCP.getDefaultPort()
                + " (ID: " + myPlayerId + ")");

        if (onConnectSuccess != null) {
            Platform.runLater(() -> onConnectSuccess.accept(ack));
        }

        readerThread = new Thread(this::listenLoop, "TcpClient-Reader");
        readerThread.setDaemon(true);
        readerThread.start();
    }

    private void listenLoop() {
        try {
            String line;
            while (connected && in != null && (line = in.readLine()) != null) {
                if (line.isBlank()) continue;
                Message msg = JsonUtil.fromJson(line, Message.class);
                Platform.runLater(() -> dispatchMessage(msg));
            }
        } catch (IOException e) {
            if (connected) {
                System.out.println("[TCP CLIENT] Mất kết nối tới TCP Server: " + e.getMessage());
            }
        } finally {
            if (connected) {
                disconnect();
            }
        }
    }

    private void dispatchMessage(Message message) {
        if (message == null || message.getType() == null) return;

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
            case PONG -> {
                // Bỏ qua pong
            }
            default -> System.out.println("[TCP CLIENT] Nhận thông điệp không xác định: " + message.getType());
        }
    }

    private synchronized void send(Message msg) {
        if (!connected || out == null) return;
        try {
            out.println(JsonUtil.toJson(msg));
        } catch (Exception e) {
            if (onError != null) {
                Platform.runLater(() -> onError.accept("Lỗi gửi dữ liệu TCP: " + e.getMessage()));
            }
        }
    }

    @Override
    public void createRoom(String roomId, int maxPlayers) {
        Message msg = new Message(MessageType.CREATE_ROOM);
        msg.setRoomId(roomId);
        msg.setMaxPlayers(maxPlayers);
        send(msg);
    }

    @Override
    public void joinRoom(String roomId, int maxPlayers) {
        Message msg = new Message(MessageType.JOIN_ROOM);
        msg.setRoomId(roomId);
        msg.setMaxPlayers(maxPlayers);
        send(msg);
    }

    @Override
    public void startGame() {
        send(new Message(MessageType.START_GAME));
    }

    @Override
    public void playCards(List<Card> cards) {
        Message msg = new Message(MessageType.PLAY_CARDS);
        msg.setCards(cards);
        send(msg);
    }

    @Override
    public void passTurn() {
        send(new Message(MessageType.PASS_TURN));
    }

    @Override
    public void disconnect() {
        if (!disconnecting.compareAndSet(false, true)) {
            return;
        }
        cleanupResources();
        if (onDisconnected != null) {
            Platform.runLater(onDisconnected);
        }
    }

    @Override
    public void disconnectSilent() {
        disconnecting.set(true);
        cleanupResources();
    }

    private void cleanupResources() {
        connected = false;
        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
        if (readerThread != null) {
            readerThread.interrupt();
            readerThread = null;
        }
        socket = null;
        out = null;
        in = null;
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    @Override
    public String getConnectedHost() {
        return connectedHost;
    }

    @Override
    public String getMyPlayerId() {
        return myPlayerId;
    }

    @Override
    public String getMyPlayerName() {
        return myPlayerName;
    }

    @Override
    public void setOnConnectSuccess(Consumer<Message> handler) {
        this.onConnectSuccess = handler;
    }

    @Override
    public void setOnRoomInfo(Consumer<Message> handler) {
        this.onRoomInfo = handler;
    }

    @Override
    public void setOnGameStarted(Consumer<Message> handler) {
        this.onGameStarted = handler;
    }

    @Override
    public void setOnRoundUpdate(Consumer<Message> handler) {
        this.onRoundUpdate = handler;
    }

    @Override
    public void setOnNewRound(Consumer<Message> handler) {
        this.onNewRound = handler;
    }

    @Override
    public void setOnTurnAlert(Consumer<Message> handler) {
        this.onTurnAlert = handler;
    }

    @Override
    public void setOnGameOver(Consumer<Message> handler) {
        this.onGameOver = handler;
    }

    @Override
    public void setOnError(Consumer<String> handler) {
        this.onError = handler;
    }

    @Override
    public void setOnDisconnected(Runnable handler) {
        this.onDisconnected = handler;
    }
}
