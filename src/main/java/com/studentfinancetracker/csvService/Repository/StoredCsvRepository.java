package com.studentfinancetracker.csvService.Repository;

import com.studentfinancetracker.csvService.Model.StoredCsv;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Database access for stored CSV snapshots. CsvSaveService inserts through it and, when a user
 * deletes their account, removes all of that user's snapshots with purgeByUserId. The finders by
 * user and by worksheet are ready for listing snapshots and are not called yet.
 *
 * Used by: CsvSaveService.
 * Uses: StoredCsv.
 *
 * Notes:
 *   - purgeByUserId is a bulk delete: one statement, without loading the snapshots, returning the
 *     number of rows removed. It must run inside a transaction, which CsvSaveService.purgeByUser
 *     opens.
 */
public interface StoredCsvRepository extends JpaRepository<StoredCsv, Long> {

   List<StoredCsv> findByUserId(Long userId);

   List<StoredCsv> findByWorksheetId(Long worksheetId);

   @Modifying
   @Query("DELETE FROM StoredCsv s WHERE s.userId = :userId")
   int purgeByUserId(@Param("userId") Long userId);

}
