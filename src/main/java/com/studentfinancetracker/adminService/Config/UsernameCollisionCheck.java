package com.studentfinancetracker.adminService.Config;

import com.studentfinancetracker.adminService.Model.Admin;
import com.studentfinancetracker.adminService.Repository.AdminRepository;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Startup check that protects admin username normalization, the counterpart of userService's check.
 * Admin usernames are matched after trimming and lowercasing, so two stored names that differ only
 * by case or surrounding spaces would make one login resolve to the other account.
 *
 * Flow:
 *   1. At startup, read every admin username and group them by their trimmed, lowercased form.
 *   2. If any group holds more than one name, stop the application with a message that lists the
 *      colliding names, so they can be renamed or merged by hand.
 *
 * Used by: Spring Boot, once at startup (ApplicationRunner).
 * Uses: AdminRepository.
 */
@Component("adminUsernameCollisionCheck")
public class UsernameCollisionCheck implements ApplicationRunner {

   private final AdminRepository adminRepository;

   public UsernameCollisionCheck(AdminRepository adminRepository) {
       this.adminRepository = adminRepository;
   }

   @Override
   public void run(ApplicationArguments args) {
       Map<String, List<String>> byNormalized = new LinkedHashMap<>();
       for (Admin admin : adminRepository.findAll()) {
           String normalized = admin.getUsername().strip().toLowerCase(Locale.ROOT);
           byNormalized.computeIfAbsent(normalized, k -> new ArrayList<>()).add(admin.getUsername());
       }
       List<String> collisions = byNormalized.values().stream()
               .filter(group -> group.size() > 1)
               .map(group -> "{" + String.join(", ", group) + "}")
               .toList();
       if (!collisions.isEmpty()) {
           throw new IllegalStateException(
                   "Admin username normalization cannot be enforced — these existing admin usernames collide "
                           + "when trimmed + lowercased; rename/merge them, then restart: " + String.join(" ", collisions));
       }
   }

}
