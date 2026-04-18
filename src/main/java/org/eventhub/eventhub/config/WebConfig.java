package org.eventhub.eventhub.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Value("${file.upload-dir}")
    private String uploadDir;

    @Value("${file.qrcode-dir}")
    private String qrCodeDir;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Etkinlik görselleri: GET /images/{filename}
        registry
                .addResourceHandler("/images/**")
                .addResourceLocations("file:" + uploadDir + "/");

        // QR kod PNG'leri: GET /qrcodes/{uuid}.png
        // Frontend bu URL'i doğrudan <img> tag içinde kullanır
        registry
                .addResourceHandler("/qrcodes/**")
                .addResourceLocations("file:" + qrCodeDir + "/");
    }
}