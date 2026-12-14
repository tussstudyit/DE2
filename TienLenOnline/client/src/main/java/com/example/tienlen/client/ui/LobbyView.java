package com.example.tienlen.client.ui;

import com.example.tienlen.common.network.NetworkProtocol;
import com.example.tienlen.common.network.NetworkUtil;
import java.util.Random;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Màn hình sảnh chờ hỗ trợ Java RMI và TCP Socket, tối ưu mạng LAN / Hotspot điện thoại. */
public class LobbyView extends StackPane {
    private static final String AUTO_PROTOCOL_LABEL = "Tự động (RMI / TCP)";

    private final TextField nameField = new TextField();
    private final TextField serverHostField = new TextField();
    private final Button testConnectionButton = new Button("Thử");
    private final ComboBox<String> protocolCombo = new ComboBox<>();
    private final ComboBox<String> modeCombo = new ComboBox<>();
    private final TextField roomIdField = new TextField();
    private final Button randomCodeButton = new Button("Đổi mã");
    private final Button createRoomButton = new Button("Tạo bàn");
    private final Button joinRoomButton = new Button("Vào bàn");
    private final Button quickJoinButton = new Button("Chơi nhanh");
    private final Label statusLabel = new Label();
    private final Random random = new Random();

    public LobbyView() {
        getStyleClass().add("game-root");
        setPadding(new Insets(28));

        Label title = new Label("Tiến Lên Online");
        title.getStyleClass().add("lobby-title");
        Label subtitle = new Label("Java RMI & TCP Socket — Mạng LAN / Hotspot");
        subtitle.getStyleClass().add("lobby-subtitle");

        nameField.setText("Người chơi " + (100 + random.nextInt(900)));
        nameField.setPromptText("Tên người chơi");

        String localLanIp = NetworkUtil.getLocalLanIp();
        serverHostField.setText(resolveDefaultServerHost(localLanIp));
        serverHostField.setPromptText("Nhập IP LAN máy chủ (vd: " + localLanIp + ")");

        testConnectionButton.getStyleClass().add("field-button");
        HBox hostField = new HBox(7, serverHostField, testConnectionButton);
        HBox.setHgrow(serverHostField, Priority.ALWAYS);

        protocolCombo.getItems().addAll(
                AUTO_PROTOCOL_LABEL,
                NetworkProtocol.RMI.toString(),
                NetworkProtocol.TCP.toString()
        );
        protocolCombo.setValue(AUTO_PROTOCOL_LABEL);
        protocolCombo.setMaxWidth(Double.MAX_VALUE);

        modeCombo.getItems().addAll("Bàn 4 người", "Bàn 3 người", "Bàn 2 người");
        modeCombo.setValue("Bàn 4 người");
        modeCombo.setMaxWidth(Double.MAX_VALUE);

        if (com.example.tienlen.client.ClientInstanceDetector.getInstanceNumber() > 1) {
            roomIdField.setText(com.example.tienlen.client.ClientInstanceDetector.getLastRoomCode());
        } else {
            generateRandomRoomCode();
        }
        roomIdField.setPromptText("Mã bàn 6 số");

        randomCodeButton.getStyleClass().add("field-button");
        randomCodeButton.setOnAction(event -> generateRandomRoomCode());
        HBox roomField = new HBox(7, roomIdField, randomCodeButton);
        HBox.setHgrow(roomIdField, Priority.ALWAYS);

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(12);
        form.setAlignment(Pos.CENTER);
        addFormRow(form, 0, "Tên", nameField);
        addFormRow(form, 1, "IP Server", hostField);
        addFormRow(form, 2, "Giao thức", protocolCombo);
        addFormRow(form, 3, "Số người", modeCombo);
        addFormRow(form, 4, "Mã bàn", roomField);

        createRoomButton.getStyleClass().addAll("game-button", "primary-button");
        joinRoomButton.getStyleClass().addAll("game-button", "secondary-button");
        quickJoinButton.getStyleClass().add("link-button");
        createRoomButton.setMaxWidth(Double.MAX_VALUE);
        joinRoomButton.setMaxWidth(Double.MAX_VALUE);

        HBox mainActions = new HBox(8, createRoomButton, joinRoomButton);
        mainActions.setAlignment(Pos.CENTER);
        HBox.setHgrow(createRoomButton, Priority.ALWAYS);
        HBox.setHgrow(joinRoomButton, Priority.ALWAYS);

        statusLabel.getStyleClass().add("lobby-status");
        statusLabel.setWrapText(true);
        statusLabel.setText("IP máy này: " + localLanIp + " — Sẵn sàng kết nối RMI / TCP");

        VBox panel = new VBox(16, title, subtitle, form, mainActions, quickJoinButton, statusLabel);
        panel.getStyleClass().add("lobby-panel");
        panel.setAlignment(Pos.CENTER);
        panel.setMaxWidth(450);
        panel.setPadding(new Insets(26));

        getChildren().add(panel);
    }

