package com.studentfinancetracker.systemService.Model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * JPA entity for the system_events table: one entry of the audit log. An event is never changed
 * after it is created.
 *
 * Rules:
 *   - occurredAt is set when the event is created and is stored in UTC.
 *   - An event holds a type (for example LOGIN_FAILED or USER_BANNED), the id and username it is
 *     about when known, and a short message. Request bodies and credentials are never stored.
 *   - The protected no-argument constructor exists only for JPA.
 *
 * Used by: SystemEventService, SystemEventRepository, InternalEventResponse.
 */
@Entity
@Table(name = "system_events")
public class SystemEvent {

   @Id
   @GeneratedValue(strategy = GenerationType.IDENTITY)
   private Long id;

   @Column(name = "occurred_at", nullable = false)
   private Instant occurredAt;

   @Column(name = "event_type", nullable = false, length = 50)
   private String eventType;

   @Column(name = "actor_user_id")
   private Long actorUserId;

   @Column(name = "actor_username", length = 50)
   private String actorUsername;

   @Column(name = "message", nullable = false, length = 500)
   private String message;

   protected SystemEvent() {
   }

   public SystemEvent(String eventType, Long actorUserId, String actorUsername, String message) {
       this.occurredAt = Instant.now();
       this.eventType = eventType;
       this.actorUserId = actorUserId;
       this.actorUsername = actorUsername;
       this.message = message;
   }

   public Long getId() {
       return id;
   }

   public Instant getOccurredAt() {
       return occurredAt;
   }

   public String getEventType() {
       return eventType;
   }

   public Long getActorUserId() {
       return actorUserId;
   }

   public String getActorUsername() {
       return actorUsername;
   }

   public String getMessage() {
       return message;
   }

}
