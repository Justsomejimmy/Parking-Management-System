package lib.model;

import lib.status.TicketStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Duration;
import java.math.BigDecimal;

public class Ticket {
    private String ticketId;
    private Instant startTimestamp;
    private Instant endTimestamp;
    private TicketStatus status;
    private String closedBy;
    private BigDecimal billedTotal;
    private static int ticketCounter = 1;

    public Ticket(String entryKioskId) {
        this.ticketId = String.format("%s-%s %s", entryKioskId, Integer.toString(ticketCounter), LocalDate.now());
        this.startTimestamp = Instant.now();
        this.status = TicketStatus.OPEN;
        ticketCounter++;
    }

    public String getTicketId() {
        return this.ticketId;
    }

    public Instant getStartTimestamp() {
        return this.startTimestamp;
    }

    public Instant getEndTimestamp() {
        return this.endTimestamp;
    }

    public TicketStatus getStatus() {
        return this.status;
    }

    public String getClosedBy() {
        return this.closedBy;
    }

    public BigDecimal getBilledTotal() {
        return this.billedTotal;
    }

    public void setBilledTotal(BigDecimal inputTotal) {
        this.billedTotal = inputTotal;
    }

    public void closeTicket(String exitKioskId) {
        this.endTimestamp = Instant.now();
        this.closedBy = exitKioskId;
        this.status = TicketStatus.CLOSED;
    }

    public void voidTicket() {
        this.endTimestamp = Instant.now();
        this.status = TicketStatus.VOID;
    }

    /**
     * Returns the duration of this ticket between either its start and end times
     * or its start time and the current time if the ticket is still open (endTimestamp = null)
     * @param timeScale A multiplicative factor to scale the time delta for the demo
     *                  ex:
     * @return The duration scaled by the timeScale
     */
    public long getDuration(long timeScale) {
        Instant endTime;
        if(timeScale < 1) {
            timeScale = 1;
        }

        if(this.endTimestamp == null) {
            endTime = Instant.now();
        } else {
            endTime = this.endTimestamp;
        }
        return Duration.between(this.startTimestamp, endTime).multipliedBy(timeScale).toMinutes();
    }

    public long getDuration() {
        return getDuration(1);
    }

    public int getHalfHours(long timeScale) {
        return (int)(this.getDuration(timeScale) + 29) / 30;
    }

    public int getHalfHours() {
        return this.getHalfHours(1);
    }
}
