package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import dev.onvoid.webrtc.*;
import dev.onvoid.webrtc.media.FourCC;
import dev.onvoid.webrtc.media.MediaDevices;
import dev.onvoid.webrtc.media.audio.AudioOptions;
import dev.onvoid.webrtc.media.audio.AudioTrack;
import dev.onvoid.webrtc.media.audio.AudioTrackSource;
import dev.onvoid.webrtc.media.video.VideoBufferConverter;
import dev.onvoid.webrtc.media.video.VideoDeviceSource;
import dev.onvoid.webrtc.media.video.VideoFrame;
import dev.onvoid.webrtc.media.video.VideoTrack;
import dev.onvoid.webrtc.media.video.VideoTrackSink;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.*;

final class DirectMedia implements AutoCloseable {
    private final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1, task -> {
        var thread = new Thread(task, "shrimple-media");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean ending = new AtomicBoolean();
    final VideoSurface local = new VideoSurface();
    final VideoSurface remote = new VideoSurface();
    private final Consumer<JsonNode> signal;
    private final Consumer<RTCPeerConnectionState> state;
    private final Consumer<String> failure;
    private PeerConnectionFactory factory;
    private RTCPeerConnection peer;
    private AudioTrackSource audioSource;
    private AudioTrack audio;
    private VideoDeviceSource camera;
    private VideoTrack video;
    private VideoTrack remoteTrack;
    private boolean cameraRunning;
    private boolean signalSent;
    private boolean localReady;
    private final boolean ownsFactory;

    DirectMedia(boolean withVideo, JsonNode offer, Consumer<JsonNode> signal,
                Consumer<RTCPeerConnectionState> state, Consumer<String> failure) {
        this(withVideo, offer, signal, state, failure, DirectMedia::liveFactory,
            List.of("stun:stun.l.google.com:19302", "stun:global.stun.twilio.com:3478"), true);
    }

    DirectMedia(boolean withVideo, JsonNode offer, Consumer<JsonNode> signal, Consumer<RTCPeerConnectionState> state,
                Consumer<String> failure, Supplier<PeerConnectionFactory> createFactory, List<String> iceServers, boolean ownsFactory) {
        this.signal = signal;
        this.state = state;
        this.failure = failure;
        this.ownsFactory = ownsFactory;
        worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        dispatch(() -> start(withVideo, offer, createFactory.get(), iceServers));
    }

    static PeerConnectionFactory liveFactory() {
        var available = new PeerConnectionFactory();
        if (!MediaDevices.getAudioCaptureDevices().isEmpty()) return available;
        available.dispose();
        throw new IllegalStateException("Máy tính chưa có micro khả dụng.");
    }

    private void start(boolean withVideo, JsonNode offer, PeerConnectionFactory factory, List<String> iceServers) {
        this.factory = factory;
        var config = new RTCConfiguration();
        if (!iceServers.isEmpty()) {
            var stun = new RTCIceServer();
            stun.urls = iceServers;
            config.iceServers = List.of(stun);
        }
        peer = factory.createPeerConnection(config, new PeerConnectionObserver() {
            @Override public void onIceCandidate(RTCIceCandidate candidate) { }
            @Override public void onIceGatheringChange(RTCIceGatheringState next) {
                if (next == RTCIceGatheringState.COMPLETE) dispatch(DirectMedia.this::sendLocalDescription);
            }
            @Override public void onConnectionChange(RTCPeerConnectionState next) {
                if (!ending.get()) state.accept(next);
            }
            @Override public void onTrack(RTCRtpTransceiver transceiver) {
                var track = transceiver.getReceiver().getTrack();
                if (track instanceof VideoTrack incoming) dispatch(() -> {
                    if (remoteTrack != null) remoteTrack.removeSink(remote);
                    remoteTrack = incoming;
                    remoteTrack.addSink(remote);
                });
            }
        });
        var options = new AudioOptions();
        options.echoCancellation = true;
        options.noiseSuppression = true;
        options.autoGainControl = true;
        audioSource = factory.createAudioSource(options);
        audio = factory.createAudioTrack("audio", audioSource);
        var stream = List.of(UUID.randomUUID().toString());
        peer.addTrack(audio, stream);
        if (withVideo) {
            var devices = MediaDevices.getVideoCaptureDevices();
            if (devices.isEmpty()) {
                throw new IllegalStateException("Không tìm thấy camera. Kiểm tra camera đã kết nối và quyền Camera cho ứng dụng desktop trong Windows.");
            }
            var device = devices.get(0);
            camera = new VideoDeviceSource();
            camera.setVideoCaptureDevice(device);
            var selected = MediaDevices.getVideoCaptureCapabilities(device).stream()
                .filter(mode -> mode.width <= 1280 && mode.height <= 720 && mode.frameRate <= 30)
                .max(Comparator.comparingInt(mode -> mode.width * mode.height));
            selected.ifPresent(camera::setVideoCaptureCapability);
            video = factory.createVideoTrack("camera", camera);
            video.addSink(local);
            peer.addTrack(video, stream);
            camera.start();
            cameraRunning = true;
        }
        if (offer == null) peer.createOffer(new RTCOfferOptions(), createDescription());
        else setRemote(offer, RTCSdpType.OFFER, () -> peer.createAnswer(new RTCAnswerOptions(), createDescription()));
    }

    void answer(JsonNode answer) { dispatch(() -> setRemote(answer, RTCSdpType.ANSWER, () -> {})); }

    void offer(JsonNode incoming) {
        dispatch(() -> {
            localReady = false;
            signalSent = false;
            setRemote(incoming, RTCSdpType.OFFER, () -> peer.createAnswer(new RTCAnswerOptions(), createDescription()));
        });
    }

    void renegotiate(boolean addIncomingVideo) {
        dispatch(() -> {
            if (peer.getSignalingState() != RTCSignalingState.STABLE) return;
            if (addIncomingVideo) {
                var receiver = new RTCRtpTransceiverInit();
                receiver.direction = RTCRtpTransceiverDirection.RECV_ONLY;
                peer.addTransceiver(dev.onvoid.webrtc.media.MediaType.VIDEO, receiver);
            }
            localReady = false;
            signalSent = false;
            peer.createOffer(new RTCOfferOptions(), createDescription());
        });
    }

    private void setRemote(JsonNode value, RTCSdpType type, Runnable continuation) {
        if (!type.name().equalsIgnoreCase(value.path("type").asText()) || !value.path("sdp").isTextual() ||
            value.path("sdp").asText().isBlank() || value.path("sdp").asText().length() > 150_000) {
            failure.accept("Tín hiệu cuộc gọi không hợp lệ.");
            return;
        }
        peer.setRemoteDescription(new RTCSessionDescription(type, value.path("sdp").asText()), setDescription(continuation));
    }

    private CreateSessionDescriptionObserver createDescription() {
        return new CreateSessionDescriptionObserver() {
            @Override public void onSuccess(RTCSessionDescription description) {
                dispatch(() -> peer.setLocalDescription(description, setDescription(() -> {
                    localReady = true;
                    if (peer.getIceGatheringState() == RTCIceGatheringState.COMPLETE) sendLocalDescription();
                    else worker.schedule(() -> dispatch(DirectMedia.this::sendLocalDescription), 7, TimeUnit.SECONDS);
                })));
            }
            @Override public void onFailure(String reason) { failure.accept("Không thể khởi tạo tín hiệu cuộc gọi."); }
        };
    }

    private SetSessionDescriptionObserver setDescription(Runnable complete) {
        return new SetSessionDescriptionObserver() {
            @Override public void onSuccess() { dispatch(complete); }
            @Override public void onFailure(String reason) { failure.accept("Không thể đồng bộ tín hiệu cuộc gọi."); }
        };
    }

    private void sendLocalDescription() {
        if (signalSent || !localReady) return;
        RTCSessionDescription description = peer.getLocalDescription();
        if (description == null) return;
        signalSent = true;
        signal.accept(ShrimpleApi.object().put("type", description.sdpType.name().toLowerCase(java.util.Locale.ROOT))
            .put("sdp", description.sdp));
    }

    void microphone(boolean enabled) { dispatch(() -> { if (audio != null) audio.setEnabled(enabled); }); }

    void video(boolean enabled) {
        dispatch(() -> {
            if (camera == null || video == null || enabled == cameraRunning) return;
            video.setEnabled(enabled);
            if (enabled) camera.start();
            else {
                camera.stop();
                local.clear();
            }
            cameraRunning = enabled;
        });
    }

    private void dispatch(Runnable task) {
        if (ending.get()) return;
        try {
            worker.execute(() -> {
                if (ending.get()) return;
                try { task.run(); }
                catch (LinkageError error) { failure.accept("Không thể nạp WebRTC cho máy tính này."); }
                catch (RuntimeException error) {
                    if (error instanceof IllegalStateException && error.getMessage() != null) {
                        failure.accept(error.getMessage());
                    } else {
                        String detail = error.getMessage();
                        failure.accept("Không thể truy cập micro/camera. Kiểm tra quyền riêng tư của Windows và đóng ứng dụng khác đang dùng thiết bị."
                            + (detail == null || detail.isBlank() ? "" : " (" + detail + ")"));
                    }
                }
            });
        } catch (RejectedExecutionException ignored) { }
    }

    @Override public void close() {
        if (!ending.compareAndSet(false, true)) return;
        worker.execute(() -> {
            if (remoteTrack != null) remoteTrack.removeSink(remote);
            if (video != null) video.removeSink(local);
            if (cameraRunning) camera.stop();
            if (peer != null) peer.close();
            if (video != null) video.dispose();
            if (camera != null) camera.dispose();
            if (audio != null) audio.dispose();
            if (audioSource != null) audioSource.dispose();
            if (ownsFactory && factory != null) factory.dispose();
            local.clear();
            remote.clear();
        });
        worker.shutdown();
    }

    boolean awaitClosed() throws InterruptedException {
        return worker.awaitTermination(10, TimeUnit.SECONDS);
    }

    static final class VideoSurface extends JPanel implements VideoTrackSink {
        private volatile BufferedImage picture;
        private long lastFrame;
        VideoSurface() { setBackground(Color.BLACK); }

        @Override public void onVideoFrame(VideoFrame frame) {
            long now = System.nanoTime();
            if (now - lastFrame < 45_000_000) return;
            lastFrame = now;
            int width = frame.buffer.getWidth(), height = frame.buffer.getHeight();
            if (width <= 0 || height <= 0 || (long) width * height > 8_500_000) return;
            var image = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
            try {
                VideoBufferConverter.convertFromI420(frame.buffer, ((DataBufferByte) image.getRaster().getDataBuffer()).getData(), FourCC.BG24);
                picture = image;
                repaint();
            } catch (Exception ignored) { }
        }

        void clear() { picture = null; repaint(); }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            BufferedImage frame = picture;
            if (frame == null || getWidth() == 0 || getHeight() == 0) return;
            double scale = Math.min((double) getWidth() / frame.getWidth(), (double) getHeight() / frame.getHeight());
            int width = (int) (frame.getWidth() * scale), height = (int) (frame.getHeight() * scale);
            graphics.drawImage(frame, (getWidth() - width) / 2, (getHeight() - height) / 2, width, height, null);
        }
    }
}
