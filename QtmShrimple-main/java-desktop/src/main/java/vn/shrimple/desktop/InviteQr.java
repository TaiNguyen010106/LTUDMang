package vn.shrimple.desktop;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.google.zxing.qrcode.QRCodeWriter;
import java.awt.Component;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.swing.*;

final class InviteQr {
    private InviteQr() { }

    static BufferedImage render(String url) throws com.google.zxing.WriterException {
        var matrix = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 244, 244);
        var image = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < matrix.getHeight(); y++) {
            for (int x = 0; x < matrix.getWidth(); x++) {
                image.setRGB(x, y, matrix.get(x, y) ? 0x000000 : 0xffffff);
            }
        }
        return image;
    }

    static void show(Component parent, String title, String url) {
        final BufferedImage image;
        try {
            image = render(url);
        } catch (com.google.zxing.WriterException error) {
            DesktopUi.error(parent, error);
            return;
        }
        var link = new JTextField(url, 42);
        link.setEditable(false);
        link.setCaretPosition(0);
        var qr = new JLabel(new ImageIcon(image), SwingConstants.CENTER);
        int action = JOptionPane.showOptionDialog(parent, new Object[]{qr, link, "Quét mã để mở hồ sơ và kết bạn."},
            title, JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null,
            new String[]{"Sao chép liên kết", "Lưu mã QR", "Đóng"}, "Đóng");
        if (action == 0) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(url), null);
        } else if (action == 1) {
            var chooser = new JFileChooser();
            chooser.setSelectedFile(new java.io.File("shrimple-profile-qr.png"));
            if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return;
            try {
                if (!ImageIO.write(image, "png", chooser.getSelectedFile())) {
                    throw new IOException("Không thể lưu mã QR dưới dạng PNG.");
                }
            } catch (IOException error) {
                DesktopUi.error(parent, error);
            }
        }
    }

    static String read(Path path) throws Exception {
        try (var input = ImageIO.createImageInputStream(path.toFile())) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IllegalArgumentException("Định dạng ảnh không được hỗ trợ.");
            var reader = readers.next();
            try {
                reader.setInput(input);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if ((long) width * height > 20_000_000) throw new IllegalArgumentException("Ảnh quá lớn để đọc mã QR.");
                var colors = reader.read(0).getRGB(0, 0, width, height, null, 0, width);
                var source = new RGBLuminanceSource(width, height, colors);
                return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText();
            } catch (com.google.zxing.ReaderException error) {
                throw new IllegalArgumentException("Không nhận diện được mã QR trong ảnh.");
            } finally { reader.dispose(); }
        }
    }
}
