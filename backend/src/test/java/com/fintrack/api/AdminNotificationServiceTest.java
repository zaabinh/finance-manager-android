
package com.fintrack.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.fintrack.api.dto.request.admin.AdminNotificationRequest;
import com.fintrack.api.dto.response.admin.AdminNotificationResponse;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.repository.admin.AdminNotificationRepository;
import com.fintrack.api.service.admin.AdminNotificationService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.Optional;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Test;

class AdminNotificationServiceTest {
    private final AdminNotificationRepository repository = mock(AdminNotificationRepository.class);
    private final AdminNotificationService service = new AdminNotificationService(repository);

    private final UUID senderId = UUID.randomUUID();
    private final UUID idempotencyKey = UUID.randomUUID();
    private final UUID userId1 = UUID.randomUUID();
    private final UUID userId2 = UUID.randomUUID();
    private final UUID notificationId = UUID.randomUUID();

    private AdminNotificationResponse mockResponse(String targetType, int count) {
        return new AdminNotificationResponse(notificationId, senderId,
            "Thông báo", "Nội dung", targetType, count, Instant.now(), "SENT");
    }

    @Test
    void sendsNotificationToAllEligibleUsers() {
        var recipients = List.of(userId1, userId2);
        var response = mockResponse("ALL", 2);

        when(repository.findRecipientIds("ALL", List.of())).thenReturn(recipients);
        when(repository.createNotification(
    eq(senderId), eq("Thông báo"), eq("Nội dung"),
    eq("ALL"), eq(2), eq(idempotencyKey), anyString()))
            .thenReturn(response);
        when(repository.insertRecipients(response, recipients)).thenReturn(2);

        var result = service.sendNotification(senderId, idempotencyKey,
            new AdminNotificationRequest("Thông báo", "Nội dung", "ALL", List.of()));

        assertThat(result.recipientCount()).isEqualTo(2);
        assertThat(result.status()).isEqualTo("SENT");

        var order = inOrder(repository);
        order.verify(repository).lockIdempotencyKey(senderId, idempotencyKey);
        order.verify(repository).findByIdempotencyKey(senderId, idempotencyKey);
        order.verify(repository).findRecipientIds("ALL", List.of());
        order.verify(repository).lockRecipients(recipients);
        order.verify(repository).createNotification(
    eq(senderId), eq("Thông báo"), eq("Nội dung"),
    eq("ALL"), eq(2), eq(idempotencyKey), anyString());
        order.verify(repository).insertRecipients(response, recipients);
    }

    @Test
    void sendsNotificationToSpecificUser() {
        var recipients = List.of(userId1);
        var response = mockResponse("SPECIFIC", 1);

        when(repository.findRecipientIds("SPECIFIC", recipients)).thenReturn(recipients);
        when(repository.createNotification(
    eq(senderId), eq("Thông báo"), eq("Nội dung"),
    eq("SPECIFIC"), eq(1), eq(idempotencyKey), anyString()))
            .thenReturn(response);
        when(repository.insertRecipients(response, recipients)).thenReturn(1);

        var result = service.sendNotification(senderId, idempotencyKey,
            new AdminNotificationRequest("Thông báo", "Nội dung", "SPECIFIC", recipients));

        assertThat(result.recipientCount()).isEqualTo(1);
        assertThat(result.targetType()).isEqualTo("SPECIFIC");
        verify(repository).insertRecipients(response, recipients);
    }

    @Test
    void rejectsEmptyTitle() {
        assertThatThrownBy(() -> service.sendNotification(senderId, idempotencyKey,
            new AdminNotificationRequest("", "Nội dung", "ALL", List.of())))
            .isInstanceOf(AppException.class)
            .hasMessage("Title must contain 1 to 300 characters");

        verifyNoInteractions(repository);
    }

    @Test
    void rejectsEmptyBody() {
        assertThatThrownBy(() -> service.sendNotification(senderId, idempotencyKey,
            new AdminNotificationRequest("Thông báo", "", "ALL", List.of())))
            .isInstanceOf(AppException.class)
            .hasMessage("Body must contain 1 to 500 characters");

        verifyNoInteractions(repository);
    }

