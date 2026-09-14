package com.studentfinancetracker.adminService.Controller.Public;

import com.studentfinancetracker.adminService.DataToObject.AdminDataToObject;
import com.studentfinancetracker.adminService.DataToObject.Request.ChangePasswordRequest;
import com.studentfinancetracker.adminService.DataToObject.Request.CreateAdminRequest;
import com.studentfinancetracker.adminService.DataToObject.Respond.Public.ActivityView;
import com.studentfinancetracker.adminService.DataToObject.Respond.Public.AdminView;
import com.studentfinancetracker.adminService.DataToObject.Respond.Public.EventView;
import com.studentfinancetracker.adminService.DataToObject.Respond.Public.UserView;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;

import java.util.List;
import java.util.Map;

/**
 * The admin panel API. Every path requires an ADMIN token. Where an action is recorded in the audit
 * log, the acting admin's id is taken from the token.
 *
 * Endpoints:
 *   - GET /admin/ping: confirms the token is an admin token.
 *   - GET /admin/users, GET /admin/users/{id}: list users, read one user.
 *   - POST /admin/users/{id}/suspend, /ban, /restore: change a user's account state.
 *   - POST /admin/admins: create another admin (201). The password must be 8 to 72 characters.
 *   - POST /admin/password: change the caller's own password.
 *   - DELETE /admin/admins/{id}: delete another admin.
 *   - GET /admin/activity: request counters since the last restart.
 *   - GET /admin/events: the newest entries of the audit log.
 *
 * Used by: the frontend's admin panel.
 * Uses: AdminDataToObject. Errors are turned into JSON by AdminExceptionHandler.
 */
@RestController
@RequestMapping("/admin")
public class AdminController {

    private final AdminDataToObject adminDataToObject;

    public AdminController(AdminDataToObject adminDataToObject) {
        this.adminDataToObject = adminDataToObject;
    }

    @GetMapping("/ping")
    public ResponseEntity<Map<String, String>> ping() {
        return ResponseEntity.ok(Map.of("status", "ok", "scope", "admin"));
    }

    @GetMapping("/users")
    public ResponseEntity<List<UserView>> listUsers() {
        return ResponseEntity.ok(adminDataToObject.listUsers());
    }

    @GetMapping("/users/{id}")
    public ResponseEntity<UserView> getUser(@PathVariable Long id) {
        return ResponseEntity.ok(adminDataToObject.getUser(id));
    }

    @PostMapping("/users/{id}/suspend")
    public ResponseEntity<UserView> suspend(@AuthenticationPrincipal Long adminId, @PathVariable Long id) {
        return ResponseEntity.ok(adminDataToObject.suspendUser(id, adminId));
    }

    @PostMapping("/users/{id}/ban")
    public ResponseEntity<UserView> ban(@AuthenticationPrincipal Long adminId, @PathVariable Long id) {
        return ResponseEntity.ok(adminDataToObject.banUser(id, adminId));
    }

    @PostMapping("/users/{id}/restore")
    public ResponseEntity<UserView> restore(@AuthenticationPrincipal Long adminId, @PathVariable Long id) {
        return ResponseEntity.ok(adminDataToObject.restoreUser(id, adminId));
    }

    @PostMapping("/admins")
    public ResponseEntity<AdminView> createAdmin(@AuthenticationPrincipal Long adminId,
                                                 @Valid @RequestBody CreateAdminRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminDataToObject.createAdmin(request, adminId));
    }

    @PostMapping("/password")
    public ResponseEntity<AdminView> changePassword(@AuthenticationPrincipal Long adminId,
                                                    @Valid @RequestBody ChangePasswordRequest request) {
        return ResponseEntity.ok(adminDataToObject.changePassword(adminId, request));
    }

    @DeleteMapping("/admins/{id}")
    public ResponseEntity<AdminView> deleteAdmin(@AuthenticationPrincipal Long adminId, @PathVariable Long id) {
        return ResponseEntity.ok(adminDataToObject.deleteAdmin(id, adminId));
    }

    @GetMapping("/activity")
    public ResponseEntity<ActivityView> activity() {
        return ResponseEntity.ok(adminDataToObject.activity());
    }

    @GetMapping("/events")
    public ResponseEntity<List<EventView>> events() {
        return ResponseEntity.ok(adminDataToObject.events());
    }

}