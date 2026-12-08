package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import io.socket.client.IO;
import io.socket.client.Socket;
import org.json.JSONObject;

import java.net.URI;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

final class Realtime implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(task -> {
        var thread = new Thread(task, "shrimple-realtime");
        thread.setDaemon(true);
        return thread;
    });
    private final Socket socket;
    private final IO.Options options;
    private volatile boolean closed;

    Realtime(ShrimpleApi api, BiConsumer<String, JsonNode> onEvent) {
        this(api, true, onEvent);
    }

    Realtime(ShrimpleApi api, boolean showOnline, BiConsumer<String, JsonNode> onEvent) {
        var auth = new ConcurrentHashMap<String, String>();
        auth.put("token", api.token());
        options = IO.Options.builder().setForceNew(true)
            .setAuth(auth).setQuery("showOnlineStatus=" + showOnline).setReconnection(true).setTimeout(10_000).build();
        socket = IO.socket(URI.create(api.baseUrl()), options);
        socket.on(Socket.EVENT_CONNECT, args -> onEvent.accept("connect", NullNode.instance));
        socket.on(Socket.EVENT_DISCONNECT, args -> onEvent.accept("disconnect", NullNode.instance));
        socket.on(Socket.EVENT_CONNECT_ERROR, args -> {
            onEvent.accept("disconnect", NullNode.instance);
            if (args.length == 0 || !(args[0] instanceof JSONObject rejection) || closed) return;
            // Namespace rejections stop automatic reconnect. Network failures use the manager's retry.
            worker.schedule(() -> {
                if (closed) return;
                try {
                    if ("Vui lòng đăng nhập để kết nối".equals(rejection.optString("message"))) {
                        auth.put("token", api.refresh(auth.get("token")));
                        if (!closed) socket.connect();
                    } else onEvent.accept("sessionError", NullNode.instance);
                } catch (ShrimpleApi.ApiError error) {
                    if (error.status == 401 || error.status == 403) onEvent.accept("sessionError", NullNode.instance);
                    else if (!closed) socket.connect();
                } catch (Exception error) {
                    if (!closed) socket.connect();
                }
            }, 2, TimeUnit.SECONDS);
        });
        for (String event : new String[]{"newMessage", "newConversation", "conversationUpdated",
            "conversationRemoved", "messageUpdated", "messageReaction", "messageRecalled",
            "messagePinStatus", "newFriendRequest", "friendRequestAccepted", "friendRequestDeclined",
            "newNotification", "callUser", "callAccepted", "callUserOffline", "endCall", "getOnlineUsers",
            "groupCallStatusChanged", "groupCallError", "groupCallExistingUsers", "groupCallUserJoined", "groupCallUserLeft",
            "groupCallEnded", "groupCallSignal", "allActiveGroupCalls", "chatScreenDrawingUpdated"}) {
            socket.on(event, args -> {
                if (closed) return;
                try { onEvent.accept(event, args.length == 0 || args[0] == null ? NullNode.instance : JSON.readTree(args[0].toString())); }
                catch (com.fasterxml.jackson.core.JsonProcessingException ignored) { }
            });
        }
    }

    void connect() { socket.connect(); }
    boolean connected() { return socket.connected(); }
    void visibility(boolean visible) {
        options.query = "showOnlineStatus=" + visible;
        if (!closed && socket.connected()) socket.emit("setOnlineVisibility", visible);
    }
    void emit(String event) { if (!closed && socket.connected()) socket.emit(event); }
    void emit(String event, JsonNode value) {
        if (closed || !socket.connected()) return;
        try { socket.emit(event, new JSONObject(value.toString())); }
        catch (org.json.JSONException error) { throw new IllegalArgumentException("Tín hiệu không hợp lệ.", error); }
    }

    @Override public void close() {
        closed = true;
        socket.off();
        socket.disconnect();
        worker.shutdownNow();
    }
}
