package com.amirul.taskmanagement.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import org.junit.jupiter.api.Test;

class UsernameNormalizerTests {

	@Test
	void trimsWhitespaceAndLowercasesUsingLocaleIndependentRules() {
		assertThat(UsernameNormalizer.normalize(" \tAmIrUl\n ")).isEqualTo("amirul");
	}

	@Test
	void doesNotTruncateValuesThatExceedTheDatabaseMaximum() {
		String tooLong = "A".repeat(101);

		assertThat(UsernameNormalizer.normalize(tooLong)).hasSize(101).isEqualTo("a".repeat(101));
	}

	@Test
	void rejectsNullInput() {
		assertThatNullPointerException().isThrownBy(() -> UsernameNormalizer.normalize(null));
	}
}
