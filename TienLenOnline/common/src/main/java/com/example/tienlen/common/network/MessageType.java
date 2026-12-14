package com.example.tienlen.common.network;

/**
 * Các loại thông điệp trạng thái ván bài trao đổi qua Java RMI Callback / Event Queue.
 */
public enum MessageType {
    CONNECT_ACK,        // Server xác nhận kết nối RMI và cấp phát playerId
    ROOM_INFO,          // Server cập nhật danh sách người chơi và trạng thái phòng
    GAME_STARTED,       // Bắt đầu ván đấu (chia bài 13 lá tự động, chọn ngẫu nhiên người đi đầu)
    PLAY_CARDS,         // Thông báo bài vừa được đánh
    PASS_TURN,          // Thông báo người chơi bỏ lượt
    ROUND_UPDATE,       // Server cập nhật bài trên bàn và lượt đánh tiếp theo
    NEW_ROUND,          // Hết vòng (mọi người đều bỏ lượt), mở vòng đánh mới
    TURN_ALERT,         // Server cảnh báo trực tiếp đến client khi đến lượt đánh
    GAME_OVER,          // Kết thúc ván, thông báo người thắng và tổng kết
    ERROR_MSG           // Server gửi thông báo lỗi (đánh bài sai luật, trùng mã phòng...)
}
