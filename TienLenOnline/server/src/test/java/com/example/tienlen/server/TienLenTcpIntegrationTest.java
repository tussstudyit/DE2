package com.example.tienlen.server;

import com.example.tienlen.common.model.Card;
import com.example.tienlen.common.network.JsonUtil;
import com.example.tienlen.common.network.Message;
import com.example.tienlen.common.network.MessageType;
import com.example.tienlen.server.tcp.TienLenTcpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

public class TienLenTcpIntegrationTest {
    private static final int TEST_PORT = 9999;
    private static TienLenTcpServer server;
    private static Thread serverThread;

    @BeforeAll
    public static void setup() throws Exception {
        server = new TienLenTcpServer(TEST_PORT);
        serverThread = new Thread(server::start, "TestTcpServer");
        serverThread.setDaemon(true);
        serverThread.start();
        Thread.sleep(300);
    }

    @AfterAll
    public static void teardown() {
        if (server != null) {
            server.stop();
        }
    }

    static class MockTcpClient {
        Socket socket;
        PrintWriter out;
        BufferedReader in;
        final List<Message> inbox = new CopyOnWriteArrayList<>();
        volatile boolean running = true;
        String playerId;
        List<Card> hand = new ArrayList<>();

        public MockTcpClient(String name) throws Exception {
            socket = new Socket("127.0.0.1", TEST_PORT);
            out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));

            Thread reader = new Thread(() -> {
                try {
                    String line;
                    while (running && (line = in.readLine()) != null) {
                        Message m = JsonUtil.fromJson(line, Message.class);
                        inbox.add(m);
                    }
                } catch (Exception ignored) {
                }
            });
            reader.setDaemon(true);
            reader.start();

            Message req = new Message(MessageType.CONNECT_REQ);
            req.setPlayerName(name);
            send(req);

