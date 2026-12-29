package ai.coyot.hr.attendance.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

/** One line of the history of a request for extra work. Who and when are {@code createdBy} and {@code createdAt}; lines never change. */
@Entity
@Table(name = "extra_work_events")
public class ExtraWorkEvent extends TimeRecord {

    public enum Action { ASKED, CHANGED, ACCEPTED, DECLINED, NO_ANSWER, CANCELLED, CONFIRMED, REJECTED }

    private UUID extraWorkId;
    @Enumerated(EnumType.STRING)
    private Action action;
    private String details;
    private String note;

    protected ExtraWorkEvent() {
    }

    public ExtraWorkEvent(UUID extraWorkId, Action action, String details, String note) {
        this.extraWorkId = extraWorkId;
        this.action = action;
        this.details = details;
        this.note = note;
    }

    public UUID getExtraWorkId() { return extraWorkId; }
    public Action getAction() { return action; }
    public String getDetails() { return details; }
    public String getNote() { return note; }
}
