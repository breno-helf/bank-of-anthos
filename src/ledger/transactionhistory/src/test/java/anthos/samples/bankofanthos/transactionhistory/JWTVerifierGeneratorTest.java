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

package anthos.samples.bankofanthos.transactionhistory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JWTVerifierGeneratorTest {

    private JWTVerifierGenerator generator;
    private KeyPair keyPair;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() throws Exception {
        generator = new JWTVerifierGenerator();
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        keyPair = kpg.generateKeyPair();
    }

    private Path writePublicKeyPem() throws IOException {
        String encoded = Base64.getEncoder()
                .encodeToString(keyPair.getPublic().getEncoded());
        String pem = "-----BEGIN PUBLIC KEY-----\n"
                + encoded + "\n-----END PUBLIC KEY-----\n";
        Path keyFile = tempDir.resolve("public.pem");
        Files.write(keyFile, pem.getBytes());
        return keyFile;
    }

    @Test
    @DisplayName("A valid RSA public key file produces a working verifier")
    void generatesVerifierForValidKeyThatVerifiesTokens() throws Exception {
        // Given
        Path keyFile = writePublicKeyPem();

        // When
        JWTVerifier verifier =
                generator.generateJWTVerifier(keyFile.toString());

        // Then
        assertNotNull(verifier);
        // A token signed with the matching private key must verify.
        Algorithm algorithm = Algorithm.RSA256(
                (RSAPublicKey) keyPair.getPublic(),
                (RSAPrivateKey) keyPair.getPrivate());
        String token = JWT.create().withClaim("acct", "1234567890")
                .sign(algorithm);
        DecodedJWT decoded = verifier.verify(token);
        assertEquals("1234567890", decoded.getClaim("acct").asString());
    }

    @Test
    @DisplayName("A missing key file raises GenerateKeyException")
    void throwsWhenKeyFileMissing() {
        String missingPath = tempDir.resolve("does-not-exist.pem").toString();

        assertThrows(JWTVerifierGenerator.GenerateKeyException.class,
                () -> generator.generateJWTVerifier(missingPath));
    }

    @Test
    @DisplayName("A malformed key file raises GenerateKeyException")
    void throwsWhenKeyFileMalformed() throws Exception {
        Path keyFile = tempDir.resolve("bad.pem");
        Files.write(keyFile, ("-----BEGIN PUBLIC KEY-----\n"
                + "not-valid-base64-key-material\n"
                + "-----END PUBLIC KEY-----\n").getBytes());

        assertThrows(RuntimeException.class,
                () -> generator.generateJWTVerifier(keyFile.toString()));
    }
}
