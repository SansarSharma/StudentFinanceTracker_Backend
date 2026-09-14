package com.studentfinancetracker.userService.Repository;

import com.studentfinancetracker.userService.Model.User;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Database access for users. Lookups by username are served by the unique index on that column.
 * findAllByOrderByIdAsc lists every user in creation order for the admin views, so the order is
 * decided here and not by the frontend.
 *
 * Used by: UserService, UsernameCollisionCheck.
 * Uses: User.
 */
public interface UserRepository extends JpaRepository<User, Long> {

   Optional<User> findByUsername(String username);

   boolean existsByUsername(String username);

   List<User> findAllByOrderByIdAsc();

}