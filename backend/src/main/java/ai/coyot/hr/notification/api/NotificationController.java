package ai.coyot.hr.notification.api;

import ai.coyot.hr.notification.NotificationException;
import ai.coyot.hr.notification.Notifications;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A person's own notifications and choices; a company admin's wording. Permissions are checked in the service. */
@RestController
@RequestMapping("/api/v1/notifications")
class NotificationController {

    record PreferenceRequest(boolean email, boolean inApp) {
    }

    record WordingRequest(@NotBlank @jakarta.validation.constraints.Size(max = 200) String subject,
            @NotBlank @jakarta.validation.constraints.Size(max = 4000) String body) {
    }

    @Schema(name = "UnreadCount")
    record Unread(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) long count) {
    }

    private final Notifications notifications;

    NotificationController(Notifications notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    Notifications.Page mine(@RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return notifications.mine(unreadOnly, page, size);
    }

    @GetMapping("/unread-count")
    Unread unread() {
        return new Unread(notifications.unreadCount());
    }

    @PostMapping("/{id}/read")
    ResponseEntity<Void> read(@PathVariable UUID id) {
        return notifications.markRead(id) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void readAll() {
        notifications.markAllRead();
    }

    @GetMapping("/preferences")
    List<Notifications.Preference> preferences() {
        return notifications.preferences();
    }

    @PutMapping("/preferences/{type}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setPreference(@PathVariable String type, @RequestBody PreferenceRequest body) {
        notifications.setPreference(type, body.email(), body.inApp());
    }

    @GetMapping("/wording")
    List<Notifications.Wording> wording() {
        return notifications.wordings();
    }

    @PutMapping("/wording/{type}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveWording(@PathVariable String type, @Valid @RequestBody WordingRequest body) {
        notifications.saveWording(type, body.subject(), body.body());
    }

    @DeleteMapping("/wording/{type}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resetWording(@PathVariable String type) {
        notifications.resetWording(type);
    }

    @ExceptionHandler
    ProblemDetail handle(NotificationException error) {
        var problem = ProblemDetail.forStatus(
                error.code().equals("type.unknown") ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        return problem;
    }
}
