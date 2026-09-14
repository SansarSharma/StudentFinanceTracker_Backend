package com.studentfinancetracker.worksheetService.Controller.Private;

import com.studentfinancetracker.worksheetService.DataToObject.WorksheetDataToObject;
import com.studentfinancetracker.worksheetService.DataToObject.Request.Private.InternalWorksheetRequest;
import com.studentfinancetracker.worksheetService.DataToObject.Respond.WorksheetPurgeResponse;
import com.studentfinancetracker.worksheetService.DataToObject.Respond.WorksheetResponse;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service worksheet API. It is reachable only on the internal port with a valid service
 * token, and it is how the other services find out who owns a worksheet. There is no ownership
 * check here: each calling service checks ownership at its own public entry point.
 *
 * Endpoints:
 *   - GET /internal/worksheets/{id}: read a worksheet, including its owner. Called by
 *     transactionService, analyticsService, chartService and csvService.
 *   - POST /internal/worksheets: create a worksheet with an explicit source. Called by csvService
 *     on import.
 *   - POST /internal/worksheets/{id}/save: mark a worksheet SAVED. Called by csvService on save.
 *   - DELETE /internal/worksheets?userId=: delete every worksheet of a user, with their
 *     transactions, and answer the number deleted (0 is a success). Called by
 *     authenticationService when the user deletes their account.
 *
 * Used by: transactionService, analyticsService, chartService, csvService, authenticationService
 *          (over REST).
 * Uses: WorksheetDataToObject.
 */
@RestController
@RequestMapping("/internal/worksheets")
public class InternalWorksheetController {

    private final WorksheetDataToObject worksheetDataToObject;

    public InternalWorksheetController(WorksheetDataToObject worksheetDataToObject) {
        this.worksheetDataToObject = worksheetDataToObject;
    }

    @GetMapping("/{id}")
    public ResponseEntity<WorksheetResponse> get(@PathVariable Long id) {
        return ResponseEntity.ok(worksheetDataToObject.getInternal(id));
    }

    @PostMapping
    public ResponseEntity<WorksheetResponse> create(@Valid @RequestBody InternalWorksheetRequest request) {
        return ResponseEntity.ok(worksheetDataToObject.createInternal(request));
    }

    @PostMapping("/{id}/save")
    public ResponseEntity<WorksheetResponse> save(@PathVariable Long id) {
        return ResponseEntity.ok(worksheetDataToObject.markSaved(id));
    }

    @DeleteMapping
    public ResponseEntity<WorksheetPurgeResponse> purgeByUser(@RequestParam Long userId) {
        return ResponseEntity.ok(worksheetDataToObject.purgeByUser(userId));
    }

}
