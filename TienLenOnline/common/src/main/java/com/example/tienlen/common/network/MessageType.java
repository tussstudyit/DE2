package com.example.tienlen.common.network;

/**
 * Các loại thông điệp trao đổi trong hệ thống Tiến Lên Online (hỗ trợ cả Java RMI và TCP Socket).
 */
public enum MessageType {
    PING,               // Kiểm tra kết nối nhanh tới TCP Server
    PONG,               // Phản hồi kiểm tra kết nối từ TCP Server
    CONNECT_REQ,        // Client gửi tên người chơi khi kết nối TCP
    CONNECT_ACK,        // Server xác nhận kết nối và cấp phát playerId
    CREATE_ROOM,        // Client yêu cầu tạo phòng (2-4 người)
    JOIN_ROOM,          // Client yêu cầu vào phòng có sẵn hoặc ghép nhanh
    START_GAME,         // Chủ phòng yêu cầu bắt đầu ván đấu khi đủ từ 2 người
    ROOM_INFO,          // Server cập nhật danh sách người chơi và trạng thái phòng
    GAME_STARTED,       // Bắt đầu ván đấu (chia bài 13 lá tự động, chọn ngẫu nhiên người đi đầu)
    PLAY_CARDS,         // Client gửi bài muốn đánh / Server thông báo bài vừa được đánh
    PASS_TURN,          // Client bỏ lượt / Server thông báo người chơi bỏ lượt
    ROUND_UPDATE,       // Server cập nhật bài trên bàn và lượt đánh tiếp theo
    NEW_ROUND,          // Hết vòng (mọi người đều bỏ lượt), mở vòng đánh mới
    TURN_ALERT,         // Server cảnh báo trực tiếp đến client khi đến lượt đánh
    GAME_OVER,          // Kết thúc ván, thông báo người thắng và tổng kết
    ERROR_MSG           // Server gửi thông báo lỗi (đánh bài sai luật, trùng mã phòng...)
}
