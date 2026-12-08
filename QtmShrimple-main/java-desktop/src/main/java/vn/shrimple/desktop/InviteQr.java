package vn.shrimple.desktop;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.google.zxing.qrcode.QRCodeWriter;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

final class InviteQr {
    private InviteQr() { }

    static BufferedImage render(String url) throws Exception {
        var matrix = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 244, 244);
        var image = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < matrix.getHeight(); y++) {
            for (int x = 0; x < matrix.getWidth(); x++) {
                image.setRGB(x, y, matrix.get(x, y) ? 0x000000 : 0xffffff);
            }
        }
        return image;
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
