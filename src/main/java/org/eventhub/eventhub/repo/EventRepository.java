package org.eventhub.eventhub.repo;

import org.eventhub.eventhub.dto.event.EventResponseDto;
import org.eventhub.eventhub.dto.event.EventSummaryResponseDto;
import org.eventhub.eventhub.entity.Event;
import org.eventhub.eventhub.enums.EventStatus;
import org.eventhub.eventhub.service.EventSummaryProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface EventRepository extends JpaRepository<Event, Long>, JpaSpecificationExecutor<Event> {

    @Query("""
    SELECT new org.eventhub.eventhub.dto.event.EventSummaryResponseDto(
        e.id, e.title, e.startTime, e.eventStatus, e.location, e.category.name, e.imagePath
    )
    FROM Event e
    JOIN e.category c
""")
    List<EventSummaryResponseDto> findAllEventsSummary();

    @Query("""
               SELECT new org.eventhub.eventhub.dto.event.EventResponseDto(
                   e.id,
                   e.title,
                   e.description,
                   e.startTime,
                   e.endTime,
                   e.eventType,
                   e.eventStatus,
                   e.location,
                   e.maxCapacity,
                   e.category.name,
                   e.organizer.userName
            )
                   FROM Event e
                   WHERE e.id = :id
            """)
    Optional<EventResponseDto> findEventDetailById(@Param("id") Long id);


    // Removed old native search query in favor of JpaSpecificationExecutor
    // Organizatörün kendi etkinlikleri (dashboard için)
    @Query("""
            SELECT new org.eventhub.eventhub.dto.event.EventSummaryResponseDto(
                e.id, e.title, e.startTime, e.eventStatus, e.location, c.name, e.imagePath
            )
            FROM Event e
            JOIN e.category c
            WHERE e.organizer.id = :organizerId
            """)
    List<EventSummaryResponseDto> findByOrganizerId(@Param("organizerId") Long organizerId);

    List<Event> findByEndTimeBeforeAndEventStatus(LocalDateTime endTime, EventStatus eventStatus);


    // Admin istatistik sorguları
    long countByEventStatus(EventStatus status);

    // Admin — tüm etkinlikler (category + organizer JOIN)
    @Query("""
            SELECT DISTINCT e FROM Event e
            LEFT JOIN FETCH e.category
            LEFT JOIN FETCH e.organizer
            ORDER BY e.createdAt DESC
            """)
    List<Event> findAllWithDetails();
}
