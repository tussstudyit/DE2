# Tiến Lên Miền Nam Online — Java RMI (Mạng LAN / Hotspot)

Ứng dụng chơi bài Tiến Lên Miền Nam qua mạng xây dựng **thuần Java RMI (Remote Method Invocation)**, tối ưu để 2 đến 4 laptop chơi chung qua **Điểm phát sóng di động (Hotspot điện thoại)** hoặc mạng LAN.

## Cấu trúc dự án

```text
TienLenOnline/
├── common/                     # Model (Card, Player, Deck), Luật Tiến Lên, Interface RMI & NetworkUtil
├── server/
│   ├── game/                   # GameRoom, RoomManager, IPlayerSession
│   └── rmi/                    # RmiServerApplication, TienLenRmiServer, TienLenServiceImpl, RmiPlayerSession
├── client/
│   ├── network/rmi/            # RmiGameClient, TienLenClientCallbackImpl
│   ├── ui/                     # JavaFX: LobbyView, GameView, HandView, CardView, PlayerView
│   └── Main, ClientLauncher, GameController
├── dist-client/                # Gói Client di động (chạy trực tiếp bằng Chay_TienLen_Client.bat)
└── open-rmi-firewall.ps1       # Script mở cổng Firewall TCP 1099 & 1100 cho máy chủ
```

## Cấu hình mạng Java RMI
- **RMI Registry:** cổng `1099` (`TienLenRmiService`)
- **Remote Service Object:** cổng cố định `1100`
- **Tự động lọc card ảo:** Ưu tiên IP Wi-Fi thật (Hotspot điện thoại), bỏ qua VMware / VirtualBox / Hyper-V / Radmin VPN.
- **RMI Callback bất đồng bộ + chống chặn Firewall:** Đẩy trạng thái ván bài thời gian thực qua `ITienLenClientCallback`, tự động chuyển dự phòng sang `pollEvents()` nếu Firewall máy Client chặn cổng vào mà không làm lag bàn chơi.

## Cách chạy 2–4 laptop qua Hotspot điện thoại

### 1. Trên Laptop 1 (Máy chạy Server)
1. Kết nối vào Wi-Fi Hotspot điện thoại.
2. (Lần đầu) Chạy PowerShell **Run as Administrator** để mở cổng RMI:
   ```powershell
   powershell -ExecutionPolicy Bypass -File open-rmi-firewall.ps1
   ```
3. Chạy `Server RMI` trong IntelliJ (`com.example.tienlen.server.rmi.RmiServerApplication`) hoặc bằng lệnh:
   ```powershell
   mvn exec:java -pl server
   ```
4. Ghi lại **`IP LAN đã gắn`** hiển thị trên console (ví dụ `192.168.43.10`).
5. Mở `Client` (`ClientLauncher` hoặc `dist-client\Chay_TienLen_Client.bat`), tạo bàn 2–4 người và lấy **Mã bàn 6 số**.

### 2. Trên Laptop 2, 3, 4 (Các máy người chơi khác)
1. Kết nối vào cùng Wi-Fi Hotspot điện thoại.
2. Clone dự án về máy (chỉ cần máy có **Java 21**, không cần IntelliJ hay Maven):
   ```powershell
   git clone https://github.com/tussstudyit/DE2.git
   ```
3. Mở thư mục `DE2\TienLenOnline\dist-client` và nháy đúp **`Chay_TienLen_Client.bat`**.
4. Nhập **IP LAN của Laptop 1** vào ô `IP RMI Server`, bấm nút **`Thử`** để kiểm tra kết nối, nhập **Mã bàn 6 số** rồi bấm **Vào bàn**.

## Build lại gói `dist-client` sau khi sửa code
```powershell
mvn clean package -DskipTests
```
