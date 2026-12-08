package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import dev.onvoid.webrtc.PeerConnectionFactory;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static vn.shrimple.desktop.DesktopUi.*;

final class GroupCalls {
    private static final List<String> ICE = List.of("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302");
    private final JFrame frame;
    private final Realtime realtime;
    private final Map<String, JsonNode> rooms = new LinkedHashMap<>();
    private Room open;

    GroupCalls(JFrame frame, Realtime realtime) {
        this.frame = frame;
        this.realtime = realtime;
    }

    boolean joiningOrActive() { return open != null; }

    void start(JsonNode conversation) {
        if (!realtime.connected()) {
            error(frame, new IllegalStateException("Đang kết nối lại. Vui lòng thử sau."));
            return;
        }
        if (open != null) {
            open.window.setVisible(true);
            open.window.toFront();
            return;
        }
        var room = new Room(conversation);
        open = room;
        room.window.setVisible(true);
        room.timeout.start();
        async(() -> {
            try { return DirectMedia.liveFactory(); }
            catch (LinkageError error) { throw new IllegalStateException("Không thể nạp WebRTC cho máy tính này."); }
        }, factory -> {
            if (open != room) { async(() -> { factory.dispose(); return null; }, none -> {}, ignored -> {}); return; }
            room.factory = factory;
            var join = ShrimpleApi.object().put("conversationId", room.id);
            var current = rooms.get(room.id);
            if (current != null && current.hasNonNull("callId")) join.put("callId", current.path("callId").asText());
            realtime.emit("joinGroupCall", join);
        }, failure -> {
            if (open != room) return;
            stop(false);
            error(frame, failure);
        });
    }

    void event(String name, JsonNode data) {
        switch (name) {
            case "connect" -> realtime.emit("getAllActiveGroupCalls");
            case "disconnect", "sessionError" -> { rooms.clear(); stop(false); }
            case "allActiveGroupCalls" -> {
                rooms.clear();
                data.elements().forEachRemaining(this::update);
            }
            case "groupCallStatusChanged" -> update(data);
            case "conversationRemoved", "groupCallEnded" -> {
                String id = data.path("conversationId").asText();
                rooms.remove(id);
                if (open != null && open.id.equals(id)) stop(false);
            }
            case "groupCallError" -> {
                if (open == null) return;
                stop(true);
                error(frame, new IllegalStateException(data.path("message").asText("Không thể tham gia cuộc gọi nhóm.")));
            }
            case "groupCallExistingUsers" -> {
                if (!inRoom(data)) return;
                open.timeout.stop();
                open.state.setText("Đã vào phòng thoại");
                open.mic.setEnabled(true);
                data.path("participants").forEach(member -> createPeer(open, member.path("socketId").asText(), member.path("name").asText(), null));
            }
            case "groupCallUserLeft" -> { if (inRoom(data)) removePeer(open, data.path("socketId").asText()); }
            case "groupCallSignal" -> {
                if (open == null || open.factory == null) return;
                var signal = data.path("signal");
                String from = data.path("fromSocketId").asText();
                String type = signal.path("type").asText();
                var peer = open.peers.get(from);
                if ("offer".equals(type)) {
                    if (peer == null) createPeer(open, from, data.path("fromUser").path("name").asText(), signal);
                    else peer.media.offer(signal);
                } else if (peer != null && "answer".equals(type)) peer.media.answer(signal);
                else if (peer != null && peer.initiator) {
                    var request = signal.path("transceiverRequest");
                    if (request.path("kind").asText().equals("video")) peer.media.renegotiate(true);
                    else if (signal.path("renegotiate").asBoolean()) peer.media.renegotiate(false);
                }
            }
            default -> { }
        }
    }

    private boolean inRoom(JsonNode data) { return open != null && open.id.equals(data.path("conversationId").asText()); }

    private void update(JsonNode updated) {
        String id = updated.path("conversationId").asText();
        if (id.isEmpty()) return;
        if (updated.path("isActive").asBoolean()) {
            rooms.put(id, updated);
            if (open != null && open.id.equals(id))
                open.state.setText("Phòng thoại · " + updated.path("participants").size() + " người");
        } else rooms.remove(id);
    }

