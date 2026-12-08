package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import dev.onvoid.webrtc.RTCPeerConnectionState;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static vn.shrimple.desktop.DesktopUi.*;

final class DirectCalls {
    private final JFrame frame;
    private final JsonNode user;
    private final Realtime realtime;
    private Call active;

    DirectCalls(JFrame frame, JsonNode user, Realtime realtime) {
        this.frame = frame;
        this.user = user;
        this.realtime = realtime;
    }

    void start(JsonNode peer, boolean video) {
        if (!realtime.connected()) {
            error(frame, new IllegalStateException("Đang kết nối lại. Vui lòng thử gọi sau."));
        } else if (active != null) {
            active.dialog.toFront();
        } else {
            active = new Call(id(peer), name(peer), video, null);
            begin(active);
        }
    }

    void handle(String event, JsonNode data) {
        switch (event) {
            case "callUser" -> {
                String from = data.path("from").asText();
                if (active != null || !from.matches("[0-9a-fA-F]{24}")) return;
                var incoming = new Call(from, data.path("name").asText("Người dùng"), data.path("isVideo").asBoolean(), data.path("signal"));
                active = incoming;
                incoming.status.setText(incoming.video ? "Cuộc gọi video đến" : "Cuộc gọi thoại đến");
                incoming.controls.add(button("Trả lời", () -> begin(incoming)));
                incoming.controls.add(button("Từ chối", () -> end(incoming, true)));
                incoming.show();
            }
            case "callAccepted" -> {
                if (active != null && active.offer == null && active.media != null && !active.answered) {
                    active.answered = true;
                    active.status.setText("Đang thiết lập kết nối…");
                    active.media.answer(data);
                }
            }
            case "endCall", "disconnect", "sessionError" -> { if (active != null) end(active, false); }
            case "callUserOffline" -> {
                if (active != null && active.peer.equals(data.path("userId").asText())) {
                    end(active, false);
                    JOptionPane.showMessageDialog(frame, "Người dùng hiện không trực tuyến.");
                }
            }
            default -> { }
        }
    }

    void close() { if (active != null) end(active, true); }
    boolean active() { return active != null; }

    private void begin(Call call) {
        if (active != call || call.media != null) return;
        call.status.setText("Đang mở " + (call.video ? "camera và micro…" : "micro…"));
        call.media = new DirectMedia(call.video, call.offer, signal -> SwingUtilities.invokeLater(() -> {
            if (active != call) return;
            if (call.offer == null) {
                realtime.emit("callUser", ShrimpleApi.object().put("userToCall", call.peer).put("name", name(user))
                    .put("avatar", user.path("avatarURL").asText("")).put("isVideo", call.video).set("signalData", signal));
                call.status.setText("Đang gọi…");
            } else {
                realtime.emit("answerCall", ShrimpleApi.object().put("to", call.peer).set("signal", signal));
                call.status.setText("Đang thiết lập kết nối…");
            }
        }), state -> SwingUtilities.invokeLater(() -> onState(call, state)), message -> SwingUtilities.invokeLater(() -> failed(call, message)));
        call.controls.removeAll();
        var mic = new JToggleButton("Tắt micro");
        mic.addActionListener(event -> {
            call.media.microphone(!mic.isSelected());
            mic.setText(mic.isSelected() ? "Bật micro" : "Tắt micro");
        });
        call.controls.add(mic);
        if (call.video) {
            var camera = new JToggleButton("Tắt camera");
            camera.addActionListener(event -> {
                call.media.video(!camera.isSelected());
                camera.setText(camera.isSelected() ? "Bật camera" : "Tắt camera");
            });
            call.controls.add(camera);
            var previews = panel(new GridLayout(1, 2, 8, 0), PANEL);
            previews.add(call.media.remote);
            previews.add(call.media.local);
            call.body.add(previews, BorderLayout.CENTER);
            call.body.setPreferredSize(new Dimension(745, 375));
        }
        call.controls.add(button("Kết thúc cuộc gọi", () -> end(call, true)));
        call.show();
    }

    private void onState(Call call, RTCPeerConnectionState state) {
        if (active != call) return;
        if (state == RTCPeerConnectionState.CONNECTED) {
            call.timeout.stop();
            call.status.setText("Đã kết nối");
        } else if (state == RTCPeerConnectionState.DISCONNECTED) {
            call.status.setText("Kết nối gián đoạn…");
            call.timeout.restart();
        } else if (state == RTCPeerConnectionState.FAILED) failed(call, "Không thể thiết lập đường truyền cuộc gọi.");
    }

    private void failed(Call call, String text) {
        if (active != call) return;
        end(call, true);
        error(frame, new IllegalStateException(text));
    }

    private void end(Call call, boolean notify) {
        if (active != call) return;
        active = null;
        call.timeout.stop();
        if (notify) realtime.emit("endCall", ShrimpleApi.object().put("to", call.peer));
        if (call.media != null) call.media.close();
        call.dialog.dispose();
    }

    private final class Call {
        final String peer;
        final boolean video;
        final JsonNode offer;
        final JDialog dialog;
        final JPanel body = panel(new BorderLayout(0, 12), PANEL);
        final JPanel controls = panel(new FlowLayout(FlowLayout.CENTER, 7, 0), PANEL);
        final JLabel status = label("");
        final Timer timeout;
        DirectMedia media;
        boolean answered;

        Call(String peer, String displayName, boolean video, JsonNode offer) {
            this.peer = peer;
            this.video = video;
            this.offer = offer;
            dialog = new JDialog(frame, video ? "Cuộc gọi video" : "Cuộc gọi thoại", false);
            dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            dialog.addWindowListener(new WindowAdapter() {
                @Override public void windowClosing(WindowEvent event) { end(Call.this, true); }
            });
            body.setBorder(new EmptyBorder(14, 14, 14, 14));
            body.setPreferredSize(new Dimension(340, 135));
            var titles = panel(new GridLayout(0, 1, 0, 5), PANEL);
            var heading = label(displayName);
            heading.setFont(heading.getFont().deriveFont(Font.BOLD, 16f));
            titles.add(heading);
            titles.add(status);
            body.add(titles, BorderLayout.NORTH);
            body.add(controls, BorderLayout.SOUTH);
            dialog.setContentPane(body);
            timeout = new Timer(55_000, event -> failed(Call.this, "Cuộc gọi đã hết thời gian chờ."));
            timeout.setRepeats(false);
        }

        void show() {
            dialog.pack();
            dialog.setLocationRelativeTo(frame);
            dialog.setVisible(true);
            timeout.restart();
        }
    }
}
