package org.eventhub.eventhub.service.impl;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eventhub.eventhub.entity.Registration;
import org.eventhub.eventhub.service.EmailService;
import org.eventhub.eventhub.util.QrCodeService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.io.File;
import java.nio.file.Path;

/**
 * JavaMailSender + Thymeleaf ile HTML email gönderimi.
 *
 * Tüm metodlar @Async — email sunucusu geç yanıt verse bile
 * registration transaction bloke olmaz / rollback olmaz.
 *
 * Geliştirme ortamında Mailpit (localhost:1025) kullanılır.
 * application.properties'teki spring.mail.* ayarları bu servisi besler.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailServiceImpl implements EmailService {

    private final JavaMailSender mailSender;
    private final TemplateEngine templateEngine;
    private final QrCodeService qrCodeService;

    @Value("${spring.mail.username}")
    private String fromEmail;

    // ----------------------------------------------------------------
    // PUBLIC METHODS
    // ----------------------------------------------------------------

    /**
     * Kayıt onay emaili gönderir.
     * İçerik: Etkinlik bilgileri + QR kod PNG eki.
     */
    @Async
    @Override
    public void sendRegistrationConfirmation(Registration registration) {
        try {
            Context ctx = buildContext(registration);
            String html = templateEngine.process("email/registration-confirmation", ctx);

            MimeMessage message = mailSender.createMimeMessage();
            // multipart=true → ek dosya gönderilebilir
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(fromEmail);
            helper.setTo(registration.getAttendee().getEmail());
            helper.setSubject("✅ Kayıt Onayı — " + registration.getEvent().getTitle());
            helper.setText(html, true); // true = HTML

            // QR kodu email'e ek olarak ekle
            attachQrCode(helper, registration.getQrCodeUuid());

            mailSender.send(message);
            log.info("Onay emaili gönderildi → {}", registration.getAttendee().getEmail());

        } catch (Exception e) {
            // Email fail → kayıt silinmez, sadece loglanır
            log.error("Onay emaili gönderilemedi [registrationId={}]: {}",
                    registration.getId(), e.getMessage());
        }
    }

    /**
     * Kayıt iptal bildirimi gönderir.
     */
    @Async
    @Override
    public void sendCancellationNotification(Registration registration) {
        try {
            Context ctx = buildContext(registration);
            String html = templateEngine.process("email/registration-cancelled", ctx);

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(fromEmail);
            helper.setTo(registration.getAttendee().getEmail());
            helper.setSubject("❌ Kayıt İptal — " + registration.getEvent().getTitle());
            helper.setText(html, true);

            mailSender.send(message);
            log.info("İptal emaili gönderildi → {}", registration.getAttendee().getEmail());

        } catch (Exception e) {
            log.error("İptal emaili gönderilemedi [registrationId={}]: {}",
                    registration.getId(), e.getMessage());
        }
    }

    /**
     * Etkinlik hatırlatma emaili gönderir (1 gün önce).
     */
    @Async
    @Override
    public void sendEventReminder(Registration registration) {
        try {
            Context ctx = buildContext(registration);
            String html = templateEngine.process("email/event-reminder", ctx);

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(fromEmail);
            helper.setTo(registration.getAttendee().getEmail());
            helper.setSubject("⏰ Yarın! — " + registration.getEvent().getTitle());
            helper.setText(html, true);

            mailSender.send(message);
            log.info("Hatırlatma emaili gönderildi → {}", registration.getAttendee().getEmail());

        } catch (Exception e) {
            log.error("Hatırlatma emaili gönderilemedi [registrationId={}]: {}",
                    registration.getId(), e.getMessage());
        }
    }

    // ----------------------------------------------------------------
    // PRIVATE HELPERS
    // ----------------------------------------------------------------

    /**
     * Thymeleaf context'ini doldurur.
     * Template'lerde th:text="${attendeeName}" gibi kullanılabilir.
     */
    private Context buildContext(Registration registration) {
        Context ctx = new Context();
        ctx.setVariable("attendeeName",  registration.getAttendee().getUserName());
        ctx.setVariable("attendeeEmail", registration.getAttendee().getEmail());
        ctx.setVariable("eventTitle",    registration.getEvent().getTitle());
        ctx.setVariable("eventStart",    registration.getEvent().getStartTime());
        ctx.setVariable("eventEnd",      registration.getEvent().getEndTime());
        ctx.setVariable("eventLocation", registration.getEvent().getLocation());
        ctx.setVariable("ticketType",    registration.getTicketTier().getTicketType());
        ctx.setVariable("price",         registration.getTicketTier().getPrice());
        ctx.setVariable("qrCodeUuid",    registration.getQrCodeUuid());
        ctx.setVariable("registrationDate", registration.getRegistrationDate());
        return ctx;
    }

    /**
     * QR kod PNG dosyasını MimeMessage eki olarak ekler.
     * Dosya yoksa uyarı loglar ama exception fırlatmaz.
     */
    private void attachQrCode(MimeMessageHelper helper, String uuid) throws MessagingException {
        Path qrPath = qrCodeService.getQrCodePath(uuid);
        File qrFile = qrPath.toFile();

        if (qrFile.exists()) {
            FileSystemResource res = new FileSystemResource(qrFile);
            helper.addAttachment("biletim-qr.png", res);
        } else {
            log.warn("QR kod dosyası bulunamadı, email eksiz gönderildi: {}", qrPath);
        }
    }
}
