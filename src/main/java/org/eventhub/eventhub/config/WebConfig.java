package org.eventhub.eventhub.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Paths;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Value("${file.upload-dir}")
    private String uploadDir;

    @Value("${file.qrcode-dir}")
    private String qrCodeDir;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Etkinlik görselleri: GET /images/{filename}
        // Paths.get(...).toUri().toString() boşluk ve özel karakterleri %20 gibi encode eder
        String uploadUri = Paths.get(uploadDir).toAbsolutePath().normalize().toUri().toString();
        registry
                .addResourceHandler("/images/**")
                .addResourceLocations(uploadUri + (uploadUri.endsWith("/") ? "" : "/"));

        // QR kod PNG'leri: GET /qrcodes/{uuid}.png
        // Frontend bu URL'i doğrudan <img> tag içinde kullanır
        String qrCodeUri = Paths.get(qrCodeDir).toAbsolutePath().normalize().toUri().toString();
        registry
                .addResourceHandler("/qrcodes/**")
                .addResourceLocations(qrCodeUri + (qrCodeUri.endsWith("/") ? "" : "/"));
    }
}