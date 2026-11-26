package com.amirul.taskmanagement.security.jwt;

import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

public record RsaKeyMaterial(RSAPublicKey publicKey, RSAPrivateKey privateKey) {
}
