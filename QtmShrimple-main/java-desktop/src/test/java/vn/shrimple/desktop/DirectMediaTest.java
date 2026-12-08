package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import dev.onvoid.webrtc.PeerConnectionFactory;
import dev.onvoid.webrtc.RTCPeerConnectionState;
import dev.onvoid.webrtc.media.audio.HeadlessAudioDeviceModule;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DirectMediaTest {
    @Test void nativePeersReachConnectedUsingOfferAndAnswerWithoutPhysicalDevices() throws Exception {
        var offer = new CompletableFuture<JsonNode>();
        var answer = new CompletableFuture<JsonNode>();
        var callerConnected = new CompletableFuture<Void>();
        var recipientConnected = new CompletableFuture<Void>();
        var callerAudio = new HeadlessAudioDeviceModule();
        var recipientAudio = new HeadlessAudioDeviceModule();
        DirectMedia caller = null, recipient = null;
        try {
            caller = new DirectMedia(false, null, offer::complete, state -> {
                if (state == RTCPeerConnectionState.CONNECTED) callerConnected.complete(null);
            }, error -> {
                offer.completeExceptionally(new IllegalStateException(error));
                callerConnected.completeExceptionally(new IllegalStateException(error));
            }, () -> new PeerConnectionFactory(callerAudio), List.of(), true);
            recipient = new DirectMedia(false, offer.get(12, TimeUnit.SECONDS), answer::complete, state -> {
                if (state == RTCPeerConnectionState.CONNECTED) recipientConnected.complete(null);
            }, error -> {
                answer.completeExceptionally(new IllegalStateException(error));
                recipientConnected.completeExceptionally(new IllegalStateException(error));
            }, () -> new PeerConnectionFactory(recipientAudio), List.of(), true);
            caller.answer(answer.get(12, TimeUnit.SECONDS));
            CompletableFuture.allOf(callerConnected, recipientConnected).get(12, TimeUnit.SECONDS);
        } finally {
            if (caller != null) caller.close();
            if (recipient != null) recipient.close();
            if (caller != null) assertTrue(caller.awaitClosed());
            if (recipient != null) assertTrue(recipient.awaitClosed());
            callerAudio.dispose();
            recipientAudio.dispose();
        }
    }
}
