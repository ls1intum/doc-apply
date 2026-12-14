package de.tum.cit.aet.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;

class OAuth2LoginSecurityConfigurationTest {

    private static final String TEAM_ID = "TEAM123456";
    private static final String KEY_ID = "ABC123DEFG";
    private static final String CLIENT_ID = "de.tum.docapply";

    private static OAuth2LoginSecurityConfiguration configuration(String privateKeyPem) {
        return new OAuth2LoginSecurityConfiguration("http://localhost:4200", TEAM_ID, KEY_ID, CLIENT_ID, privateKeyPem);
    }

    private static KeyPair generateKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }

    private static String toPrivateKeyPem(KeyPair keyPair) {
        String base64 = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(keyPair.getPrivate().getEncoded());
        return "-----BEGIN PRIVATE KEY-----\n" + base64 + "\n-----END PRIVATE KEY-----";
    }

    @Test
    void shouldSignTheClientSecretWithTheClaimsAppleRequiresWhenThePrivateKeyIsValid() throws Exception {
        KeyPair keyPair = generateKeyPair();
        OAuth2LoginSecurityConfiguration configuration = configuration(toPrivateKeyPem(keyPair));

        SignedJWT actual = SignedJWT.parse(configuration.appleClientSecret(configuration.applePrivateKey()));

        assertThat(actual.verify(new ECDSAVerifier((ECPublicKey) keyPair.getPublic()))).isTrue();
        assertThat(actual.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.ES256);
        assertThat(actual.getHeader().getKeyID()).isEqualTo(KEY_ID);
        JWTClaimsSet claims = actual.getJWTClaimsSet();
        assertThat(claims.getIssuer()).isEqualTo(TEAM_ID);
        assertThat(claims.getSubject()).isEqualTo(CLIENT_ID);
        assertThat(claims.getAudience()).isEqualTo(List.of("https://appleid.apple.com"));
        assertThat(claims.getExpirationTime()).isAfter(claims.getIssueTime());
    }

    @Test
    void shouldAcceptAPrivateKeyWithEscapedLineBreaksWhenItComesFromAnEnvironmentVariable() throws Exception {
        KeyPair keyPair = generateKeyPair();

        ECPrivateKey actual = configuration(toPrivateKeyPem(keyPair).replace("\n", "\\n")).applePrivateKey();

        assertThat(actual.getEncoded()).isEqualTo(keyPair.getPrivate().getEncoded());
    }

    @Test
    void shouldThrowWhenThePrivateKeyIsInvalid() {
        assertThatThrownBy(() -> configuration("not a key").applePrivateKey())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("aet.apple.private-key");
    }
}
