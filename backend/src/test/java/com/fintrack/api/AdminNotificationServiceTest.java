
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
import org.junit.jupiter.api.Test;

class AdminNotificationServiceTest {
    private final AdminNotificationRepository repository = mock(AdminNotificationRepository.class);
    private final AdminNotificationService service = new AdminNotificationService(repository);

    private final UUID senderId = UUID.randomUUID();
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
        when(repository.createNotification(senderId, "Thông báo", "Nội dung", "ALL", 2))
            .thenReturn(response);
        when(repository.insertRecipients(response, recipients)).thenReturn(2);

        var result = service.sendNotification(senderId,
            new AdminNotificationRequest("Thông báo", "Nội dung", "ALL", List.of()));

        assertThat(result.recipientCount()).isEqualTo(2);
        assertThat(result.status()).isEqualTo("SENT");

        var order = inOrder(repository);
        order.verify(repository).findRecipientIds("ALL", List.of());
        order.verify(repository).lockRecipients(recipients);
        order.verify(repository).createNotification(senderId, "Thông báo", "Nội dung", "ALL", 2);
        order.verify(repository).insertRecipients(response, recipients);
    }

    @Test
    void sendsNotificationToSpecificUser() {
        var recipients = List.of(userId1);
        var response = mockResponse("SPECIFIC", 1);

        when(repository.findRecipientIds("SPECIFIC", recipients)).thenReturn(recipients);
        when(repository.createNotification(senderId, "Thông báo", "Nội dung", "SPECIFIC", 1))
            .thenReturn(response);
        when(repository.insertRecipients(response, recipients)).thenReturn(1);

        var result = service.sendNotification(senderId,
            new AdminNotificationRequest("Thông báo", "Nội dung", "SPECIFIC", recipients));

        assertThat(result.recipientCount()).isEqualTo(1);
        assertThat(result.targetType()).isEqualTo("SPECIFIC");
        verify(repository).insertRecipients(response, recipients);
    }

    @Test
    void rejectsEmptyTitle() {
        assertThatThrownBy(() -> service.sendNotification(senderId,
            new AdminNotificationRequest("", "Nội dung", "ALL", List.of())))
            .isInstanceOf(AppException.class)
            .hasMessage("Title must contain 1 to 300 characters");

        verifyNoInteractions(repository);
    }

    @Test
    void rejectsEmptyBody() {
        assertThatThrownBy(() -> service.sendNotification(senderId,
            new AdminNotificationRequest("Thông báo", "", "ALL", List.of())))
            .isInstanceOf(AppException.class)
            .hasMessage("Body must contain 1 to 500 characters");

        verifyNoInteractions(repository);
    }

    @Test
    void rejectsBodyLongerThan500Characters() {
        assertThatThrownBy(() -> service.sendNotification(senderId,
            new AdminNotificationRequest("Thông báo", "a".repeat(501), "ALL", List.of())))
            .isInstanceOf(AppException.class)
            .hasMessage("Body must contain 1 to 500 characters");

        verifyNoInteractions(repository);
    }

    @Test
    void rejectsSpecificWithoutRecipients() {
        assertThatThrownBy(() -> service.sendNotification(senderId,
            new AdminNotificationRequest("Thông báo", "Nội dung", "SPECIFIC", List.of())))
            .isInstanceOf(AppException.class)
            .hasMessage("Please select at least one recipient");

        verifyNoInteractions(repository);
    }

    @Test
    void rejectsAllWithRecipientIds() {
        assertThatThrownBy(() -> service.sendNotification(senderId,
            new AdminNotificationRequest("Thông báo", "Nội dung", "ALL", List.of(userId1))))
            .isInstanceOf(AppException.class)
            .hasMessage("Recipient IDs must be empty for ALL");

        verifyNoInteractions(repository);
    }

    @Test
    void rejectsNotificationWithoutEligibleRecipients() {
        var recipients = List.of(userId1);
        when(repository.findRecipientIds("SPECIFIC", recipients)).thenReturn(List.of());

        assertThatThrownBy(() -> service.sendNotification(senderId,
            new AdminNotificationRequest("Thông báo", "Nội dung", "SPECIFIC", recipients)))
            .isInstanceOf(AppException.class)
            .hasMessage("No eligible recipients found");

        verify(repository).findRecipientIds("SPECIFIC", recipients);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void rejectsNotificationWithPartiallyInvalidRecipients() {
        var recipients = List.of(userId1, userId2);
        when(repository.findRecipientIds("SPECIFIC", recipients)).thenReturn(List.of(userId1));

        assertThatThrownBy(() -> service.sendNotification(senderId,
            new AdminNotificationRequest("Thông báo", "Nội dung", "SPECIFIC", recipients)))
            .isInstanceOf(AppException.class)
            .hasMessage("One or more recipients are invalid or inactive");

        verify(repository).findRecipientIds("SPECIFIC", recipients);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void removesDuplicateRecipientIds() {
        var recipients = List.of(userId1);
        var response = mockResponse("SPECIFIC", 1);

        when(repository.findRecipientIds("SPECIFIC", recipients)).thenReturn(recipients);
        when(repository.createNotification(senderId, "Thông báo", "Nội dung", "SPECIFIC", 1))
            .thenReturn(response);
        when(repository.insertRecipients(response, recipients)).thenReturn(1);

        var result = service.sendNotification(senderId,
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
        when(repository.createNotification(senderId, "Thông báo", "Nội dung", "ALL", 2))
            .thenReturn(response);
        when(repository.insertRecipients(response, recipients)).thenReturn(1);

        assertThatThrownBy(() -> service.sendNotification(senderId,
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
}
