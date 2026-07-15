package lib;

import java.time.Instant;

/**
 * GarageSignal class used by the Simulator to send information to the Garage.
 * Stored in a Queue<GarageSignal> for asynchronous processing.
 */
public abstract class GarageSignal {
    private final String sourceId;
    private final Instant timestamp;
    private final SignalType type;

    protected GarageSignal(SignalType type, String sourceId) {
        this.type = type;
        this.sourceId = sourceId;
        this.timestamp = Instant.now();
    }

    public SignalType getType() {
        return type;
    }

    public String getSourceId() {
        return sourceId;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public enum SignalType {
        SENSOR_OCCUPIED,
        SENSOR_VACANT,
        SENSOR_CHECK_IN,
        ENTRY_KIOSK_REQUEST_TICKET,
        EXIT_KIOSK_REQUEST_BILL,
        EXIT_KIOSK_TRANSACTION_COMPLETE,
        ENTER_EMERGENCY_MODE,
        EXIT_EMERGENCY_MODE
    }

    /**
     * GarageSignal sent by a Sensor.
     */
    public static class SensorSignal extends GarageSignal {
        public SensorSignal(SignalType type, String sensorId) {
            super(type, sensorId);
            if (type != SignalType.SENSOR_OCCUPIED &&
                    type != SignalType.SENSOR_VACANT &&
                    type != SignalType.SENSOR_CHECK_IN) {
                throw new IllegalArgumentException("Invalid SignalType for SensorSignal");
            }
        }
    }

    /**
     * GarageSignal sent by an EntryKiosk.
     */
    public static class EntryKioskSignal extends GarageSignal {
        public EntryKioskSignal(SignalType type, String kioskId) {
            super(type, kioskId);
            if (type != SignalType.ENTRY_KIOSK_REQUEST_TICKET) {
                throw new IllegalArgumentException("Invalid SignalType for EntryKioskSignal");
            }
        }
    }

    /**
     * GarageSignal sent by an ExitKiosk, optionally carrying a ticket identifier.
     */
    public static class ExitKioskSignal extends GarageSignal {
        private final String ticketId;

        public ExitKioskSignal(SignalType type, String kioskId, String ticketId) {
            super(type, kioskId);
            this.ticketId = ticketId;
            if (type != SignalType.EXIT_KIOSK_REQUEST_BILL &&
                    type != SignalType.EXIT_KIOSK_TRANSACTION_COMPLETE) {
                throw new IllegalArgumentException("Invalid SignalType for ExitKioskSignal");
            }
        }

        public String getTicketId() {
            return ticketId;
        }
    }

    public static class EmergencySignal extends GarageSignal {
        public EmergencySignal(SignalType type, String sourceId) {
            super(type, sourceId);
        }
    }
}

