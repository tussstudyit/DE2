package com.example.tienlen.common.rmi;

import com.example.tienlen.common.model.Card;
import com.example.tienlen.common.network.Message;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/**
 * Interface Remote Service thuần Java RMI của hệ thống Tiến Lên Online.
 * Một RMI Server quản lý toàn bộ phòng chơi, luật chơi và trạng thái ván bài;
 * các máy Client trong mạng LAN / Hotspot điện thoại gọi phương thức từ xa qua RMI Registry.
 */
public interface ITienLenService extends Remote {
    String SERVICE_NAME = "TienLenRmiService";
    int DEFAULT_RMI_PORT = 1099;
    int DEFAULT_SERVICE_PORT = 1100;

    /**
     * Kiểm tra kết nối nhanh tới RMI Server (dùng để kiểm tra thông mạng LAN/Firewall).
     */
    String ping() throws RemoteException;

    /**
     * Đăng ký người chơi và cung cấp đối tượng RMI Callback để Server thông báo thời gian thực.
     *
     * @param playerName Tên hiển thị của người chơi
     * @param callback   Đối tượng RMI Callback phía Client
     * @return playerId duy nhất được Server cấp phát
     */
    String registerPlayer(String playerName, ITienLenClientCallback callback) throws RemoteException;

    /**
     * Tạo phòng chơi mới (2 đến 4 người).
     */
    void createRoom(String roomId, String playerId, int maxPlayers) throws RemoteException;

    /**
     * Tham gia phòng theo mã 6 chữ số hoặc ghép nhanh (roomId == null/rỗng).
     */
    void joinRoom(String roomId, String playerId, int maxPlayers) throws RemoteException;

    /**
     * Chủ phòng bắt đầu ván đấu khi đã có từ 2 người trở lên.
     */
    void startGame(String roomId, String playerId) throws RemoteException;

    /**
     * Đánh các lá bài đã chọn ra giữa bàn.
     */
    void playCards(String roomId, String playerId, List<Card> cards) throws RemoteException;

    /**
     * Bỏ lượt trong vòng đánh hiện tại.
     */
    void passTurn(String roomId, String playerId) throws RemoteException;

    /**
     * Rời khỏi phòng chơi hiện tại.
     */
    void leaveRoom(String roomId, String playerId) throws RemoteException;

    /**
     * Ngắt kết nối người chơi khỏi Server.
     */
    void disconnect(String playerId) throws RemoteException;

    /**
     * Lấy các sự kiện đang chờ của người chơi (vừa làm heartbeat, vừa dự phòng khi
     * Windows Firewall trên máy Client chặn kết nối RMI Callback đi vào).
     */
    List<Message> pollEvents(String playerId) throws RemoteException;
}
