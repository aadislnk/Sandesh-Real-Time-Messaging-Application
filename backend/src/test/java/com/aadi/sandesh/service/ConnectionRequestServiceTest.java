package com.aadi.sandesh.service;

import com.aadi.sandesh.domain.ConnectionRequest;
import com.aadi.sandesh.domain.UserAccount;
import com.aadi.sandesh.domain.enums.ConnectionStatus;
import com.aadi.sandesh.domain.enums.RelationshipStatus;
import com.aadi.sandesh.exception.ConflictException;
import com.aadi.sandesh.exception.ForbiddenException;
import com.aadi.sandesh.repository.ConnectionRequestRepository;
import com.aadi.sandesh.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConnectionRequestServiceTest {
    private final UUID firstId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private final UUID secondId = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Mock
    private ConnectionRequestRepository connectionRepository;
    @Mock
    private UserAccountRepository userRepository;

    private ConnectionRequestService service;
    private UserAccount firstUser;
    private UserAccount secondUser;

    @BeforeEach
    void setUp() {
        service = new ConnectionRequestService(connectionRepository, userRepository);
        firstUser = new UserAccount("First", "first_user", "first@example.com", "hash");
        secondUser = new UserAccount("Second", "second_user", "second@example.com", "hash");
        setId(firstUser, firstId);
        setId(secondUser, secondId);
        lenient().when(userRepository.findByIdForUpdate(firstId)).thenReturn(Optional.of(firstUser));
        lenient().when(userRepository.findByIdForUpdate(secondId)).thenReturn(Optional.of(secondUser));
    }

    @Test
    void sendCreatesOnePendingRequest() {
        when(connectionRepository.findPairForUpdate(firstId, secondId)).thenReturn(Optional.empty());

        var result = service.send(firstId, secondId);

        var saved = ArgumentCaptor.forClass(ConnectionRequest.class);
        verify(connectionRepository).save(saved.capture());
        assertEquals(ConnectionStatus.PENDING, saved.getValue().getStatus());
        assertEquals(firstId, saved.getValue().getRequestedBy());
        assertEquals(RelationshipStatus.OUTGOING_PENDING, result.status());
    }

    @Test
    void oppositePendingRequestConnectsBothUsers() {
        var pending = new ConnectionRequest(firstId, secondId, firstId);
        when(connectionRepository.findPairForUpdate(firstId, secondId)).thenReturn(Optional.of(pending));

        var result = service.send(secondId, firstId);

        assertEquals(ConnectionStatus.CONNECTED, pending.getStatus());
        assertEquals(RelationshipStatus.CONNECTED, result.status());
    }

    @Test
    void duplicatePendingRequestIsRejected() {
        var pending = new ConnectionRequest(firstId, secondId, firstId);
        when(connectionRepository.findPairForUpdate(firstId, secondId)).thenReturn(Optional.of(pending));

        assertThrows(ConflictException.class, () -> service.send(firstId, secondId));
    }

    @Test
    void selfRequestIsRejectedBeforeDatabaseAccess() {
        assertThrows(ConflictException.class, () -> service.send(firstId, firstId));
    }

    @Test
    void onlyRecipientCanAcceptRequest() {
        var pending = new ConnectionRequest(firstId, secondId, firstId);
        when(connectionRepository.findPairById(pending.getId())).thenReturn(Optional.of(pairProjection()));
        when(connectionRepository.findPairForUpdate(firstId, secondId)).thenReturn(Optional.of(pending));

        assertThrows(ForbiddenException.class, () -> service.accept(firstId, pending.getId()));
    }

    @Test
    void recipientCanAcceptAndRepeatedAcceptanceIsRejected() {
        var pending = new ConnectionRequest(firstId, secondId, firstId);
        when(connectionRepository.findPairById(pending.getId())).thenReturn(Optional.of(pairProjection()));
        when(connectionRepository.findPairForUpdate(firstId, secondId)).thenReturn(Optional.of(pending));

        var result = service.accept(secondId, pending.getId());

        assertEquals(ConnectionStatus.CONNECTED, pending.getStatus());
        assertEquals(RelationshipStatus.CONNECTED, result.status());
        assertThrows(ConflictException.class, () -> service.accept(secondId, pending.getId()));
    }

    private static void setId(UserAccount user, UUID id) {
        try {
            var field = UserAccount.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(user, id);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }

    private ConnectionRequestRepository.RequestPair pairProjection() {
        return new ConnectionRequestRepository.RequestPair() {
            @Override
            public UUID getUserLow() {
                return firstId;
            }

            @Override
            public UUID getUserHigh() {
                return secondId;
            }
        };
    }
}
