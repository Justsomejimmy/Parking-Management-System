package lib.kiosk;

import lib.Garage;
import lib.GarageSignal;
import lib.model.Ticket;
import lib.status.EntryKioskStatus;
import sim_lib.Simulator;

import java.time.Instant;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ArrayBlockingQueue;

public class EntryKiosk implements Runnable{
    private String entryKioskId;
    private EntryKioskStatus status;
    private Queue<EntryKioskSignal> buffer;
    private Garage garage;
    private Simulator simulator;
    private String lastRequesterId;
    private boolean running = true;

    public EntryKiosk(String inputEntryKioskId, Garage garage) {
        this.entryKioskId = inputEntryKioskId;
        this.status = EntryKioskStatus.ACTIVE;
        this.buffer = new ArrayBlockingQueue<EntryKioskSignal>(20);
        this.garage = garage;
    }

    public EntryKiosk(String inputEntryKioskId, Garage garage, Simulator simulator) {
        this(inputEntryKioskId, garage);
        this.simulator = simulator;
    }

    public void setSimulator(Simulator simulator) {
        this.simulator = simulator;
    }

    public String getEntryKioskId() {
        return this.entryKioskId;
    }

    public EntryKioskStatus getStatus() {
        return this.status;
    }

    public boolean pushSignal(EntryKioskSignal signal) {
        return this.buffer.offer(signal);
    }

    public int processSignal(EntryKioskSignal signal) {
        int status = -1;
        if(this.status == EntryKioskStatus.INACTIVE) {
            return -1;
        }
        if(this.status == EntryKioskStatus.EMERGENCY) {
            switch(signal.getType()) {
                case TICKET_REQUEST:
                    System.out.printf("    Entry Kiosk <%s>: Received Ticket Request From <%s> During Emergency, Deny%n", this.entryKioskId, signal.getSourceId());
                    if(this.simulator != null) {
                        String carId = signal.getSourceId().replace("SIM-", "");
                        this.simulator.pushSignal(new Simulator.SimSignal(
                                carId,
                                Simulator.SimSignal.Type.GARAGE_CLOSED,
                                signal.getTicket() != null ? signal.getTicket().getTicketId() : ""
                        ));
                    }
                    return 403;

                case TICKET_RESPONSE:
                    System.out.printf("    Entry Kiosk <%s>: Received Buffered Ticket During Emergency, Ignore%n", this.entryKioskId);
                    return 400;

                case EMERGENCY_STOP:
                    if(!this.garage.getGarageId().equals(signal.sourceId)) {
                        return 403;
                    }
                    this.status = EntryKioskStatus.ACTIVE;
                    return 200;

                default:
                    return 400;
            }
        }

        switch(signal.getType()) {
            case TICKET_REQUEST:
                // Capture who requested (SIM-<carId>) so we can notify the Simulator after the Garage responds
                this.lastRequesterId = signal.getSourceId();
                System.out.printf("    Entry Kiosk <%s>: Processing Ticket Request from Source <%s>%n", this.entryKioskId, this.lastRequesterId);
                GarageSignal outputSignal = new GarageSignal.EntryKioskSignal(
                    GarageSignal.SignalType.ENTRY_KIOSK_REQUEST_TICKET,
                    this.entryKioskId
                );
                boolean success = this.garage.pushSignal(outputSignal);
                return success ? 200 : 500;

            case TICKET_RESPONSE:
                System.out.printf("    Entry Kiosk <%s>: Received Ticket Response <%s>%n", this.entryKioskId, signal.getTicket().getTicketId());
                if(!this.garage.getGarageId().equals(signal.sourceId)) {
                    return 403;
                }
                Ticket ticket = signal.getTicket();
                if(ticket == null) {
                    return 400;
                }
                if(this.simulator != null && this.lastRequesterId != null) {
                    String carId = this.lastRequesterId.replace("SIM-", "");
                    System.out.printf("EntryKiosk Passing Ticket <%s> to Sim for Car %s.%n", signal.getTicket().getTicketId(), carId);
                    this.simulator.pushSignal(new Simulator.SimSignal(
                            carId,
                            Simulator.SimSignal.Type.TICKET_RECEIVED,
                            signal.getTicket().getTicketId()
                    ));
                    this.lastRequesterId = null;
                }
                return 200;

            case GARAGE_CLOSED:
                if(!this.garage.getGarageId().equals(signal.sourceId)) {
                    return 403;
                }
                System.out.printf("    Entry Kiosk <%s>: Garage Closed%n", this.getEntryKioskId());
                if(this.simulator != null && this.lastRequesterId != null) {
                    String carId = this.lastRequesterId.replace("SIM-", "");
                    this.simulator.pushSignal(new Simulator.SimSignal(
                            carId,
                            Simulator.SimSignal.Type.GARAGE_CLOSED,
                            signal.getTicket() != null ? signal.getTicket().getTicketId() : ""
                    ));
                    this.lastRequesterId = null;
                }
                return 200;

            case EMERGENCY_START:
                if(!this.garage.getGarageId().equals(signal.sourceId)) {
                    return 403;
                }
                if(this.status == EntryKioskStatus.EMERGENCY) {
                    return 400;
                }
                this.buffer.clear();
                this.status = EntryKioskStatus.EMERGENCY;
                this.lastRequesterId = null;
                return 200;
        }
        return -1;
    }

    public void processBuffer(int step) {
        for(int i = 0; i < step; i++) {
            EntryKioskSignal signal = this.buffer.poll();
            if(signal == null) {
                break;
            }
            this.processSignal(signal);
        }
    }

    public static class EntryKioskSignal {
        private String sourceId;
        private Instant timestamp;
        private SignalType type;
        private Ticket ticket; // Optional ticket field

        /**
         * Constructor for basic signals (TICKET_REQUEST, GARAGE_CLOSED, etc.)
         */
        public EntryKioskSignal(String sourceId, SignalType type) {
            this(sourceId, type, null);
        }

        /**
         * Constructor for signals requiring ticket data (TICKET_RESPONSE)
         */
        public EntryKioskSignal(String sourceId, SignalType type, Ticket ticket) {
            this.sourceId = sourceId;
            this.timestamp = Instant.now();
            this.type = type;
            this.ticket = ticket;

            // Basic validation for supported types
            if (type == SignalType.TICKET_RESPONSE && ticket == null) {
                throw new IllegalArgumentException("TICKET_RESPONSE must contain a Ticket object.");
            }
        }

        // Getters
        public String getSourceId() { return sourceId; }
        public SignalType getType() { return type; }
        public Ticket getTicket() { return ticket; }

        public enum SignalType {
            TICKET_REQUEST,
            TICKET_RESPONSE,
            GARAGE_CLOSED,
            GARAGE_OPEN,
            EMERGENCY_START,
            EMERGENCY_STOP
        }
    }

    public void stop() {
        this.running = false;
    }

    @Override
    public void run() {
        while (running) {
            // Looped lines
            processBuffer(10);

            try {
                Thread.sleep(200); // 1 second
            } catch (InterruptedException e) {
                break; // stop thread if interrupted
            }
        }
    }
}

