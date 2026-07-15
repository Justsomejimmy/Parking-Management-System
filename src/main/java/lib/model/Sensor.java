package lib.model;

import lib.Garage;
import lib.GarageSignal;
import lib.status.SensorStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.Observable;
import java.util.Queue;
import java.util.concurrent.ArrayBlockingQueue;

public class Sensor extends Observable implements Runnable{
    private final String sensorId;              // An identifier for this sensor
    private final String sectionId;
    private final boolean handicapped;          // True if the stall is a handicap stall
    private SensorStatus status;                // Used to track the status of the stall this sensor monitors
    private Instant lastUpdate;                 // Saves the time of last update to this sensor
    private Instant occupiedSince;
    private Queue<SensorSignal> buffer;
    private Garage garage;
    private boolean running = true;
    private int checkInCounter = 0;
    private final int CHECK_IN_INTERVAL = 40; // Check in every 40 iterations (approx 4 seconds or 1/hr with time scaling)

    public Sensor(String inputSensorId, String inputSectionId, boolean isHandicapped, Garage garage) {
        this.sensorId = inputSensorId;
        this.sectionId = inputSectionId;
        this.status = SensorStatus.VACANT;
        this.handicapped = isHandicapped;
        this.lastUpdate = Instant.now();
        this.buffer = new ArrayBlockingQueue<SensorSignal>(20);
        this.garage = garage;
    }

    public Sensor(String inputSensorId, String inputSectionId, boolean isHandicapped, SensorStatus sensorStatus, Garage garage) {
        this(inputSensorId, inputSectionId, isHandicapped, garage);
        this.status = sensorStatus;
    }

    public String getSensorId() {
        return this.sensorId;
    }

    public SensorStatus getStatus() {
        return this.status;
    }

    public Instant getLastUpdate() {
        return this.lastUpdate;
    }

    public boolean isHandicapped() { 
        return this.handicapped; 
    }

    public Instant checkLastUpdate() {
        return lastUpdate;
    }

    public String getFullId() {
        return "%s||%s".formatted(this.sectionId, this.sensorId);
    }
    
    public void setSensorStatus(SensorStatus updateStatus) {
        this.status = updateStatus;
        this.lastUpdate = Instant.now();
        if(this.status == SensorStatus.OCCUPIED) {
            this.occupiedSince = Instant.now();
        } else {
            this.occupiedSince = null;
        }
        setChanged();
        notifyObservers();
    }

    public void pushSignal(SensorSignal signal) {
        this.buffer.offer(signal);
    }

    public int processSignal(SensorSignal signal) {
        if(this.status == SensorStatus.EMERGENCY) {
            switch(signal.getType()) {
                case EMERGENCY_STOP:
                    if(!this.garage.getGarageId().equals(signal.sourceId)) {
                        return 403;
                    }
                    if(this.status != SensorStatus.EMERGENCY) {
                        return 400;
                    }
                    this.setSensorStatus(SensorStatus.VACANT);
                    return 200;

                default:
                    System.out.printf("    Sensor <%s>: Signal <%s> Received During Emergency, Ignore%n", this.getFullId(), signal.getType());
                    return 403;
            }
        }
        switch(signal.getType()) {
            case STALL_OCCUPIED:
                System.out.printf("    Sensor <%s>: Stall Occupied%n", this.getFullId());
                return this.garage.pushSignal(new GarageSignal.SensorSignal(GarageSignal.SignalType.SENSOR_OCCUPIED, this.getFullId())) ? 200 : 500;

            case STALL_VACANT:
                System.out.printf("    Sensor <%s>: Stall Vacant%n", this.getFullId());
                return this.garage.pushSignal(new GarageSignal.SensorSignal(GarageSignal.SignalType.SENSOR_VACANT, this.getFullId())) ? 200 : 500;

            case OVERSTAY_ALERT:
                System.out.printf("    Sensor <%s>: Overstay Alert Received%n", this.getFullId());
                this.setSensorStatus(SensorStatus.OVERSTAY);
                return 200;

            case EMERGENCY_START:
                if(!this.garage.getGarageId().equals(signal.sourceId)) {
                    return 403;
                }
                if(this.status == SensorStatus.EMERGENCY) {
                    return 400;
                }
                this.buffer.clear();
                this.setSensorStatus(SensorStatus.EMERGENCY);
                return 200;

            default:
                return 400;
        }
    }

    public int processBuffer(int step) {
        int count = 0;
        for(int i = 0; i < step; i++) {
            SensorSignal signal = this.buffer.poll();
            if(signal == null) {
                break;
            }
            count++;
            this.processSignal(signal);
        }
        return count;
    }

    public static class SensorSignal {
        private String sourceId;
        private Instant timestamp;
        private SignalType type;

        public SensorSignal(String sourceId, SignalType type) {
            this.sourceId = sourceId;
            this.timestamp = Instant.now();
            this.type = type;
        }

        public String getSourceId() { return sourceId; }
        public SignalType getType() { return type; }
        public Instant getTimestamp() { return timestamp; }

        public enum SignalType {
            STALL_OCCUPIED,
            STALL_VACANT,
            OVERSTAY_ALERT,
            EMERGENCY_START,
            EMERGENCY_STOP
        }
    }
    public boolean check (long timestamp) {
        if(this.status != SensorStatus.OCCUPIED) {
            return false;
        }
        boolean result = Duration.between(Instant.now(), this.occupiedSince).multipliedBy(timestamp).toHours() > 1;
        if (result) {
            this.garage.log("{\"action\": \"sensor_overstay\", \"id\": \"" + sensorId + "\", \"timestamp\": \"" +this.getLastUpdate()+ "\" }", "log/sensor.json");
            this.pushSignal(new SensorSignal(this.garage.getGarageId(), SensorSignal.SignalType.OVERSTAY_ALERT));
        }
        return result;
    }
    public boolean check () {
        return check(1);
    }

    public void stop() {
        this.running = false;
    }

    @Override
    public void run() {
        while (running) {
            // Process buffer every tick and periodically check in if no other activity happened
            if (processBuffer(10) == 0) {
                checkInCounter++;
                if (checkInCounter >= CHECK_IN_INTERVAL) {
                    this.garage.pushSignal(new GarageSignal.SensorSignal(GarageSignal.SignalType.SENSOR_CHECK_IN, this.getFullId()));
                    checkInCounter = 0;
                }
            } else {
                // If we processed something (like occupied/vacant), reset the check-in timer
                checkInCounter = 0;
            }

            try {
                Thread.sleep(200); 
            } catch (InterruptedException e) {
                break; // stop thread if interrupted
            }
        }
    }
}