            Message ack = waitFor(MessageType.CONNECT_ACK, 2);
            assertNotNull(ack);
            assertEquals(MessageType.CONNECT_ACK, ack.getType());
            this.playerId = ack.getPlayerId();
        }

        void send(Message m) {
            out.println(JsonUtil.toJson(m));
        }

        Message waitFor(MessageType type, int timeoutSeconds) throws InterruptedException {
            long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
            while (System.currentTimeMillis() < deadline) {
                for (int i = 0; i < inbox.size(); i++) {
                    Message m = inbox.get(i);
                    if (m != null && m.getType() == type) {
                        inbox.remove(i);
                        return m;
                    }
                }
                Thread.sleep(40);
            }
            return null;
        }

        void close() {
            running = false;
            try {
                socket.close();
            } catch (Exception ignored) {
            }
        }
    }

    @Test
    public void testTcpPingPong() throws Exception {
        try (Socket s = new Socket("127.0.0.1", TEST_PORT)) {
            PrintWriter out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            out.println(JsonUtil.toJson(new Message(MessageType.PING)));
            String line = in.readLine();
            assertNotNull(line);
            Message pong = JsonUtil.fromJson(line, Message.class);
            assertEquals(MessageType.PONG, pong.getType());
            assertTrue(pong.getPayload().startsWith("PONG|TCP|"));
        }
    }

    @Test
    public void testTwoPlayerTcpGameFlow() throws Exception {
        MockTcpClient c1 = new MockTcpClient("Alice");
        MockTcpClient c2 = new MockTcpClient("Bob");

        try {
            Message createMsg = new Message(MessageType.CREATE_ROOM);
            createMsg.setRoomId("TCP2P1");
            createMsg.setMaxPlayers(2);
            c1.send(createMsg);

            assertNotNull(c1.waitFor(MessageType.ROOM_INFO, 2));

            Message joinMsg = new Message(MessageType.JOIN_ROOM);
            joinMsg.setRoomId("TCP2P1");
            joinMsg.setMaxPlayers(2);
            c2.send(joinMsg);

            Message start1 = c1.waitFor(MessageType.GAME_STARTED, 3);
            Message start2 = c2.waitFor(MessageType.GAME_STARTED, 3);

            assertNotNull(start1);
            assertNotNull(start2);
            assertEquals(13, start1.getCards().size());
            assertEquals(13, start2.getCards().size());
            c1.hand = start1.getCards();
            c2.hand = start2.getCards();

            MockTcpClient first = start1.getCurrentTurnPlayerId().equals(c1.playerId) ? c1 : c2;
            MockTcpClient second = first == c1 ? c2 : c1;

            assertNotNull(first.waitFor(MessageType.TURN_ALERT, 2));

            Card cardToPlay = first.hand.get(0);
            Message playMsg = new Message(MessageType.PLAY_CARDS);
            playMsg.setCards(List.of(cardToPlay));
            first.send(playMsg);

            Message update1 = first.waitFor(MessageType.ROUND_UPDATE, 2);
            Message update2 = second.waitFor(MessageType.ROUND_UPDATE, 2);
            assertNotNull(update1);
            assertNotNull(update2);
            assertEquals(1, update1.getCards().size());
            assertEquals(cardToPlay.displayText(), update1.getCards().get(0).displayText());
            assertEquals(second.playerId, update1.getCurrentTurnPlayerId());
        } finally {
            c1.close();
            c2.close();
        }
    }

    @Test
    public void testFourPlayerTcpGameFlow() throws Exception {
        MockTcpClient c1 = new MockTcpClient("Player1");
        MockTcpClient c2 = new MockTcpClient("Player2");
        MockTcpClient c3 = new MockTcpClient("Player3");
        MockTcpClient c4 = new MockTcpClient("Player4");

        try {
            Message createMsg = new Message(MessageType.CREATE_ROOM);
            createMsg.setRoomId("TCP4P1");
            createMsg.setMaxPlayers(4);
            c1.send(createMsg);
            assertNotNull(c1.waitFor(MessageType.ROOM_INFO, 2));

            for (MockTcpClient c : List.of(c2, c3, c4)) {
                Message join = new Message(MessageType.JOIN_ROOM);
                join.setRoomId("TCP4P1");
                join.setMaxPlayers(4);
                c.send(join);
            }

            assertEquals(13, c1.waitFor(MessageType.GAME_STARTED, 3).getCards().size());
            assertEquals(13, c2.waitFor(MessageType.GAME_STARTED, 3).getCards().size());
            assertEquals(13, c3.waitFor(MessageType.GAME_STARTED, 3).getCards().size());
            assertEquals(13, c4.waitFor(MessageType.GAME_STARTED, 3).getCards().size());
        } finally {
            c1.close();
            c2.close();
            c3.close();
            c4.close();
        }
    }

    @Test
    public void testEarlyStartByHostWithTwoPlayersInFourPlayerRoom() throws Exception {
        MockTcpClient c1 = new MockTcpClient("Host");
        MockTcpClient c2 = new MockTcpClient("Guest");

        try {
            Message createMsg = new Message(MessageType.CREATE_ROOM);
            createMsg.setRoomId("100005");
            createMsg.setMaxPlayers(4);
            c1.send(createMsg);
            assertNotNull(c1.waitFor(MessageType.ROOM_INFO, 2));

            Message join = new Message(MessageType.JOIN_ROOM);
            join.setRoomId("100005");
            join.setMaxPlayers(4);
            c2.send(join);
            assertNotNull(c2.waitFor(MessageType.ROOM_INFO, 2));

            c1.send(new Message(MessageType.START_GAME));

            Message s1 = c1.waitFor(MessageType.GAME_STARTED, 3);
            Message s2 = c2.waitFor(MessageType.GAME_STARTED, 3);
            assertNotNull(s1);
            assertNotNull(s2);
            assertEquals(13, s1.getCards().size());
            assertEquals(13, s2.getCards().size());
        } finally {
            c1.close();
            c2.close();
        }
    }

    @Test
    public void testRoomErrorsAndInvalidMoveRejectedByTcpServer() throws Exception {
        MockTcpClient c1 = new MockTcpClient("Tester1");
        MockTcpClient c2 = new MockTcpClient("Tester2");

        try {
            Message create = new Message(MessageType.CREATE_ROOM);
            create.setRoomId("100006");
            create.setMaxPlayers(2);
            c1.send(create);
            assertNotNull(c1.waitFor(MessageType.ROOM_INFO, 2));

            Message dup = new Message(MessageType.CREATE_ROOM);
            dup.setRoomId("100006");
            dup.setMaxPlayers(2);
            c2.send(dup);
            Message errDup = c2.waitFor(MessageType.ERROR_MSG, 2);
            assertNotNull(errDup);
            assertTrue(errDup.getPayload().contains("đã tồn tại"));

            Message notFound = new Message(MessageType.JOIN_ROOM);
            notFound.setRoomId("999999");
            c2.send(notFound);
            Message errNotFound = c2.waitFor(MessageType.ERROR_MSG, 2);
            assertNotNull(errNotFound);
            assertTrue(errNotFound.getPayload().contains("Không tìm thấy"));

            Message join = new Message(MessageType.JOIN_ROOM);
            join.setRoomId("100006");
            join.setMaxPlayers(2);
            c2.send(join);

            Message s1 = c1.waitFor(MessageType.GAME_STARTED, 3);
            Message s2 = c2.waitFor(MessageType.GAME_STARTED, 3);
            assertNotNull(s1);
            assertNotNull(s2);

            MockTcpClient firstPlayer = s1.getCurrentTurnPlayerId().equals(c1.playerId) ? c1 : c2;
            List<Card> firstHand = s1.getCurrentTurnPlayerId().equals(c1.playerId) ? s1.getCards() : s2.getCards();

            Card cA = firstHand.get(0);
            Card cB = firstHand.stream().filter(c -> c.getRankValue() != cA.getRankValue()).findFirst().orElse(null);
            if (cB != null) {
                Message invalidPlay = new Message(MessageType.PLAY_CARDS);
                invalidPlay.setCards(List.of(cA, cB));
                firstPlayer.send(invalidPlay);

                Message err = firstPlayer.waitFor(MessageType.ERROR_MSG, 2);
                assertNotNull(err);
                assertTrue(err.getPayload().contains("không hợp lệ") || err.getPayload().contains("không thể đè"));
            }
        } finally {
            c1.close();
            c2.close();
        }
    }
}
