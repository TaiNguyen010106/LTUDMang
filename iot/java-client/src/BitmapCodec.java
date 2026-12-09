import java.awt.*;
import java.awt.image.BufferedImage;

public final class BitmapCodec {
    public record Rendered(BufferedImage image, byte[] packet) {}
    public static Rendered render(String text, Font font, int delay) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("Hãy nhập nội dung.");
        if (text.length() > 4096) throw new IllegalArgumentException("Nội dung quá dài.");
        if (text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) throw new IllegalArgumentException("Chỉ nhập một dòng chữ.");
        if (delay < 10 || delay > 500) throw new IllegalArgumentException("Tốc độ không hợp lệ.");
        int missing = font.canDisplayUpTo(text);
        if (missing >= 0) throw new IllegalArgumentException("Font thiếu ký tự: " + new String(Character.toChars(text.codePointAt(missing))) + ". Hãy chọn font khác.");
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_BYTE_BINARY);
        Graphics2D pg = probe.createGraphics(); pg.setFont(font);
        FontMetrics metrics = pg.getFontMetrics();
        int width = metrics.stringWidth(text) + 8;
        if (width > 2048) { pg.dispose(); throw new IllegalArgumentException("Chữ vượt 2048 pixel. Giảm cỡ chữ hoặc rút ngắn nội dung."); }
        int baseline = (64 - metrics.getHeight()) / 2 + metrics.getAscent(); pg.dispose();
        BufferedImage result = new BufferedImage(width, 64, BufferedImage.TYPE_BYTE_BINARY);
        Graphics2D g = result.createGraphics();
        g.setColor(Color.BLACK); g.fillRect(0, 0, width, 64);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.setFont(font); g.setColor(Color.WHITE); g.drawString(text, 4, baseline); g.dispose();
        byte[] packet = new byte[7 + width * 8];
        packet[0] = 'B'; packet[1] = 'T'; packet[2] = 1;
        packet[3] = (byte)(width >> 8); packet[4] = (byte)width;
        packet[5] = (byte)(delay >> 8); packet[6] = (byte)delay;
        for (int x = 0; x < width; x++) for (int y = 0; y < 64; y++)
            if ((result.getRGB(x, y) & 0xffffff) != 0) packet[7 + x * 8 + y / 8] |= (byte)(1 << (y % 8));
        return new Rendered(result, packet);
    }
}
