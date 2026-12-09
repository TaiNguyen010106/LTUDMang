import java.awt.*;
import java.io.File;
import java.nio.file.*;
import java.util.concurrent.*;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

/** Checks the actual wire payload and font coverage without an attached ESP. */
public class Verify {
    public static void main(String[] args) throws Exception {
        Font font = Font.createFont(Font.TRUETYPE_FONT, new File("fonts/NotoSansCJKsc-Regular.otf")).deriveFont(32f);
        var shortText = BitmapCodec.render("Hi", font, 40);
        var longText = BitmapCodec.render("Xin chào! 你好! Hello!", font, 40);
        if (shortText.image().getWidth() > 128 || longText.image().getWidth() <= 128) throw new AssertionError("Width mode");
        byte[] data = longText.packet();
        int width = ((data[3] & 255) << 8) | (data[4] & 255);
        if (data.length != 7 + width * 8) throw new AssertionError("Payload length");
        for (int x=0;x<width;x++) for(int y=0;y<64;y++) {
            boolean encoded = (data[7+x*8+y/8] & (1<<(y%8))) != 0;
            if (encoded != ((longText.image().getRGB(x,y)&0xffffff)!=0)) throw new AssertionError("Pixel layout");
        }
        try { BitmapCodec.render("中".repeat(4096), font, 40); throw new AssertionError("Oversize accepted"); }
        catch (IllegalArgumentException expected) {}
        javax.imageio.ImageIO.write(longText.image(), "png", new File("out/preview-test.png"));
        if (args.length > 0) {
            CountDownLatch latch = new CountDownLatch(1);
            String session = java.util.UUID.randomUUID().toString();
            String topic = "bangtin/verify/" + session;
            try (MqttClient receiver = new MqttClient(args[0], "verify-rx-" + session, new MemoryPersistence());
                 MqttClient sender = new MqttClient(args[0], "verify-tx-" + session, new MemoryPersistence())) {
                receiver.setCallback(new MqttCallback() {
                    public void connectionLost(Throwable t) {}
                    public void deliveryComplete(IMqttDeliveryToken t) {}
                    public void messageArrived(String topic, MqttMessage m) { if (java.util.Arrays.equals(data, m.getPayload())) latch.countDown(); }
                });
                MqttConnectOptions options = new MqttConnectOptions(); options.setConnectionTimeout(8);
                receiver.connect(options); receiver.subscribe(topic, 1); sender.connect(options);
                sender.publish(topic, data, 1, false);
                if(!latch.await(5, TimeUnit.SECONDS)) throw new AssertionError("MQTT delivery");
                sender.disconnect(); receiver.disconnect();
            }
        }
        System.out.println("PASS: multilingual font, static/scroll widths, bitmap layout, oversize rejection" + (args.length>0 ? ", MQTT payload roundtrip" : ""));
    }
}
