# Tiến Lên Miền Nam Online — Java RMI & TCP Socket (Mạng LAN / Hotspot)

Ứng dụng chơi bài Tiến Lên Miền Nam qua mạng hỗ trợ **2 giao thức truyền thông**:
1. **Java RMI** (cổng Registry `1099`, cổng Service `1100`) — Gọi phương thức từ xa + RMI Callback.
2. **TCP Socket** (cổng `8888`) — Truyền thông điệp JSON từng dòng qua kết nối TCP tin cậy.

Cả hai giao thức dùng chung lõi xử lý phòng chơi (`GameRoom`, `RoomManager`) và luật Tiến Lên Miền Nam (`TienLenRule`), tối ưu để 2–4 laptop chơi chung qua **Điểm phát sóng di động (Hotspot điện thoại)** hoặc mạng LAN.

## Cấu trúc dự án

```text
TienLenOnline/
├── common/                     # Model (Card, Player, Deck), Luật Tiến Lên, RMI Interfaces, JsonUtil, NetworkUtil
├── server/
│   ├── game/                   # GameRoom, RoomManager, IPlayerSession (dùng chung)
│   ├── rmi/                    # RmiServerApplication, TienLenRmiServer, TienLenServiceImpl, RmiPlayerSession
│   └── tcp/                    # TcpServerApplication, TienLenTcpServer, ClientHandler
├── client/
│   ├── network/
│   │   ├── rmi/                # RmiGameClient, TienLenClientCallbackImpl
│   │   └── tcp/                # TcpGameClient
│   ├── ui/                     # JavaFX: LobbyView, GameView, HandView, CardView, PlayerView
│   └── Main, ClientLauncher, GameController
├── dist-client/                # Gói Client di động (chạy trực tiếp bằng Chay_TienLen_Client.bat)
└── open-rmi-firewall.ps1       # Script mở cổng Firewall TCP 1099, 1100 và 8888 cho máy chủ
```

## Cấu hình chạy trong IntelliJ IDEA (Edit Configurations)

| Tên cấu hình | Main class | Cổng | Vai trò |
| :--- | :--- | :---: | :--- |
| **Server RMI** | `com.example.tienlen.server.rmi.RmiServerApplication` | `1099` / `1100` | Máy chủ Java RMI |
| **Server TCP** | `com.example.tienlen.server.tcp.TcpServerApplication` | `8888` | Máy chủ TCP Socket (JSON) |
| **Client** | `com.example.tienlen.client.ClientLauncher` | — | Ứng dụng người chơi (tự nhận diện hoặc chọn RMI / TCP) |

## Cách chạy 2–4 laptop qua Hotspot điện thoại

### 1. Trên Laptop 1 (Máy chủ)
1. Kết nối vào Wi-Fi Hotspot điện thoại.
2. (Lần đầu) Mở PowerShell **Run as Administrator** mở cổng Firewall cho cả RMI và TCP:
   ```powershell
   powershell -ExecutionPolicy Bypass -File open-rmi-firewall.ps1
   ```
3. Chọn chạy **`Server RMI`** (hoặc **`Server TCP`**) trong IntelliJ (hoặc `mvn exec:java -pl server -Prmi` / `-Ptcp`).
4. Ghi lại **IP LAN** in trên console (ví dụ `10.196.122.19`).
5. Mở **`Client`** (ô IP Server tự động điền sẵn IP LAN) → chọn bàn 2–4 người → bấm **Tạo bàn**.

### 2. Trên Laptop 2, 3, 4 (Các máy người chơi khác)
1. Kết nối vào cùng Wi-Fi Hotspot điện thoại.
2. Clone dự án về máy (chỉ cần có **Java 21**):
   ```powershell
   git clone https://github.com/tussstudyit/DE2.git
   ```
3. Mở `DE2\TienLenOnline\dist-client` → nháy đúp **`Chay_TienLen_Client.bat`**.
4. Nhập **IP LAN của Laptop 1**, để giao thức **`Tự động (RMI / TCP)`** (hoặc chọn đích danh `Java RMI` / `TCP Socket`), bấm **`Thử`** kiểm tra kết nối, nhập **Mã bàn 6 số** rồi bấm **Vào bàn**.

## Build & kiểm thử toàn bộ (RMI + TCP)
```powershell
mvn clean package
```
