package com.studentfinancetracker.systemService.Service;

/**
 * One recent failed request: when it happened, its method, its path pattern and its status.
 *
 * Used by: ActivityCollector, ActivitySnapshot, adminService's ActivityErrorView.
 */
public record ActivityError(
       String timestamp,
       String method,
       String path,
       int status
) {
}
