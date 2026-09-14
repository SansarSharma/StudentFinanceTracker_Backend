package com.studentfinancetracker.adminService.DataToObject;

import com.studentfinancetracker.adminService.DataToObject.Request.AdminRequest;
import com.studentfinancetracker.adminService.DataToObject.Request.ChangePasswordRequest;
import com.studentfinancetracker.adminService.DataToObject.Request.CreateAdminRequest;
import com.studentfinancetracker.adminService.DataToObject.Respond.Private.InternalAdminResponse;
import com.studentfinancetracker.adminService.DataToObject.Respond.Public.ActivityView;
import com.studentfinancetracker.adminService.DataToObject.Respond.Public.AdminView;
import com.studentfinancetracker.adminService.DataToObject.Respond.Public.EventView;
import com.studentfinancetracker.adminService.DataToObject.Respond.Public.UserView;
import com.studentfinancetracker.adminService.Service.AdminService;
import com.studentfinancetracker.systemService.Service.ActivityCollector;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Sits between the admin controllers and AdminService: unpacks request records, calls the service
 * and converts the results into the response records of the admin panel. The activity counters are
 * the exception: they are read straight from systemService's ActivityCollector, which lives in the
 * same process.
 *
 * Used by: AdminController, InternalAdminController.
 * Uses: AdminService, systemService's ActivityCollector, and the response records AdminView,
 *       UserView, EventView, ActivityView and InternalAdminResponse.
 */
@Component
public class AdminDataToObject {

    private final AdminService adminService;
    private final ActivityCollector activityCollector;

    public AdminDataToObject(AdminService adminService, ActivityCollector activityCollector) {
        this.adminService = adminService;
        this.activityCollector = activityCollector;
    }

    public InternalAdminResponse verifyInternal(AdminRequest request) {
        return InternalAdminResponse.from(adminService.verifyCredentials(request.username(), request.password()));
    }

    public AdminView createAdmin(CreateAdminRequest request, Long creatorAdminId) {
        return AdminView.from(adminService.createAdmin(request.username(), request.password(), creatorAdminId));
    }

    public AdminView changePassword(Long adminId, ChangePasswordRequest request) {
        return AdminView.from(adminService.changePassword(adminId, request.currentPassword(), request.newPassword()));
    }

    public AdminView deleteAdmin(Long targetAdminId, Long actingAdminId) {
        return AdminView.from(adminService.deleteAdmin(targetAdminId, actingAdminId));
    }
    public List<UserView> listUsers() {
        return adminService.listUsers().stream().map(UserView::from).toList();
    }

    public UserView getUser(Long userId) {
        return UserView.from(adminService.getUser(userId));
    }

    public UserView suspendUser(Long userId, Long adminId) {
        return UserView.from(adminService.suspendUser(userId, adminId));
    }

    public UserView banUser(Long userId, Long adminId) {
        return UserView.from(adminService.banUser(userId, adminId));
    }

    public UserView restoreUser(Long userId, Long adminId) {
        return UserView.from(adminService.restoreUser(userId, adminId));
    }

    public ActivityView activity() {
        return ActivityView.from(activityCollector.snapshot());
    }

    public List<EventView> events() {
        return adminService.listEvents().stream().map(EventView::from).toList();
    }

}