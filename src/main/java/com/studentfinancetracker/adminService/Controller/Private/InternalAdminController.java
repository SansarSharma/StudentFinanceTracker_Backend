package com.studentfinancetracker.adminService.Controller.Private;

import com.studentfinancetracker.adminService.DataToObject.AdminDataToObject;
import com.studentfinancetracker.adminService.DataToObject.Request.AdminRequest;
import com.studentfinancetracker.adminService.DataToObject.Respond.Private.InternalAdminResponse;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

/**
 * Service-to-service admin API, reachable only on the internal port with a valid service token.
 *
 * Endpoints:
 *   - POST /internal/admins/verify: check an admin's username and password; answers the admin's id
 *     and username, or 401. Called by authenticationService for an admin login.
 *
 * Used by: authenticationService (over REST).
 * Uses: AdminDataToObject.
 */
@RestController
@RequestMapping("/internal/admins")
public class InternalAdminController {

   private final AdminDataToObject adminDataToObject;

   public InternalAdminController(AdminDataToObject adminDataToObject) {
       this.adminDataToObject = adminDataToObject;
   }

   @PostMapping("/verify")
   public ResponseEntity<InternalAdminResponse> verify(@Valid @RequestBody AdminRequest request) {
       return ResponseEntity.ok(adminDataToObject.verifyInternal(request));
   }
}