    private void createPeer(Room room, String socketId, String name, JsonNode offer) {
        if (room != open || socketId.isBlank() || room.peers.containsKey(socketId)) return;
        var pane = panel(new BorderLayout(0, 5), PANEL);
        pane.add(label(name.isBlank() ? "Người tham gia" : name), BorderLayout.NORTH);
        var peer = new DirectMedia(false, offer, signal -> SwingUtilities.invokeLater(() -> {
            if (open == room && room.peers.containsKey(socketId))
                realtime.emit("groupCallSignal", ShrimpleApi.object().put("to", socketId).set("signal", signal));
        }), ignored -> {}, failure -> SwingUtilities.invokeLater(() -> {
            if (open == room) {
                removePeer(room, socketId);
                room.state.setText(failure);
            }
        }), () -> room.factory, ICE, false);
        if (room.mic.isSelected()) peer.microphone(false);
        pane.add(peer.remote, BorderLayout.CENTER);
        room.peers.put(socketId, new Participant(peer, pane, offer == null));
        room.video.add(pane);
        room.video.revalidate();
        room.video.repaint();
    }

    private void removePeer(Room room, String socketId) {
        var removed = room.peers.remove(socketId);
        if (removed == null) return;
        removed.media.close();
        room.retired.add(removed.media);
        room.video.remove(removed.panel);
        room.video.revalidate();
        room.video.repaint();
    }

    void stop(boolean notify) {
        Room room = open;
        if (room == null) return;
        open = null;
        room.timeout.stop();
        if (notify && room.factory != null)
            realtime.emit("leaveGroupCall", ShrimpleApi.object().put("conversationId", room.id));
        for (String key : List.copyOf(room.peers.keySet())) removePeer(room, key);
        room.window.dispose();
        if (room.factory != null) async(() -> {
            for (DirectMedia peer : room.retired) {
                if (!peer.awaitClosed()) return null;
            }
            room.factory.dispose();
            return null;
        }, ignored -> {}, ignored -> {});
    }

    private record Participant(DirectMedia media, JPanel panel, boolean initiator) { }

    private final class Room {
        final String id;
        final JDialog window;
        final JPanel video = panel(new GridLayout(0, 2, 8, 8), BACKGROUND);
        final JLabel state = label("Đang mở micro…");
        final JToggleButton mic = new JToggleButton("Tắt micro");
        final Map<String, Participant> peers = new LinkedHashMap<>();
        final java.util.ArrayList<DirectMedia> retired = new java.util.ArrayList<>();
        final Timer timeout;
        PeerConnectionFactory factory;

        Room(JsonNode conversation) {
            id = id(conversation);
            String name = conversation.path("group").path("name").asText("Nhóm");
            window = new JDialog(frame, name, false);
            window.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            window.addWindowListener(new WindowAdapter() { @Override public void windowClosing(WindowEvent event) { stop(true); } });
            var shell = panel(new BorderLayout(0, 8), PANEL);
            shell.setBorder(new EmptyBorder(12, 14, 12, 14));
            shell.add(state, BorderLayout.NORTH);
            shell.add(video, BorderLayout.CENTER);
            mic.setEnabled(false);
            mic.addActionListener(event -> {
                boolean muted = mic.isSelected();
                mic.setText(muted ? "Bật micro" : "Tắt micro");
                for (Participant user : peers.values()) user.media.microphone(!muted);
                realtime.emit("groupCallToggleMedia", ShrimpleApi.object().put("conversationId", id).put("isMuted", muted));
            });
            var controls = panel(new FlowLayout(FlowLayout.CENTER, 7, 0), PANEL);
            controls.add(mic);
            controls.add(button("Thu nhỏ", () -> window.setVisible(false)));
            controls.add(button("Rời phòng", () -> stop(true)));
            shell.add(controls, BorderLayout.SOUTH);
            window.setContentPane(shell);
            window.setSize(620, 360);
            window.setLocationRelativeTo(frame);
            timeout = new Timer(30_000, event -> {
                stop(true);
                error(frame, new IllegalStateException("Hết thời gian chờ vào phòng thoại."));
            });
            timeout.setRepeats(false);
        }
    }
}
