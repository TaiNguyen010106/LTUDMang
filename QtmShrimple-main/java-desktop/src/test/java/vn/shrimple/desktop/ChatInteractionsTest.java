package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.swing.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChatInteractionsTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    static ObjectNode pollMessage() throws Exception {
        return (ObjectNode) JSON.readTree("""
            {"_id":"poll-1","conversationId":"conversation-1","senderId":"peer","messageType":"poll",
             "poll":{"question":"Chọn thời gian?","createdBy":"peer","allowMultiple":false,"closed":false,
             "options":[{"id":"a","text":"Buổi sáng","votes":[]},{"id":"b","text":"Buổi chiều","votes":["peer"]}]}}
            """);
    }
    static <T> T edt(Callable<T> action) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) return action.call();
        var future = new FutureTask<>(action); SwingUtilities.invokeAndWait(future); return future.get();
    }
    static Object field(Object target, String name) throws Exception {
        var field = target.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(target);
    }
    static void set(Object target, String name, Object value) throws Exception {
        var field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }
    static Object call(Object target, String name, Class<?>[] types, Object... values) throws Exception {
        var method = target.getClass().getDeclaredMethod(name, types); method.setAccessible(true); return method.invoke(target, values);
    }
    @SuppressWarnings("unchecked") static DefaultListModel<JsonNode> model(ChatPanel chat) throws Exception {
        return (DefaultListModel<JsonNode>) field(chat, "messages");
    }
    @SuppressWarnings("unchecked") static JList<JsonNode> list(ChatPanel chat) throws Exception { return (JList<JsonNode>) field(chat, "messageList"); }
    static ChatPanel chat(String base, JsonNode message) throws Exception {
        var api = new ShrimpleApi(base); set(api, "accessToken", "fixture-access-token");
        var chat = new ChatPanel(api, new DesktopConfig(base, "http://127.0.0.1:5173"), JSON.readTree("{\"_id\":\"me\"}"));
        set(chat, "active", JSON.readTree("{\"_id\":\"conversation-1\",\"isGroup\":true,\"participants\":[{\"_id\":\"me\",\"role\":\"member\"},{\"_id\":\"peer\"}],\"group\":{\"createdBy\":\"peer\"}}"));
        model(chat).addElement(message); list(chat).setSize(650, 700); list(chat).setSelectedIndex(0); return chat;
    }
    static JComponent action(Component component, String value) {
        if (component instanceof JComponent view && value.equals(view.getClientProperty("chat-action"))) return view;
        if (component instanceof Container container) for (Component child : container.getComponents()) {
            JComponent found = action(child, value); if (found != null) return found;
        }
        return null;
    }
    static Component render(ChatPanel chat) throws Exception {
        var list = list(chat); return list.getCellRenderer().getListCellRendererComponent(list, model(chat).get(0), 0, true, false);
    }
    static void clickOption(ChatPanel chat, String optionId) throws Exception {
        var list = list(chat); Rectangle bounds = list.getCellBounds(0, 0); Component row = render(chat);
        ChatCellActions.at(row, bounds.getSize(), new Point());
        var option = action(row, "vote:" + optionId); assertNotNull(option);
        Point point = SwingUtilities.convertPoint(option, new Point(option.getWidth() / 2, option.getHeight() / 2), row);
        var event = new MouseEvent(list, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(), 0, point.x + bounds.x, point.y + bounds.y, 1, false, MouseEvent.BUTTON1);
        list.dispatchEvent(event);
    }

    @Test void groupsEmojiAliasesAndPreservesOwnToggleValue() throws Exception {
        var reactions = JSON.readTree("[{\"userId\":{\"_id\":\"me\"},\"reaction\":\"like\"},{\"userId\":\"peer\",\"reaction\":\"👍\"}]");
        var summary = MessageReactions.summarize(reactions, "me");
        assertEquals(1, summary.size()); assertEquals("👍", summary.get(0).emoji()); assertEquals(2, summary.get(0).count());
        assertTrue(summary.get(0).mine()); assertEquals("like", summary.get(0).actionValue());
    }

    @Test void showsReactionsOnEveryMessageTypeAndUpdatesFromRealtime() throws Exception {
        edt(() -> {
            for (String type : List.of("text", "image", "video", "audio", "file", "location", "poll")) {
                var message = pollMessage().put("messageType", type).put("content", "Tin nhắn");
                message.set("reactions", JSON.readTree("[{\"userId\":\"peer\",\"reaction\":\"❤️\"}]"));
                var chat = chat("http://127.0.0.1:1", message);
                try {
                    assertNotNull(action(render(chat), "react:❤️"), type);
                    var payload = JSON.readTree("{\"conversationId\":\"conversation-1\",\"messageId\":\"poll-1\",\"reactions\":[]}");
                    chat.event("messageReaction", payload);
                    assertNull(action(render(chat), "react:❤️"), type);
                } finally { chat.close(); }
            }
            return null;
        });
    }

    @Test void closedAndPendingPollsDoNotDispatchVoteActions() throws Exception {
        edt(() -> {
            for (boolean closed : new boolean[]{false, true}) {
                var poll = pollMessage().path("poll").deepCopy(); ((ObjectNode) poll).put("closed", closed);
                var card = new PollCard(poll, "me", true, !closed, 320, value -> fail("Unexpected vote"), () -> fail("Unexpected close"));
                ChatCellActions.at(card, card.getPreferredSize(), new Point());
                var option = action(card, "vote:a"); assertFalse(option.isEnabled());
                Point center = SwingUtilities.convertPoint(option, new Point(option.getWidth()/2, option.getHeight()/2), card);
                assertNull(ChatCellActions.at(card, card.getPreferredSize(), center));
                if (closed) assertNull(action(card, "close-poll"));
            }
            return null;
        });
    }

    @Test void supportsPopulatedVotersAndCorrectTotals() throws Exception {
        var poll = pollMessage().path("poll");
        ((ObjectNode) poll.path("options").get(0)).set("votes", JSON.readTree("[{\"_id\":\"me\"},\"someone\"]"));
        assertEquals(3, PollCard.totalVotes(poll)); assertTrue(PollCard.votedBy(poll.path("options").get(0), "me"));
        assertFalse(PollCard.votedBy(poll.path("options").get(1), "me"));
    }

    @Test void validatesPollDraftBeforeSending() {
        assertEquals(-1, ChatEmoji.font(14).canDisplayUpTo("Xin chào mọi người, bình chọn nhé!"));
        assertNull(PollComposer.validate("Câu hỏi", List.of("A", "B")));
        assertNotNull(PollComposer.validate(" ", List.of("A", "B")));
        assertNotNull(PollComposer.validate("Q", List.of("A", " ")));
        assertNotNull(PollComposer.validate("x".repeat(251), List.of("A", "B")));
        assertNotNull(PollComposer.validate("Q", List.of("A", "x".repeat(151))));
        assertNotNull(PollComposer.validate("Q", java.util.Collections.nCopies(11, "A")));
    }

    @Test void inlineVoteUsesOptionIdPreventsDuplicateRequestAndUpdatesResponse() throws Exception {
        var received = new CountDownLatch(1); var release = new CountDownLatch(1);
        var calls = new AtomicInteger(); var body = new AtomicReference<JsonNode>();
        var response = pollMessage(); ((ObjectNode) response.path("poll").path("options").get(0)).withArray("votes").add("me");
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/messages/poll-1/vote", exchange -> {
            try {
                calls.incrementAndGet(); body.set(JSON.readTree(exchange.getRequestBody())); received.countDown();
                release.await(3, TimeUnit.SECONDS);
                byte[] data = JSON.createObjectNode().set("message", response).toString().getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, data.length); exchange.getResponseBody().write(data);
            } catch (InterruptedException error) { Thread.currentThread().interrupt(); }
            finally { exchange.close(); }
        });
        server.start(); ChatPanel chat = null;
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            chat = edt(() -> chat(base, pollMessage())); final ChatPanel view = chat;
            edt(() -> { clickOption(view, "a"); return null; });
            assertTrue(received.await(3, TimeUnit.SECONDS));
            edt(() -> { clickOption(view, "a"); return null; });
            assertEquals(1, calls.get()); assertEquals("a", body.get().path("optionId").asText());
            release.countDown();
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (System.nanoTime() < until && !edt(() -> PollCard.votedBy(model(view).get(0).path("poll").path("options").get(0), "me"))) Thread.sleep(20);
            assertTrue(edt(() -> PollCard.votedBy(model(view).get(0).path("poll").path("options").get(0), "me")));
        } finally { release.countDown(); if (chat != null) { var view = chat; edt(() -> { view.close(); return null; }); } server.stop(0); }
    }

    @Test void closingControlRequiresCurrentMembershipAndCreatorOrAdminRole() throws Exception {
        edt(() -> {
            var message = pollMessage(); var chat = chat("http://127.0.0.1:1", message);
            try {
                assertFalse((boolean) call(chat, "canClosePoll", new Class[]{JsonNode.class}, message));
                ObjectNode conversation = (ObjectNode) field(chat, "active");
                ((ObjectNode) conversation.path("participants").get(0)).put("role", "admin");
                assertTrue((boolean) call(chat, "canClosePoll", new Class[]{JsonNode.class}, message));
                ((ObjectNode) conversation.path("participants").get(0)).put("role", "member");
                ((ObjectNode) conversation.path("group")).put("createdBy", "me");
                assertTrue((boolean) call(chat, "canClosePoll", new Class[]{JsonNode.class}, message));
                conversation.withArray("participants").remove(0);
                assertFalse((boolean) call(chat, "canClosePoll", new Class[]{JsonNode.class}, message));
            } finally { chat.close(); }
            return null;
        });
    }

    @Test void failedVoteKeepsVotesAndAllowsRetry() throws Exception {
        var calls = new AtomicInteger(); var response = pollMessage();
        ((ObjectNode) response.path("poll").path("options").get(0)).withArray("votes").add("me");
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/messages/poll-1/vote", exchange -> {
            int call = calls.incrementAndGet();
            byte[] data = (call == 1 ? "{\"message\":\"Fixture failure\"}" : JSON.createObjectNode().set("message", response).toString()).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(call == 1 ? 500 : 200, data.length); exchange.getResponseBody().write(data); exchange.close();
        });
        server.start(); ChatPanel chat = null;
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort(); chat = edt(() -> chat(base, pollMessage())); final ChatPanel view = chat;
            edt(() -> { clickOption(view, "a"); return null; });
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (System.nanoTime() < until && !edt(() -> ((java.util.Map<?, ?>) field(view, "interactionErrors")).containsKey("poll-1"))) Thread.sleep(20);
            assertTrue(edt(() -> ((java.util.Map<?, ?>) field(view, "interactionErrors")).containsKey("poll-1")));
            assertFalse(edt(() -> PollCard.votedBy(model(view).get(0).path("poll").path("options").get(0), "me")));
            edt(() -> { clickOption(view, "a"); return null; });
            until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (System.nanoTime() < until && !edt(() -> PollCard.votedBy(model(view).get(0).path("poll").path("options").get(0), "me"))) Thread.sleep(20);
            assertTrue(edt(() -> PollCard.votedBy(model(view).get(0).path("poll").path("options").get(0), "me")));
            assertEquals(2, calls.get());
        } finally { if (chat != null) { var view = chat; edt(() -> { view.close(); return null; }); } server.stop(0); }
    }

    @Test void emojiDecorationsDoNotChangeTheUnicodeSentToTheBackend() throws Exception {
        String text = "Tiếng Việt " + String.join("", ChatEmoji.EMOJIS);
        var received = new CountDownLatch(1); var release = new CountDownLatch(1);
        var body = new AtomicReference<JsonNode>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/messages/group", exchange -> {
            try {
                body.set(JSON.readTree(exchange.getRequestBody())); received.countDown(); release.await(3, TimeUnit.SECONDS);
                byte[] data = "{\"message\":{}}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, data.length); exchange.getResponseBody().write(data);
            } catch (InterruptedException error) { Thread.currentThread().interrupt(); }
            finally { exchange.close(); }
        });
        server.start(); ChatPanel chat = null;
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort(); chat = edt(() -> chat(base, pollMessage())); final ChatPanel view = chat;
            edt(() -> {
                var input = (EmojiText) field(view, "input"); input.setText(text); input.formatEmoji();
                call(view, "sendText", new Class<?>[]{}); return null;
            });
            assertTrue(received.await(3, TimeUnit.SECONDS));
            assertEquals(text, body.get().path("content").asText());
            assertEquals("text", body.get().path("type").asText());
            assertFalse(body.get().toString().contains("\\ufffc"));
        } finally {
            if (chat != null) { var view = chat; edt(() -> { view.close(); return null; }); }
            release.countDown(); server.stop(0);
        }
    }
}
