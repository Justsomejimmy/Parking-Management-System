package lib.kiosk;

import lib.Garage;
import lib.GarageSignal;
import lib.status.ExitKioskStatus;
import sim_lib.Simulator;

import java.time.Instant;
import java.util.Queue;
import java.util.concurrent.ArrayBlockingQueue;
import java.math.BigDecimal;

public class ExitKiosk implements Runnable{
    private String exitKioskId;
    private ExitKioskStatus status;
    private Queue<ExitKiosk.ExitKioskSignal> buffer;
    private Garage garage;
    private Simulator simulator;
    private String lastRequesterId;
    private boolean running = true;

    public ExitKiosk(String inputExitKioskId, Garage garage) {
        this.exitKioskId = inputExitKioskId;
        this.status = ExitKioskStatus.ACTIVE;
        this.buffer = new ArrayBlockingQueue<ExitKiosk.ExitKioskSignal>(20);
        this.garage = garage;
    }

    public ExitKiosk(String inputExitKioskId, Garage garage, Simulator simulator) {
        this(inputExitKioskId, garage);
        this.simulator = simulator;
    }

    public void setSimulator(Simulator simulator) {
        this.simulator = simulator;
    }

    public String getExitKioskId() {
        return exitKioskId;
    }

    public ExitKioskStatus getStatus() {
        return this.status;
    }

    public void pushSignal(ExitKiosk.ExitKioskSignal signal) {
        this.buffer.offer(signal);
    }

    public int processSignal(ExitKiosk.ExitKioskSignal signal) {
        int status = -1;
        boolean success = false;
        if(this.status == ExitKioskStatus.EMERGENCY) {
            boolean first = true;
            switch(signal.getType()) {
                case BILL_REQUEST:
                    if(first) {
                        System.out.printf("    Exit Kiosk <%s>: Received Bill Request <%s> During Emergency, Allow Exit%n", this.exitKioskId, signal.ticketId);
                        first = false;
                    }
                    // Continue to OPEN_GATE logic below for both cases

                case TRANSACTION_CLOSED:
                    if(first) {
                        System.out.printf("    Exit Kiosk <%s>: Processing Transaction Closed <%s> During Emergency, Allow Exit%n", this.exitKioskId, signal.ticketId);
                        first = false;
                    }
                    // Continue to OPEN_GATE logic below for both cases

                case OPEN_GATE:
                    if(first) {
                        System.out.printf("    Exit Kiosk <%s>: Opening Gate During Emergency, Allow%n", this.getExitKioskId());
                        first = false;
                    }

                    System.out.printf("    Exit Kiosk <%s>: Opening Gate%n", this.getExitKioskId());
                    if(this.simulator != null) {
                        String carId = signal.getSourceId().replace("SIM-", "");
                        this.simulator.pushSignal(new Simulator.SimSignal(
                                carId,
                                Simulator.SimSignal.Type.GATE_OPENED,
                                ""
                        ));
                    }

                    break;

                case BILLED_RESPONSE:
                    if(first) {
                        System.out.printf("    Exit Kiosk <%s>: Received Billed Response <%s> During Emergency, Ignore%n", this.exitKioskId, signal.ticketId);
                        first = false;
                    }
                    return 400;

                case EMERGENCY_STOP:
                    if(!this.garage.getGarageId().equals(signal.sourceId)) {
                        return 403;
                    }
                    if(this.status != ExitKioskStatus.EMERGENCY) {
                        return 400;
                    }
                    this.status = ExitKioskStatus.ACTIVE;
                    return 200;

                default:
                    return 400;
            }
        }
        switch(signal.getType()) {
            case BILL_REQUEST:
                System.out.printf("    Exit Kiosk <%s>: Received Bill Request <%s>%n", this.exitKioskId, signal.ticketId);
                this.lastRequesterId = signal.getSourceId();
                String requestTicketId = signal.ticketId;
                GarageSignal requestBillSignal = new GarageSignal.ExitKioskSignal(
                        GarageSignal.SignalType.EXIT_KIOSK_REQUEST_BILL,
                        this.getExitKioskId(),
                        requestTicketId
                );
                success = this.garage.pushSignal(requestBillSignal);
                return success ? 200 : 500;

            case BILLED_RESPONSE:
                System.out.printf("    Exit Kiosk <%s>: Received Billed Response <%s> - Amount: $%s%n", this.exitKioskId, signal.ticketId, signal.getBilledAmount());
                if(!this.garage.getGarageId().equals(signal.sourceId)) {
                    return 403;
                }
                BigDecimal billedTotal = signal.getBilledAmount();
                if(this.simulator != null) {
                    String carId = this.lastRequesterId.replace("SIM-", "");
                    this.simulator.pushSignal(new Simulator.SimSignal(
                            carId,
                            Simulator.SimSignal.Type.BILL_DISPLAYED,
                            billedTotal.toString()
                    ));
                }
                success = true; // = ...
                return success ? 200 : 500;

            case TRANSACTION_CLOSED:
                System.out.printf("    Exit Kiosk <%s>: Processing Transaction Closed <%s>%n", this.exitKioskId, signal.ticketId);
                String ticketId = signal.ticketId;
                GarageSignal transactionClosedSignal = new GarageSignal.ExitKioskSignal(
                        GarageSignal.SignalType.EXIT_KIOSK_TRANSACTION_COMPLETE,
                        this.getExitKioskId(),
                        ticketId
                );
                success = this.garage.pushSignal(transactionClosedSignal);
                return success ? 200 : 500;

            case OPEN_GATE:
                if(!this.garage.getGarageId().equals(signal.sourceId)) {
                    return 403;
                }
                System.out.printf("    Exit Kiosk <%s>: Opening Gate%n", this.getExitKioskId());
                if(this.simulator != null && this.lastRequesterId != null) {
                    String carId = this.lastRequesterId.replace("SIM-", "");
                    this.simulator.pushSignal(new Simulator.SimSignal(
                            carId,
                            Simulator.SimSignal.Type.GATE_OPENED,
                            ""
                    ));
                    this.lastRequesterId = null;
                }
                return 200;

            case EMERGENCY_START:
                if(!this.garage.getGarageId().equals(signal.sourceId)) {
                    return 403;
                }
                if(this.status == ExitKioskStatus.EMERGENCY) {
                    return 400;
                }
                this.buffer.clear();
                this.status = ExitKioskStatus.EMERGENCY;
                this.lastRequesterId = null;
                return 200;

        }
        return -1;
    }

