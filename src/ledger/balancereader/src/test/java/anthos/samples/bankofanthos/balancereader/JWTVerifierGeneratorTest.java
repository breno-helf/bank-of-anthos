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

package anthos.samples.bankofanthos.balancereader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.Date;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class JWTVerifierGeneratorTest {

    private final JWTVerifierGenerator generator = new JWTVerifierGenerator();

    private static KeyPair rsaKeyPair() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        return kpg.generateKeyPair();
    }

    private static Path writePublicKeyPem(Path dir, RSAPublicKey publicKey)
            throws Exception {
        String encoded = Base64.getEncoder()
            .encodeToString(publicKey.getEncoded());
        String pem = "-----BEGIN PUBLIC KEY-----\n"
            + encoded + "\n-----END PUBLIC KEY-----\n";
        Path keyFile = dir.resolve("public.pem");
        Files.writeString(keyFile, pem);
        return keyFile;
    }

    @Test
    @DisplayName("A verifier built from the public key validates tokens "
        + "signed with the matching private key")
    void generatesVerifierThatAcceptsValidToken(@TempDir Path dir)
            throws Exception {
        KeyPair keyPair = rsaKeyPair();
        Path keyFile =
            writePublicKeyPem(dir, (RSAPublicKey) keyPair.getPublic());

        JWTVerifier verifier =
            generator.generateJWTVerifier(keyFile.toString());
        assertNotNull(verifier);

        Algorithm signing = Algorithm.RSA256(
            (RSAPublicKey) keyPair.getPublic(),
            (RSAPrivateKey) keyPair.getPrivate());
        String token = JWT.create()
            .withClaim("acct", "1234567890")
            .withExpiresAt(new Date(System.currentTimeMillis() + 60000))
            .sign(signing);

        DecodedJWT decoded = verifier.verify(token);
        assertEquals("1234567890", decoded.getClaim("acct").asString());
    }

    @Test
    @DisplayName("A verifier rejects a token signed by a different key")
    void generatedVerifierRejectsTokenFromDifferentKey(@TempDir Path dir)
            throws Exception {
        KeyPair trusted = rsaKeyPair();
        KeyPair attacker = rsaKeyPair();
        Path keyFile =
            writePublicKeyPem(dir, (RSAPublicKey) trusted.getPublic());

        JWTVerifier verifier =
            generator.generateJWTVerifier(keyFile.toString());

        Algorithm foreignSigning = Algorithm.RSA256(
            (RSAPublicKey) attacker.getPublic(),
            (RSAPrivateKey) attacker.getPrivate());
        String token = JWT.create()
            .withClaim("acct", "1234567890")
            .sign(foreignSigning);

        assertThrows(JWTVerificationException.class,
            () -> verifier.verify(token));
    }

    @Test
    @DisplayName("A missing key file causes a GenerateKeyException")
    void throwsWhenKeyFileMissing() {
        JWTVerifierGenerator.GenerateKeyException ex = assertThrows(
            JWTVerifierGenerator.GenerateKeyException.class,
            () -> generator.generateJWTVerifier("/nonexistent/path/key.pem"));
        assertNotNull(ex.getMessage());
    }
}
