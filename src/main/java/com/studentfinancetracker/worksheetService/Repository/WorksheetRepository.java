package com.studentfinancetracker.worksheetService.Repository;

import com.studentfinancetracker.worksheetService.Model.Worksheet;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Database access for worksheets. findByUserIdOrderByIdAsc lists the worksheets a user owns in
 * creation order and is served by the idx_worksheets_user_id index. purgeByUserId deletes every
 * worksheet of one user in a single statement and returns how many rows it removed.
 *
 * Used by: WorksheetService.
 * Uses: Worksheet.
 *
 * Notes:
 *   - purgeByUserId is a bulk delete: it runs in the database without loading the worksheets. Their
 *     transactions go with them through the ON DELETE CASCADE foreign key on transactions. It must
 *     run inside a transaction, which WorksheetService.purgeByUser opens.
 */
public interface WorksheetRepository extends JpaRepository<Worksheet, Long> {

   List<Worksheet> findByUserIdOrderByIdAsc(Long userId);

   @Modifying
   @Query("DELETE FROM Worksheet w WHERE w.userId = :userId")
   int purgeByUserId(@Param("userId") Long userId);

}