    public void processBuffer(int step) {
        for(int i = 0; i < step; i++) {
            ExitKioskSignal signal = this.buffer.poll();
            if(signal == null) {
                break;
            }
            this.processSignal(signal);
        }
    }

    public static class ExitKioskSignal {
        private String sourceId;
        private Instant timestamp;
        private ExitKiosk.ExitKioskSignal.SignalType type;
        private String ticketId;
        private BigDecimal billedTotal; // Optional billedTotal field

        /**
         * Constructor for basic signals (OPEN_GATE)
         */
        public ExitKioskSignal(String sourceId, ExitKiosk.ExitKioskSignal.SignalType type) {
            this(sourceId, type, null, null);
        }

        /**
         * Constructor for signals with ticket info (TRANSACTION_CLOSED)
         */
        public ExitKioskSignal(String sourceId, ExitKiosk.ExitKioskSignal.SignalType type, String ticketId) {
            this(sourceId, type, ticketId, null);
        }

        /**
         * Constructor for signals requiring ticket and billedTotal data (BILLED_RESPONSE)
         */
        public ExitKioskSignal(String sourceId, ExitKiosk.ExitKioskSignal.SignalType type, String ticket, BigDecimal billedTotal) {
            this.sourceId = sourceId;
            this.timestamp = Instant.now();
            this.type = type;
            this.ticketId = ticket;
            this.billedTotal = billedTotal;

            // Basic validation for supported types
            if (type == SignalType.BILLED_RESPONSE && (this.billedTotal == null || this.ticketId == null)) {
                throw new IllegalArgumentException("BILLED_RESPONSE missing billedTotal or ticketId.");
            }
            else if(
                    (type == SignalType.TRANSACTION_CLOSED || type == SignalType.BILL_REQUEST)
                            && this.ticketId == null
            ) {
                throw new IllegalArgumentException("TRANSACTION_CLOSED ticketId.");
            }
        }

        // Getters
        public String getSourceId() { return sourceId; }
        public ExitKiosk.ExitKioskSignal.SignalType getType() { return type; }
        public BigDecimal getBilledAmount() { return billedTotal; }

        public enum SignalType {
            BILL_REQUEST,
            BILLED_RESPONSE,
            TRANSACTION_CLOSED,
            OPEN_GATE,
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

