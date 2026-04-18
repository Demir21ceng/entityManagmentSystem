package org.eventhub.eventhub.service;

import org.eventhub.eventhub.entity.Registration;

/**
 * Email gönderim servisi.
 * Tüm metodlar @Async ile asenkron çalışır — email fail olsa transaction rollback olmaz.
 */
public interface EmailService {

    /**
     * Kayıt onay emaili + QR kod eki gönderir.
     * ATTENDEE'ye gider.
     */
    void sendRegistrationConfirmation(Registration registration);

    /**
     * Kayıt iptal bildirimi gönderir.
     * ATTENDEE'ye gider.
     */
    void sendCancellationNotification(Registration registration);

    /**
     * Etkinlik hatırlatma emaili gönderir (scheduler tarafından çağrılır).
     * ATTENDEE'ye gider, etkinlikten 1 gün önce.
     */
    void sendEventReminder(Registration registration);
}
