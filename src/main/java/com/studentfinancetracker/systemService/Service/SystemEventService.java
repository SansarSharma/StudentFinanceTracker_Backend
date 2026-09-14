package com.studentfinancetracker.systemService.Service;

import com.studentfinancetracker.systemService.Model.SystemEvent;
import com.studentfinancetracker.systemService.Repository.SystemEventRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Stores and reads the audit log: notable events such as failed logins and admin actions. Events
 * are low in volume; ordinary requests are never logged here.
 *
 * Flow:
 *   1. record: save the event with the current time.
 *   2. Then keep the table bounded: if it holds more than 10,000 rows, delete all but the newest
 *      9,000. Trimming down to a lower mark means rows are removed a thousand at a time instead of
 *      one per insert.
 *   3. listRecent: the newest 200 events, newest first. Events recorded in the same second are
 *      ordered by id, newest first.
 *
 * Used by: SystemEventDataToObject, on behalf of InternalEventController.
 * Uses: SystemEventRepository.
 *
 * Notes:
 *   - The row count in step 2 includes the event just saved: count() flushes the pending insert
 *     first.
 */
@Service
public class SystemEventService {

    private static final long RETENTION_MAX = 10_000;
    private static final long RETENTION_TARGET = 9_000;

    private final SystemEventRepository systemEventRepository;

    public SystemEventService(SystemEventRepository systemEventRepository) {
        this.systemEventRepository = systemEventRepository;
    }

    @Transactional
    public SystemEvent record(String eventType, Long actorUserId, String actorUsername, String message) {
        SystemEvent saved = systemEventRepository.save(new SystemEvent(eventType, actorUserId, actorUsername, message));
        enforceRetention();
        return saved;
    }

    @Transactional(readOnly = true)
    public List<SystemEvent> listRecent() {
        return systemEventRepository.findTop200ByOrderByOccurredAtDescIdDesc();
    }

    private void enforceRetention() {
        if (systemEventRepository.count() > RETENTION_MAX) {
            systemEventRepository.trimToNewest(RETENTION_TARGET);
        }
    }

}
