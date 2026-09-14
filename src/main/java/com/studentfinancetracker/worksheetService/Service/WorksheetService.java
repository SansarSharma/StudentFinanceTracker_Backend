package com.studentfinancetracker.worksheetService.Service;

import com.studentfinancetracker.worksheetService.Enums.WorksheetSource;
import com.studentfinancetracker.worksheetService.Exception.WorksheetNotFoundException;
import com.studentfinancetracker.worksheetService.Model.Worksheet;
import com.studentfinancetracker.worksheetService.Repository.WorksheetRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Business logic for worksheets, the user-owned container that transactions belong to. Every public
 * operation is scoped to the caller: a worksheet that belongs to someone else is reported as not
 * found (404, never 403), so its existence is not revealed.
 *
 * Flow:
 *   1. create: saves a new worksheet in status DRAFT. The public path always uses source FRESH; the
 *      internal path passes the source in (csvService creates CSV_UPLOAD worksheets).
 *   2. getOwned, rename, delete: load the worksheet, check that its owner is the caller, then act.
 *      Deleting a worksheet also removes its transactions through the database foreign key (ON
 *      DELETE CASCADE).
 *   3. listByUser: every worksheet the caller owns, in creation order (by id).
 *   4. getById, markSaved: internal path only, with no ownership check, because the calling service
 *      has already verified ownership at its own public entry. markSaved moves the worksheet from
 *      DRAFT to SAVED.
 *   5. purgeByUser: internal path only, used when a user deletes their account. Deletes every
 *      worksheet of the given user in one statement (their transactions cascade with them) and
 *      returns the number deleted. A user with no worksheets is not an error: the answer is 0, so
 *      the purge can safely run again.
 *
 * Used by: WorksheetDataToObject, on behalf of WorksheetController and InternalWorksheetController.
 * Uses: WorksheetRepository.
 */
@Service
public class WorksheetService {

    private final WorksheetRepository worksheetRepository;

    public WorksheetService(WorksheetRepository worksheetRepository) {
        this.worksheetRepository = worksheetRepository;
    }

    @Transactional
    public Worksheet create(Long userId, String name) {
        return create(userId, name, WorksheetSource.FRESH);
    }

    @Transactional
    public Worksheet create(Long userId, String name, WorksheetSource source) {
        return worksheetRepository.save(new Worksheet(userId, name, source));
    }

    @Transactional
    public Worksheet markSaved(Long id) {
        Worksheet worksheet = getById(id);
        worksheet.markSaved();
        return worksheetRepository.save(worksheet);
    }

    @Transactional(readOnly = true)
    public Worksheet getById(Long id) {
        return worksheetRepository.findById(id)
                .orElseThrow(() -> new WorksheetNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public Worksheet getOwned(Long id, Long callerId) {
        Worksheet worksheet = getById(id);
        if (!worksheet.getUserId().equals(callerId)) {
            throw new WorksheetNotFoundException(id);
        }
        return worksheet;
    }

    @Transactional(readOnly = true)
    public List<Worksheet> listByUser(Long userId) {
        return worksheetRepository.findByUserIdOrderByIdAsc(userId);
    }

    @Transactional
    public Worksheet rename(Long id, String name, Long callerId) {
        Worksheet worksheet = getOwned(id, callerId);
        worksheet.setName(name);
        return worksheetRepository.save(worksheet);
    }

    @Transactional
    public void delete(Long id, Long callerId) {
        getOwned(id, callerId);
        worksheetRepository.deleteById(id);
    }

    @Transactional
    public int purgeByUser(Long userId) {
        return worksheetRepository.purgeByUserId(userId);
    }

}
