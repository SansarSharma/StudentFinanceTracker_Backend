package com.studentfinancetracker.csvService.Exception;

import java.util.List;

/**
 * An uploaded CSV, or the worksheet name sent with it, was rejected. It carries one message per
 * problem so the user can fix the whole file in one go.
 *
 * Used by: CsvParser, CsvImportService, CsvController (thrown), CsvExceptionHandler (mapped to
 *          400).
 */
public class CsvValidationException extends RuntimeException {

   private final List<String> details;

   public CsvValidationException(List<String> details) {
       super("CSV validation failed");
       this.details = details;
   }

   public List<String> getDetails() {
       return List.copyOf(details);
   }

}