    private void addFormRow(GridPane grid, int row, String labelText, javafx.scene.Node field) {
        Label label = new Label(labelText);
        label.getStyleClass().add("form-label");
        grid.add(label, 0, row);
        grid.add(field, 1, row);
        if (field instanceof javafx.scene.layout.Region region) {
            GridPane.setHgrow(region, Priority.ALWAYS);
        }
    }

    public void generateRandomRoomCode() {
        String code = String.valueOf(100000 + random.nextInt(900000));
        roomIdField.setText(code);
        com.example.tienlen.client.ClientInstanceDetector.saveLastRoomCode(code);
    }

    public String getPlayerName() {
        return nameField.getText().trim();
    }

    public void setPlayerName(String name) {
        nameField.setText(name);
    }

    /**
     * Trả về giao thức người dùng chọn, hoặc null nếu đang để chế độ Tự động (RMI / TCP).
     */
    public NetworkProtocol getSelectedProtocol() {
        String selected = protocolCombo.getValue();
        if (selected == null || AUTO_PROTOCOL_LABEL.equals(selected)) {
            return null;
        }
        if (selected.contains("TCP")) {
            return NetworkProtocol.TCP;
        }
        return NetworkProtocol.RMI;
    }

    public int getPlayerCount() {
        String selected = modeCombo.getValue();
        if (selected == null) {
            return 4;
        }
        if (selected.contains("2 người")) {
            return 2;
        }
        if (selected.contains("3 người")) {
            return 3;
        }
        return 4;
    }

    public String getRoomId() {
        return roomIdField.getText().trim();
    }

    public String getServerHost() {
        String host = serverHostField.getText().trim();
        return host.isBlank() ? NetworkUtil.getLocalLanIp() : host;
    }

    private String resolveDefaultServerHost(String localLanIp) {
        String propHost = System.getProperty("tienlen.server.host");
        if (propHost != null && !propHost.isBlank()) {
            return propHost.trim();
        }
        String lastHost = com.example.tienlen.client.ClientInstanceDetector.getLastServerHost();
        if (lastHost != null && !lastHost.isBlank()
                && !"127.0.0.1".equals(lastHost)
                && !"localhost".equalsIgnoreCase(lastHost)
                && isSameSubnet(lastHost, localLanIp)) {
            return lastHost;
        }
        return localLanIp;
    }

    private boolean isSameSubnet(String ip1, String ip2) {
        if (ip1 == null || ip2 == null) return false;
        int dot1 = ip1.lastIndexOf('.');
        int dot2 = ip2.lastIndexOf('.');
        if (dot1 <= 0 || dot2 <= 0) return false;
        return ip1.substring(0, dot1).equals(ip2.substring(0, dot2));
    }

    public void setRoomId(String roomId) {
        roomIdField.setText(roomId);
    }

    public Button getTestConnectionButton() {
        return testConnectionButton;
    }

    public Button getCreateRoomButton() {
        return createRoomButton;
    }

    public Button getJoinRoomButton() {
        return joinRoomButton;
    }

    public Button getQuickJoinButton() {
        return quickJoinButton;
    }

    public void setStatus(String message) {
        statusLabel.getStyleClass().remove("status-error");
        statusLabel.setText(message);
    }

    public void setErrorStatus(String message) {
        if (!statusLabel.getStyleClass().contains("status-error")) {
            statusLabel.getStyleClass().add("status-error");
        }
        statusLabel.setText(message);
    }

    public void setBusy(boolean busy) {
        createRoomButton.setDisable(busy);
        joinRoomButton.setDisable(busy);
        quickJoinButton.setDisable(busy);
        testConnectionButton.setDisable(busy);
        nameField.setDisable(busy);
        serverHostField.setDisable(busy);
        protocolCombo.setDisable(busy);
        modeCombo.setDisable(busy);
        roomIdField.setDisable(busy);
        randomCodeButton.setDisable(busy);
    }
}
