package com.amirul.taskmanagement.user;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID> {
	boolean existsByRole(UserRole role);

	@Query("select u from User u where u.username = :canonicalUsername")
	Optional<User> findByCanonicalUsername(@Param("canonicalUsername") String canonicalUsername);

	@Query("select count(u) from User u where u.username = :canonicalUsername")
	long countByCanonicalUsername(@Param("canonicalUsername") String canonicalUsername);

	default Optional<User> findByUsername(String username) {
		return findByCanonicalUsername(UsernameNormalizer.normalize(username));
	}

	default boolean existsByUsername(String username) {
		return countByCanonicalUsername(UsernameNormalizer.normalize(username)) > 0;
	}
}
