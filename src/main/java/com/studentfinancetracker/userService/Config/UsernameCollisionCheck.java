package com.studentfinancetracker.userService.Config;

import com.studentfinancetracker.userService.Model.User;
import com.studentfinancetracker.userService.Repository.UserRepository;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Startup check that protects username normalization. Usernames are matched after trimming and
 * lowercasing, so two stored names that differ only by case or surrounding spaces would make one
 * login resolve to the other account.
 *
 * Flow:
 *   1. At startup, read every username and group them by their trimmed, lowercased form.
 *   2. If any group holds more than one name, stop the application with a message that lists the
 *      colliding names, so they can be renamed or merged by hand.
 *
 * Used by: Spring Boot, once at startup (ApplicationRunner).
 * Uses: UserRepository.
 */
@Component("userUsernameCollisionCheck")
public class UsernameCollisionCheck implements ApplicationRunner {

   private final UserRepository userRepository;

   public UsernameCollisionCheck(UserRepository userRepository) {
       this.userRepository = userRepository;
   }

   @Override
   public void run(ApplicationArguments args) {
       Map<String, List<String>> byNormalized = new LinkedHashMap<>();
       for (User user : userRepository.findAll()) {
           String normalized = user.getUsername().strip().toLowerCase(Locale.ROOT);
           byNormalized.computeIfAbsent(normalized, k -> new ArrayList<>()).add(user.getUsername());
       }
       List<String> collisions = byNormalized.values().stream()
               .filter(group -> group.size() > 1)
               .map(group -> "{" + String.join(", ", group) + "}")
               .toList();
       if (!collisions.isEmpty()) {
           throw new IllegalStateException(
                   "Username normalization cannot be enforced — these existing usernames collide when "
                           + "trimmed + lowercased; rename/merge them, then restart: " + String.join(" ", collisions));
       }
   }

}
