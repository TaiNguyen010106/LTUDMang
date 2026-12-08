package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Invoked by the Node integration suite with disposable MongoDB users. */
public final class NativeInteropProbe {
    public static void main(String[] args) {
        try {
            var input = new String(System.in.readAllBytes(), StandardCharsets.UTF_8);
            JsonNode fixture = new ObjectMapper().readTree(input);
            test(fixture);
            System.out.println("PASS");
            System.exit(0);
        } catch (Exception | AssertionError error) {
            error.printStackTrace();
            System.exit(1);
        }
    }

    private static void test(JsonNode fixture) throws Exception {
        var api = new ShrimpleApi(fixture.path("base").asText());
        api.signIn(fixture.path("email").asText(), fixture.path("password").asText());
        var events = new LinkedBlockingQueue<Event>();
        try (var realtime = new Realtime(api, (event, data) -> events.add(new Event(event, data)))) {
            realtime.connect();
            expect(events, "connect", "");
            System.out.println("READY");
            String groupId = "";
            for (String kind : new String[]{"direct", "group"}) {
                JsonNode incoming = expect(events, "newMessage", "web to Swing " + kind);
                String conversation = incoming.path("conversationId").asText();
                if (kind.equals("group")) groupId = conversation;
                var body = ShrimpleApi.object().put("conversationId", conversation).put("type", "text")
                    .put("content", "Swing to web " + kind);
                if (kind.equals("direct")) body.put("recipientId", fixture.path("webUserId").asText());
                var response = api.request("POST", "/api/messages/" + kind, body).path("message");
                var history = api.request("GET", "/api/conversations/" + conversation + "/messages", null).path("messages");
                if (history.size() != 2 || !history.get(0).path("_id").equals(incoming.path("_id")) ||
                    !history.get(1).path("_id").equals(response.path("_id"))) throw new AssertionError("History mismatch for " + kind);
                api.request("PATCH", "/api/conversations/" + conversation + "/read", null);
                var summaries = api.request("GET", "/api/conversations", null).path("conversations");
                for (JsonNode summary : summaries) {
                    if (conversation.equals(summary.path("_id").asText()) &&
                        summary.path("unreadCounts").path(fixture.path("desktopUserId").asText()).asInt(-1) != 0) {
                        throw new AssertionError("Read marker mismatch for " + kind);
                    }
                }
            }
            // Verify that native socket commands also reach the guarded group room handler.
            var room = ShrimpleApi.object().put("conversationId", groupId);
            realtime.emit("joinGroupCall", room);
            var joined = expect(events, "groupCallExistingUsers", "");
            if (!groupId.equals(joined.path("conversationId").asText())) throw new AssertionError("Wrong group room");
            realtime.emit("leaveGroupCall", room);
            String expectedGroup = groupId;
            expect(events, "groupCallStatusChanged", payload -> expectedGroup.equals(payload.path("conversationId").asText())
                && !payload.path("isActive").asBoolean());
        } finally { api.signOut(); }
    }

    private static JsonNode expect(LinkedBlockingQueue<Event> events, String name, String content) throws Exception {
        return expect(events, name, data -> content.isEmpty() || content.equals(data.path("content").asText()));
    }

    private static JsonNode expect(LinkedBlockingQueue<Event> events, String name, java.util.function.Predicate<JsonNode> match) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < end) {
            Event next = events.poll(Math.max(1, end - System.nanoTime()), TimeUnit.NANOSECONDS);
            if (next == null) break;
            if (next.name().equals(name) && match.test(next.data())) return next.data();
        }
        throw new AssertionError("Missing " + name + " event");
    }

    private record Event(String name, JsonNode data) { }
}
