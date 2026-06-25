package org.eventhub.eventhub.repo;

import org.eventhub.eventhub.entity.Registration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RegistrationRepository extends JpaRepository<Registration,Long> {
    // Kullanıcı bu etkinliğe zaten kayıtlı mı?
    boolean existsByAttendeeIdAndEventId(Long attendeeId, Long eventId);
    
    // Kullanıcının bir etkinliğe ait kaydı
    Optional<Registration> findByEventIdAndAttendeeId(Long eventId, Long attendeeId);

    // QR Kod ile check-in için bilet bulma
    Optional<Registration> findByQrCodeUuid(String qrCodeUuid);

    // Kullanıcının kendi biletlerini görmesi
    List<Registration> findByAttendeeId(Long attendeeId);

    // Organizatörün etkinliğine ait tüm kayıtlar (dashboard için)
    List<Registration> findByEventId(Long eventId);

    // Admin silme işlemleri için cascade
    void deleteByAttendeeId(Long attendeeId);
    void deleteByEventId(Long eventId);

    // Hatırlatma e-postaları için sorgu
    List<Registration> findByStatusAndIsReminderSentFalseAndEventStartTimeBetween(
            org.eventhub.eventhub.enums.RegistrationStatus status, 
            java.time.LocalDateTime start, 
            java.time.LocalDateTime end);

    // RAPORLAMALAR İÇİN
    @org.springframework.data.jpa.repository.Query("SELECT c.id, c.name, COUNT(r.id) FROM Registration r JOIN r.event e JOIN e.category c WHERE r.status <> org.eventhub.eventhub.enums.RegistrationStatus.CANCELLED GROUP BY c.id, c.name ORDER BY COUNT(r.id) DESC")
    List<Object[]> findPopularCategories();

    @org.springframework.data.jpa.repository.Query("SELECT e.id, e.title, COUNT(r.id), SUM(t.price) FROM Registration r JOIN r.event e JOIN r.ticketTier t WHERE r.status <> org.eventhub.eventhub.enums.RegistrationStatus.CANCELLED GROUP BY e.id, e.title ORDER BY COUNT(r.id) DESC")
    List<Object[]> findTopSellingEvents();

    @org.springframework.data.jpa.repository.Query(value = "SELECT to_char(r.registration_date, 'YYYY-MM') as month, SUM(t.price) as revenue FROM registrations r JOIN ticket_tiers t ON r.ticket_tier_id = t.id WHERE r.status <> 'CANCELLED' GROUP BY month ORDER BY month DESC", nativeQuery = true)
    List<Object[]> findMonthlyRevenue();
}
