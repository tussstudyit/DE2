package com.example.tienlen.client.network;

import com.example.tienlen.common.model.Card;
import com.example.tienlen.common.network.Message;
import com.example.tienlen.common.network.NetworkProtocol;
import java.util.List;
import java.util.function.Consumer;

/**
 * Giao diện chung cho tầng truyền thông phía Client (hỗ trợ Java RMI và TCP Socket).
 */
public interface GameClientTransport {
    NetworkProtocol getProtocol();

    void connect(String host, String playerName) throws Exception;

    void createRoom(String roomId, int maxPlayers);

    void joinRoom(String roomId, int maxPlayers);

    void startGame();

    void playCards(List<Card> cards);

    void passTurn();

    void disconnect();

    void disconnectSilent();

    boolean isConnected();

    String getConnectedHost();

    String getMyPlayerId();

    String getMyPlayerName();

    void setOnConnectSuccess(Consumer<Message> handler);

    void setOnRoomInfo(Consumer<Message> handler);

    void setOnGameStarted(Consumer<Message> handler);

    void setOnRoundUpdate(Consumer<Message> handler);

    void setOnNewRound(Consumer<Message> handler);

    void setOnTurnAlert(Consumer<Message> handler);

    void setOnGameOver(Consumer<Message> handler);

    void setOnError(Consumer<String> handler);

    void setOnDisconnected(Runnable handler);
}
