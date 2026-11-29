package de.tum.cit.aet.usermanagement.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.webauthn.api.Bytes;
import org.springframework.security.web.webauthn.api.CredentialRecord;
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.management.PublicKeyCredentialUserEntityRepository;
import org.springframework.security.web.webauthn.management.UserCredentialRepository;

@ExtendWith(MockitoExtension.class)
class WebAuthnPasskeyResourceTest {

    @Mock
    private UserCredentialRepository userCredentialRepository;

    @Mock
    private PublicKeyCredentialUserEntityRepository userEntityRepository;

    @Test
    void shouldReturnNotFoundAndKeepCredentialWhenCredentialOwnedByAnotherUser() {
        WebAuthnPasskeyResource resource = new WebAuthnPasskeyResource(userCredentialRepository, userEntityRepository);
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "none").subject("00000000-0000-0000-0000-000000000001").build();
        Bytes userHandle = new Bytes("user-handle".getBytes());
        Bytes credentialId = new Bytes(new byte[] { 9 });
        CredentialRecord otherUsersCredential = mock(CredentialRecord.class);
        when(otherUsersCredential.getUserEntityUserId()).thenReturn(new Bytes("someone-else".getBytes()));
        when(userEntityRepository.findByUsername(jwt.getSubject())).thenReturn(
            ImmutablePublicKeyCredentialUserEntity.builder().id(userHandle).name("applicant").displayName("Applicant").build()
        );
        when(userCredentialRepository.findByCredentialId(credentialId)).thenReturn(otherUsersCredential);

        ResponseEntity<Void> response = resource.removePasskey(jwt, credentialId.toBase64UrlString());

        assertThat(response.getStatusCode().value()).isEqualTo(404);
        verify(userCredentialRepository, never()).delete(any());
    }
}
