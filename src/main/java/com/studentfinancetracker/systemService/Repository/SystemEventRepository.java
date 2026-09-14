package com.studentfinancetracker.systemService.Repository;

import com.studentfinancetracker.systemService.Model.SystemEvent;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Database access for the audit log: the newest 200 events for the admin feed, and trimToNewest,
 * which deletes every row except the newest N to keep the table bounded. Ids grow with time, so the
 * newest rows are the ones with the highest ids.
 *
 * Used by: SystemEventService.
 * Uses: SystemEvent.
 *
 * Notes:
 *   - occurred_at has whole-second precision, so several events can share one value. The feed breaks
 *     those ties by id, newest first, so it lists them in the same order on every load and agrees
 *     with the order trimToNewest keeps.
 *   - trimToNewest is one native DELETE: the subquery selects the ids of the newest rows, and every
 *     other row is removed in the database without being loaded.
 */
public interface SystemEventRepository extends JpaRepository<SystemEvent, Long> {

   List<SystemEvent> findTop200ByOrderByOccurredAtDescIdDesc();

   @Modifying
   @Query(value = "DELETE FROM system_events WHERE id NOT IN " +
           "(SELECT id FROM (SELECT id FROM system_events ORDER BY id DESC LIMIT :keep) AS newest)",
           nativeQuery = true)
   int trimToNewest(@Param("keep") long keep);

}
