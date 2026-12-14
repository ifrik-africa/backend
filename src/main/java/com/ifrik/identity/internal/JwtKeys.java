package com.ifrik.identity.internal;

import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/** Paire de clés RSA lue depuis la configuration (PEM PKCS#8 et X.509, ou leur base64 sur une ligne). */
record JwtKeys(RSAPublicKey publicKey, RSAPrivateKey privateKey) {

    static JwtKeys from(JwtProperties properties) {
        try {
            KeyFactory factory = KeyFactory.getInstance("RSA");
            RSAPrivateKey privateKey = (RSAPrivateKey) factory
                    .generatePrivate(new PKCS8EncodedKeySpec(decode(properties.privateKey())));
            RSAPublicKey publicKey = (RSAPublicKey) factory
                    .generatePublic(new X509EncodedKeySpec(decode(properties.publicKey())));
            if (privateKey instanceof RSAPrivateCrtKey crt && !crt.getPublicExponent().equals(publicKey.getPublicExponent())
                    || !privateKey.getModulus().equals(publicKey.getModulus())) {
                throw new IllegalStateException("IFRIK_JWT_PUBLIC_KEY ne correspond pas à IFRIK_JWT_PRIVATE_KEY.");
            }
            return new JwtKeys(publicKey, privateKey);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Clés JWT illisibles : attendu une clé privée PKCS#8 et une clé publique X.509 (PEM ou base64).", e);
        }
    }

    private static byte[] decode(String pem) {
        String base64 = pem.replaceAll("-----(BEGIN|END)[^-]*-----", "")
                .replace("\\n", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(base64);
    }
}
