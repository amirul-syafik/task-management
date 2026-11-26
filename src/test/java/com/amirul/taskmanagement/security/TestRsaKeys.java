package com.amirul.taskmanagement.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

public final class TestRsaKeys {

	public static final KeyPair KEY_PAIR = generateKeyPair();
	public static final PemFiles PEM_FILES = createPemFiles(KEY_PAIR);

	private TestRsaKeys() {
	}

	private static KeyPair generateKeyPair() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
			generator.initialize(2048);
			return generator.generateKeyPair();
		} catch (GeneralSecurityException exception) {
			throw new ExceptionInInitializerError(exception);
		}
	}

	private static PemFiles createPemFiles(KeyPair keyPair) {
		try {
			Path directory = Files.createTempDirectory("task-management-test-jwt-");
			directory.toFile().deleteOnExit();
			Path privateFile = directory.resolve("jwt-private.pem");
			Path publicFile = directory.resolve("jwt-public.pem");
			Files.writeString(privateFile, pem("PRIVATE KEY", keyPair.getPrivate().getEncoded()), StandardCharsets.US_ASCII);
			Files.writeString(publicFile, pem("PUBLIC KEY", keyPair.getPublic().getEncoded()), StandardCharsets.US_ASCII);
			privateFile.toFile().deleteOnExit();
			publicFile.toFile().deleteOnExit();
			return new PemFiles(privateFile.toUri().toString(), publicFile.toUri().toString());
		} catch (IOException exception) {
			throw new ExceptionInInitializerError(exception);
		}
	}

	private static String pem(String label, byte[] encoded) {
		String body = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(encoded);
		return "-----BEGIN " + label + "-----\n" + body + "\n-----END " + label + "-----\n";
	}

	public record PemFiles(String privateUri, String publicUri) {
	}
}