    @Test
    void rejectsBodyLongerThan500Characters() {
        assertThatThrownBy(() -> service.sendNotification(senderId, idempotencyKey,
            new AdminNotificationRequest("Thông báo", "a".repeat(501), "ALL", List.of())))
            .isInstanceOf(AppException.class)
            .hasMessage("Body must contain 1 to 500 characters");

        verifyNoInteractions(repository);
    }

    @Test
    void rejectsSpecificWithoutRecipients() {
        assertThatThrownBy(() -> service.sendNotification(senderId, idempotencyKey,
            new AdminNotificationRequest("Thông báo", "Nội dung", "SPECIFIC", List.of())))
            .isInstanceOf(AppException.class)
            .hasMessage("Please select at least one recipient");

        verifyNoInteractions(repository);
    }

    @Test
    void rejectsAllWithRecipientIds() {
        assertThatThrownBy(() -> service.sendNotification(senderId, idempotencyKey,
            new AdminNotificationRequest("Thông báo", "Nội dung", "ALL", List.of(userId1))))
            .isInstanceOf(AppException.class)
            .hasMessage("Recipient IDs must be empty for ALL");

        verifyNoInteractions(repository);
    }

    @Test
    void rejectsNotificationWithoutEligibleRecipients() {
        var recipients = List.of(userId1);
        when(repository.findRecipientIds("SPECIFIC", recipients)).thenReturn(List.of());

        assertThatThrownBy(() -> service.sendNotification(senderId, idempotencyKey,
            new AdminNotificationRequest("Thông báo", "Nội dung", "SPECIFIC", recipients)))
            .isInstanceOf(AppException.class)
            .hasMessage("No eligible recipients found");

        verify(repository).findRecipientIds("SPECIFIC", recipients);
        verify(repository).lockIdempotencyKey(senderId, idempotencyKey);
        verify(repository).findByIdempotencyKey(senderId, idempotencyKey);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void rejectsNotificationWithPartiallyInvalidRecipients() {
        var recipients = List.of(userId1, userId2).stream().sorted().toList();
        when(repository.findRecipientIds("SPECIFIC", recipients)).thenReturn(List.of(userId1));

        assertThatThrownBy(() -> service.sendNotification(senderId, idempotencyKey,
            new AdminNotificationRequest("Thông báo", "Nội dung", "SPECIFIC", recipients)))
            .isInstanceOf(AppException.class)
            .hasMessage("One or more recipients are invalid or inactive");

        verify(repository).findRecipientIds("SPECIFIC", recipients);
        verify(repository).lockIdempotencyKey(senderId, idempotencyKey);
        verify(repository).findByIdempotencyKey(senderId, idempotencyKey);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void removesDuplicateRecipientIds() {
        var recipients = List.of(userId1);
        var response = mockResponse("SPECIFIC", 1);

        when(repository.findRecipientIds("SPECIFIC", recipients)).thenReturn(recipients);
        when(repository.createNotification(
    eq(senderId), eq("Thông báo"), eq("Nội dung"),
    eq("SPECIFIC"), eq(1), eq(idempotencyKey), anyString()))
            .thenReturn(response);
        when(repository.insertRecipients(response, recipients)).thenReturn(1);

        var result = service.sendNotification(senderId, idempotencyKey,
            new AdminNotificationRequest("Thông báo", "Nội dung", "SPECIFIC", List.of(userId1, userId1)));

        assertThat(result.recipientCount()).isEqualTo(1);
        verify(repository).findRecipientIds("SPECIFIC", recipients);
        verify(repository).insertRecipients(response, recipients);
    }

    @Test
    void rejectsNotificationWhenRecipientStatusChanges() {
        var recipients = List.of(userId1, userId2);
        var response = mockResponse("ALL", 2);

        when(repository.findRecipientIds("ALL", List.of())).thenReturn(recipients);
        when(repository.createNotification(
    eq(senderId), eq("Thông báo"), eq("Nội dung"),
    eq("ALL"), eq(2), eq(idempotencyKey), anyString()))
            .thenReturn(response);
        when(repository.insertRecipients(response, recipients)).thenReturn(1);

        assertThatThrownBy(() -> service.sendNotification(senderId, idempotencyKey,
            new AdminNotificationRequest("Thông báo", "Nội dung", "ALL", List.of())))
            .isInstanceOf(AppException.class)
            .hasMessage("Recipient status changed. Please try again");
    }

    @Test
    void deletesNotificationHistory() {
        when(repository.deleteNotification(notificationId)).thenReturn(true);

        service.deleteNotification(notificationId);

        verify(repository).deleteNotification(notificationId);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void rejectsDeletingNonexistentNotification() {
        when(repository.deleteNotification(notificationId)).thenReturn(false);

        assertThatThrownBy(() -> service.deleteNotification(notificationId))
            .isInstanceOf(AppException.class)
            .hasMessage("Notification not found");
    }

    @Test
void rejectsMissingIdempotencyKey() {
    var request = new AdminNotificationRequest(
        "Thông báo", "Nội dung", "ALL", List.of());

    assertThatThrownBy(() ->
        service.sendNotification(senderId, null, request))
        .isInstanceOf(AppException.class)
        .hasMessage("Idempotency-Key is required");

    verifyNoInteractions(repository);
}

@Test
void returnsExistingNotificationForSameRequest() {
    var recipients = List.of(userId1);
    var response = mockResponse("ALL", 1);
    var request = new AdminNotificationRequest(
        "Thông báo", "Nội dung", "ALL", List.of());

    when(repository.findRecipientIds("ALL", List.of()))
        .thenReturn(recipients);

    when(repository.createNotification(
        eq(senderId), eq("Thông báo"), eq("Nội dung"),
        eq("ALL"), eq(1), eq(idempotencyKey), anyString()))
        .thenReturn(response);

    when(repository.insertRecipients(response, recipients))
        .thenReturn(1);

    var first = service.sendNotification(
        senderId, idempotencyKey, request);

    var hashCaptor = ArgumentCaptor.forClass(String.class);

    verify(repository).createNotification(
        eq(senderId), eq("Thông báo"), eq("Nội dung"),
        eq("ALL"), eq(1), eq(idempotencyKey),
        hashCaptor.capture());

    when(repository.findByIdempotencyKey(senderId, idempotencyKey))
        .thenReturn(Optional.of(
            new AdminNotificationRepository.IdempotentNotification(
                hashCaptor.getValue(), response)));

    var retry = service.sendNotification(
        senderId, idempotencyKey, request);

    assertThat(retry).isEqualTo(first);
    assertThat(retry.id()).isEqualTo(first.id());
    assertThat(hashCaptor.getValue()).matches("[0-9a-f]{64}");

    verify(repository, times(2))
        .lockIdempotencyKey(senderId, idempotencyKey);

    verify(repository, times(1))
        .findRecipientIds("ALL", List.of());

    verify(repository, times(1)).createNotification(
        eq(senderId), anyString(), anyString(),
        eq("ALL"), eq(1), eq(idempotencyKey), anyString());

    verify(repository, times(1))
        .insertRecipients(response, recipients);
}

@Test
void rejectsSameKeyWithDifferentRequest() {
    var recipients = List.of(userId1);
    var response = mockResponse("ALL", 1);

    var original = new AdminNotificationRequest(
        "Thông báo", "Nội dung", "ALL", List.of());

    when(repository.findRecipientIds("ALL", List.of()))
        .thenReturn(recipients);

    when(repository.createNotification(
        eq(senderId), eq("Thông báo"), eq("Nội dung"),
        eq("ALL"), eq(1), eq(idempotencyKey), anyString()))
        .thenReturn(response);

    when(repository.insertRecipients(response, recipients))
        .thenReturn(1);

    service.sendNotification(
        senderId, idempotencyKey, original);

    var hashCaptor = ArgumentCaptor.forClass(String.class);

    verify(repository).createNotification(
        eq(senderId), eq("Thông báo"), eq("Nội dung"),
        eq("ALL"), eq(1), eq(idempotencyKey),
        hashCaptor.capture());

    when(repository.findByIdempotencyKey(senderId, idempotencyKey))
        .thenReturn(Optional.of(
            new AdminNotificationRepository.IdempotentNotification(
                hashCaptor.getValue(), response)));

    var changed = new AdminNotificationRequest(
        "Thông báo mới", "Nội dung", "ALL", List.of());

    assertThatThrownBy(() ->
        service.sendNotification(senderId, idempotencyKey, changed))
        .isInstanceOf(AppException.class)
        .hasMessage(
            "Idempotency-Key was already used with a different request");

    verify(repository, times(1))
        .findRecipientIds("ALL", List.of());

    verify(repository, times(1))
        .insertRecipients(response, recipients);
}

@Test
void recipientOrderDoesNotChangeRequestHash() {
    var recipients = List.of(userId1, userId2)
        .stream().sorted().toList();

    var response = mockResponse("SPECIFIC", 2);

    when(repository.findRecipientIds("SPECIFIC", recipients))
        .thenReturn(recipients);

    when(repository.createNotification(
        eq(senderId), eq("Thông báo"), eq("Nội dung"),
        eq("SPECIFIC"), eq(2), eq(idempotencyKey), anyString()))
        .thenReturn(response);

    when(repository.insertRecipients(response, recipients))
        .thenReturn(2);

    var original = new AdminNotificationRequest(
        "Thông báo", "Nội dung", "SPECIFIC",
        List.of(userId1, userId2));

    var first = service.sendNotification(
        senderId, idempotencyKey, original);

    var hashCaptor = ArgumentCaptor.forClass(String.class);

    verify(repository).createNotification(
        eq(senderId), eq("Thông báo"), eq("Nội dung"),
        eq("SPECIFIC"), eq(2), eq(idempotencyKey),
        hashCaptor.capture());

    when(repository.findByIdempotencyKey(senderId, idempotencyKey))
        .thenReturn(Optional.of(
            new AdminNotificationRepository.IdempotentNotification(
                hashCaptor.getValue(), response)));

    var reordered = new AdminNotificationRequest(
        " Thông báo ", " Nội dung ", "specific",
        List.of(userId2, userId1, userId1));

    var retry = service.sendNotification(
        senderId, idempotencyKey, reordered);

    assertThat(retry).isEqualTo(first);

    verify(repository, times(1))
        .findRecipientIds("SPECIFIC", recipients);

    verify(repository, times(1))
        .insertRecipients(response, recipients);
}

@Test
void differentKeysAllowSeparateNotifications() {
    var secondKey = UUID.randomUUID();
    var recipients = List.of(userId1);

    var firstResponse = mockResponse("ALL", 1);

    var secondResponse = new AdminNotificationResponse(
        UUID.randomUUID(), senderId,
        "Thông báo", "Nội dung",
        "ALL", 1, Instant.now(), "SENT");

    var request = new AdminNotificationRequest(
        "Thông báo", "Nội dung", "ALL", List.of());

    when(repository.findRecipientIds("ALL", List.of()))
        .thenReturn(recipients);

    when(repository.createNotification(
        eq(senderId), eq("Thông báo"), eq("Nội dung"),
        eq("ALL"), eq(1), eq(idempotencyKey), anyString()))
        .thenReturn(firstResponse);

    when(repository.createNotification(
        eq(senderId), eq("Thông báo"), eq("Nội dung"),
        eq("ALL"), eq(1), eq(secondKey), anyString()))
        .thenReturn(secondResponse);

    when(repository.insertRecipients(firstResponse, recipients))
        .thenReturn(1);

    when(repository.insertRecipients(secondResponse, recipients))
        .thenReturn(1);

    var first = service.sendNotification(
        senderId, idempotencyKey, request);

    var second = service.sendNotification(
        senderId, secondKey, request);

    assertThat(first.id()).isNotEqualTo(second.id());

    verify(repository).insertRecipients(firstResponse, recipients);
    verify(repository).insertRecipients(secondResponse, recipients);
}
}
