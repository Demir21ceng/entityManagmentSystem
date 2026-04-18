package org.eventhub.eventhub.util;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import lombok.extern.slf4j.Slf4j;
import org.eventhub.eventhub.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * ZXing kütüphanesi ile QR kod üreten ve yerel diske kaydeden servis.
 *
 * QR içeriği kayıt UUID'sidir. Check-in sırasında bu UUID okunarak
 * veritabanından ilgili kayıt bulunur.
 *
 * Dosya: /uploads/qrcodes/{uuid}.png
 */
@Slf4j
@Service
public class QrCodeService {

    @Value("${file.qrcode-dir}")
    private String qrCodeDir;

    // QR görüntü boyutu — 300x300 çoğu okuyucu için yeterli
    private static final int QR_WIDTH  = 300;
    private static final int QR_HEIGHT = 300;

    /**
     * UUID'den QR kod PNG üretir ve diske kaydeder.
     *
     * @param uuid Kayıt UUID'si (Registration.qrCodeUuid)
     * @return Kaydedilen dosyanın adı: "{uuid}.png"
     */
    public String generateAndSave(String uuid) {
        try {
            Path dirPath = Paths.get(qrCodeDir).toAbsolutePath().normalize();
            Files.createDirectories(dirPath);

            // Path traversal koruması: UUID ile üretilen isim güvenli ama yine de kontrol
            Path filePath = dirPath.resolve(uuid + ".png").normalize();
            if (!filePath.startsWith(dirPath)) {
                throw new BusinessException("Geçersiz QR dosya yolu tespit edildi");
            }

            // ZXing ile QR matrisi üret
            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix bitMatrix = writer.encode(uuid, BarcodeFormat.QR_CODE, QR_WIDTH, QR_HEIGHT);

            // PNG olarak diske yaz
            MatrixToImageWriter.writeToPath(bitMatrix, "PNG", filePath);

            log.info("QR kod üretildi: {}", filePath.getFileName());
            return uuid + ".png";

        } catch (WriterException e) {
            log.error("QR kod üretme hatası: {}", e.getMessage());
            throw new BusinessException("QR kod üretilemedi: " + e.getMessage());
        } catch (IOException e) {
            log.error("QR kod diske yazma hatası: {}", e.getMessage());
            throw new BusinessException("QR kod kaydedilemedi: " + e.getMessage());
        }
    }

    /**
     * QR kod PNG dosyasının tam yolunu döner.
     * Email eki veya indirme endpoint'i için kullanılır.
     *
     * @param uuid Kayıt UUID'si
     * @return Dosyanın tam Path nesnesi
     */
    public Path getQrCodePath(String uuid) {
        Path dirPath = Paths.get(qrCodeDir).toAbsolutePath().normalize();
        return dirPath.resolve(uuid + ".png").normalize();
    }
}
