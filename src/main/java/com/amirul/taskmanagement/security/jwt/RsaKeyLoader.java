package com.amirul.taskmanagement.security.jwt;

import java.io.IOException;
import java.io.InputStream;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;

import org.springframework.core.io.Resource;
import org.springframework.security.converter.RsaKeyConverters;

public final class RsaKeyLoader {

	private RsaKeyLoader() {
	}

	public static RsaKeyMaterial load(Resource privateKeyResource, Resource publicKeyResource) {
		try (InputStream privateStream = privateKeyResource.getInputStream();
				InputStream publicStream = publicKeyResource.getInputStream()) {
			RSAPrivateKey privateKey = RsaKeyConverters.pkcs8().convert(privateStream);
			RSAPublicKey publicKey = RsaKeyConverters.x509().convert(publicStream);
			if (privateKey == null || publicKey == null) {
				throw new IllegalStateException("JWT RSA key files could not be parsed");
			}
			if (privateKey.getModulus().bitLength() < 2048 || publicKey.getModulus().bitLength() < 2048) {
				throw new IllegalStateException("JWT RSA keys must be at least 2048 bits");
			}
			if (!privateKey.getModulus().equals(publicKey.getModulus())) {
				throw new IllegalStateException("JWT public and private keys do not form a matching RSA key pair");
			}
			if (privateKey instanceof RSAPrivateCrtKey crtKey
					&& !crtKey.getPublicExponent().equals(publicKey.getPublicExponent())) {
				throw new IllegalStateException("JWT public and private keys do not form a matching RSA key pair");
			}
			return new RsaKeyMaterial(publicKey, privateKey);
		} catch (IOException | IllegalArgumentException exception) {
			throw new IllegalStateException("Unable to load JWT RSA keys; check the configured PEM files", exception);
		}
	}
}
