package com.amirul.taskmanagement.user;

import java.util.Optional;
import java.util.UUID;

import com.amirul.taskmanagement.user.dto.AssignableUserResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface UserRepository extends JpaRepository<User, UUID> {
	boolean existsByRole(UserRole role);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from User u where u.id = :userId")
	Optional<User> findByIdForPasswordChange(@Param("userId") UUID userId);

	@Query(value = "select new com.amirul.taskmanagement.user.dto.AssignableUserResponse(u.id, u.username) "
			+ "from User u where u.id <> :excludedUserId",
		countQuery = "select count(u) from User u where u.id <> :excludedUserId")
	Page<AssignableUserResponse> findAssignableUsers(@Param("excludedUserId") UUID excludedUserId, Pageable pageable);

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
