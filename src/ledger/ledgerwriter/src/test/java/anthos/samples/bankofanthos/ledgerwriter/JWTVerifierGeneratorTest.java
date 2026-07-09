/*
 * Copyright 2020, Google LLC.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package anthos.samples.bankofanthos.ledgerwriter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JWTVerifierGeneratorTest {

    private static final String ACCOUNT = "1234567890";
    private static final int RSA_KEY_SIZE = 2048;

    private static KeyPair keyPair;
    private static KeyPair otherKeyPair;

    @TempDir
    Path tempDir;

    private final JWTVerifierGenerator jwtVerifierGenerator =
            new JWTVerifierGenerator();

    @BeforeAll
    static void generateKeys() throws NoSuchAlgorithmException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(RSA_KEY_SIZE);
        keyPair = generator.generateKeyPair();
        otherKeyPair = generator.generateKeyPair();
    }

    private Path writePublicKeyPem(KeyPair pair) throws IOException {
        String encoded = Base64.getMimeEncoder().encodeToString(
                pair.getPublic().getEncoded());
        String pem = "-----BEGIN PUBLIC KEY-----\n"
                + encoded + "\n-----END PUBLIC KEY-----\n";
        Path keyFile = tempDir.resolve("jwtRS256.key.pub");
        Files.writeString(keyFile, pem);
        return keyFile;
    }

    private static String signToken(KeyPair pair, Date expiresAt) {
        Algorithm algorithm = Algorithm.RSA256(
                (RSAPublicKey) pair.getPublic(),
                (RSAPrivateKey) pair.getPrivate());
        return JWT.create()
                .withClaim(LedgerWriterController.JWT_ACCOUNT_KEY, ACCOUNT)
                .withExpiresAt(expiresAt)
                .sign(algorithm);
    }

    @Test
    @DisplayName("Given a valid public key file, the generated verifier " +
            "accepts a token signed with the matching private key")
    void generatedVerifierAcceptsValidToken() throws IOException {
        // Given
        Path keyFile = writePublicKeyPem(keyPair);
        String token = signToken(keyPair,
                Date.from(Instant.now().plusSeconds(3600)));

        // When
        JWTVerifier verifier = jwtVerifierGenerator.generateJWTVerifier(
                keyFile.toString());
        DecodedJWT jwt = verifier.verify(token);

        // Then
        assertNotNull(jwt);
        assertEquals(ACCOUNT, jwt.getClaim(
                LedgerWriterController.JWT_ACCOUNT_KEY).asString());
    }

    @Test
    @DisplayName("Given a token signed with a different private key, " +
            "the generated verifier rejects it")
    void generatedVerifierRejectsTokenSignedWithOtherKey()
            throws IOException {
        // Given
        Path keyFile = writePublicKeyPem(keyPair);
        String token = signToken(otherKeyPair,
                Date.from(Instant.now().plusSeconds(3600)));

        // When
        JWTVerifier verifier = jwtVerifierGenerator.generateJWTVerifier(
                keyFile.toString());

        // Then
        assertThrows(JWTVerificationException.class, () -> {
            verifier.verify(token);
        });
    }

    @Test
    @DisplayName("Given an expired token, the generated verifier rejects it")
    void generatedVerifierRejectsExpiredToken() throws IOException {
        // Given
        Path keyFile = writePublicKeyPem(keyPair);
        String token = signToken(keyPair,
                Date.from(Instant.now().minusSeconds(3600)));

        // When
        JWTVerifier verifier = jwtVerifierGenerator.generateJWTVerifier(
                keyFile.toString());

        // Then
        assertThrows(JWTVerificationException.class, () -> {
            verifier.verify(token);
        });
    }

    @Test
    @DisplayName("Given a nonexistent public key path, " +
            "GenerateKeyException is thrown")
    void generateVerifierFailsWhenKeyFileMissing() {
        // Given
        String missingPath = tempDir.resolve("no-such-key.pub").toString();

        // When, Then
        assertThrows(JWTVerifierGenerator.GenerateKeyException.class, () -> {
            jwtVerifierGenerator.generateJWTVerifier(missingPath);
        });
    }

    @Test
    @DisplayName("Given a malformed public key file, " +
            "GenerateKeyException is thrown")
    void generateVerifierFailsWhenKeyFileMalformed() throws IOException {
        // Given
        Path keyFile = tempDir.resolve("malformed.key.pub");
        Files.writeString(keyFile, "-----BEGIN PUBLIC KEY-----\n"
                + Base64.getEncoder().encodeToString(
                        "not a real RSA key".getBytes())
                + "\n-----END PUBLIC KEY-----\n");

        // When, Then
        assertThrows(JWTVerifierGenerator.GenerateKeyException.class, () -> {
            jwtVerifierGenerator.generateJWTVerifier(keyFile.toString());
        });
    }
}
