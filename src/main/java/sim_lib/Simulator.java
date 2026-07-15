package sim_lib;

import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import lib.*;
import lib.kiosk.*;
import lib.model.*;
import lib.status.*;
import lib.config.Configuration;

public class Simulator implements Runnable {
    private Garage garage;
    private volatile boolean running;
    private Random random = new Random();
    private Map<String, SimRecord> activeSimulation = new ConcurrentHashMap<>();
    private List<String> availableSensors = new ArrayList<>();
    private List<String> availableEntryKiosks = new ArrayList<>();
    private List<String> availableExitKiosks = new ArrayList<>();
    private Queue<String> entryQueue = new LinkedList<>();
    private Queue<SimSignal> buffer = new ArrayBlockingQueue<>(50);
    private SimRunMode runMode;

    public Simulator(Garage garage) {
        this.garage = garage;
        initializeAvailableSensors();
        initializeAvailableKiosks();
        this.runMode = SimRunMode.NORMAL;
        this.running = false;
    }

    private void initializeAvailableSensors() {
        availableSensors.clear();
        for (Section section : garage.getSections().values()) {
            for (Sensor sensor : section.getSensors().values()) {
                availableSensors.add(sensor.getFullId());
            }
        }
    }

    private void initializeAvailableKiosks() {
        availableEntryKiosks.clear();
        for (String kioskId : garage.getEntryKiosks().keySet()) {
            availableEntryKiosks.add(kioskId);
        }
        availableExitKiosks.clear();
        for (String kioskId : garage.getExitKiosks().keySet()) {
            availableExitKiosks.add(kioskId);
        }
    }

    public void pushSignal(SimSignal signal) {
        this.buffer.offer(signal);
    }

    public Map<String, SimRecord> getActiveSimulation() {
        return activeSimulation;
    }

    public List<String> getAvailableSensors() {
        return availableSensors;
    }

    public List<String> getAvailableEntryKiosks() {
        return availableEntryKiosks;
    }

    public List<String> getAvailableExitKiosks() {
        return availableExitKiosks;
    }

    public void start() { this.running = true; }

    public void stop() { this.running = false; }

    public static void main(String[] args) {
        Garage garage = Configuration.parse(args);
        if (garage == null) {
            System.err.println("Failed to load Garage configuration.");
            return;
        }

        Simulator simulator = new Simulator(garage);
        garage.setSimulator(simulator);

        // Start all garage components including the Simulator via initRun
        garage.threads = garage.initRun();
        Thread simulatorThread = new Thread(simulator, "Simulator-Thread");
        simulator.initializeAvailableKiosks();
        simulator.initializeAvailableSensors();
        for(EntryKiosk kiosk : garage.getEntryKiosks().values()) {
            kiosk.setSimulator(simulator);
        }
        for(ExitKiosk kiosk : garage.getExitKiosks().values()) {
            kiosk.setSimulator(simulator);
        }
        simulator.garage.setSimulator(simulator);

        // Start sim thread
        simulatorThread.start();

        System.out.println("[SYSTEM] Simulator and Garage components are running.");

        // Call the GarageGUI
        GarageGUI.setGarage(garage);
        GarageGUI.launch(GarageGUI.class, args);
    }

    @Override
    public void run() {
        // Sleep so the GUI has time to render
        try {
            Thread.sleep(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        while (running) {
            try {
                processBuffer(10);

                if (this.runMode != SimRunMode.EMERGENCY && random.nextDouble() < 0.2) {
                    String newCarId = generatePlate();
                    entryQueue.add(newCarId);
                    System.out.printf("[SIM] Car %s arrived.%n", newCarId);
                }

                if (!entryQueue.isEmpty()) {
                    handleEntryRequest(entryQueue.poll());
                }
                processActiveCars();

                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    public void processBuffer(int step) {
        for (int i = 0; i < step; i++) {
            SimSignal signal = buffer.poll();
            if (signal == null) break;

            // Handle global signals first
            if (signal.type == SimSignal.Type.EMERGENCY_START) {
//                System.out.printf("    [SIM-SIG] Emergency Start signal received. All cars will be stopped and emergency procedures initiated.%n");
                this.buffer.clear();
                this.runMode = SimRunMode.EMERGENCY;

                // Make all sensors and kiosks available in the Simulator when it enters an emergency state
                initializeAvailableSensors();
                initializeAvailableKiosks();
                continue;
            } else if (signal.type == SimSignal.Type.EMERGENCY_STOP) {
//                System.out.printf("    [SIM-SIG] Emergency Stop signal received. Workflow returning to normal.%n");
                this.runMode = SimRunMode.NORMAL;
                continue;
            }

            // Handle the response from the system for specific cars
            SimRecord record = activeSimulation.get(signal.carId);
            if (record == null) continue;

            switch (signal.type) {
                case TICKET_RECEIVED:
                    record.ticketId = signal.data;
                    record.status = SimStatus.HAS_TICKET;
//                    System.out.printf("    [SIM-SIG] Car %s received Ticket: %s%n", record.carId, record.ticketId);
                    // Kiosk is now free
                    availableEntryKiosks.add(record.kioskId);
                    record.kioskId = null;
                    break;

                case GARAGE_CLOSED:
                    record.status = SimStatus.DENIED_ENTRY;
//                    System.out.printf("    [SIM-SIG] Car %s unable to enter and is leaving%n", record.carId);
                    // Kiosk is now free
                    availableEntryKiosks.add(record.kioskId);
                    record.kioskId = null;
                    break;

                case BILL_DISPLAYED:
                    record.status = SimStatus.PAYING;
//                    System.out.printf("    [SIM-SIG] Car %s saw Bill and is paying%n", record.carId);
                    break;

                case GATE_OPENED:
                    record.status = SimStatus.EXITING;
//                    System.out.printf("    [SIM-SIG] Car %s saw Gate Open and is leaving.%n", record.carId);
                    // Kiosk is now free
                    availableExitKiosks.add(record.kioskId);
                    record.kioskId = null;
                    break;
            }
        }
    }

    public void handleEntryRequest(String carId) {
        if (availableEntryKiosks.isEmpty()) {
            System.out.printf("    [SIM-ACT] No entry kiosks available for Car %s. Waiting...%n", carId);
            activeSimulation.put(carId, new SimRecord(carId, SimStatus.WAITING_FOR_ENTRY_KIOSK));
            return;
        }

        String kioskId = availableEntryKiosks.remove(random.nextInt(availableEntryKiosks.size()));
        EntryKiosk kiosk = garage.getEntryKiosk(kioskId);
        kiosk.pushSignal(new EntryKiosk.EntryKioskSignal(
                "SIM-" + carId,
                EntryKiosk.EntryKioskSignal.SignalType.TICKET_REQUEST
        ));

        SimRecord record = new SimRecord(carId, SimStatus.WAITING_FOR_TICKET);
        record.kioskId = kioskId;
        activeSimulation.put(carId, record);
    }

    public void handleExitRequest(SimRecord record) {
        System.out.printf("    [SIM-ACT] Car %s is heading to the exit.%n", record.carId);
        Sensor sensor = this.garage.getSensor(record.sensorId);
        sensor.pushSignal(new Sensor.SensorSignal(
                "SIM-" + record.carId,
                Sensor.SensorSignal.SignalType.STALL_VACANT
        ));
        
        // Add sensor back to available pool
        availableSensors.add(record.sensorId);
        record.sensorId = null;

        if (availableExitKiosks.isEmpty()) {
            System.out.printf("    [SIM-ACT] No exit kiosks available for Car %s. Waiting...%n", record.carId);
            record.status = SimStatus.WAITING_FOR_EXIT_KIOSK;
            return;
        }

        String kioskId = availableExitKiosks.remove(random.nextInt(availableExitKiosks.size()));
        ExitKiosk kiosk = garage.getExitKiosk(kioskId);
        kiosk.pushSignal(new ExitKiosk.ExitKioskSignal(
                "SIM-" + record.carId,
                ExitKiosk.ExitKioskSignal.SignalType.BILL_REQUEST,
                record.ticketId
        ));

        record.status = SimStatus.WAITING_FOR_BILL;
        record.kioskId = kioskId;
    }

    public void handlePaymentRequest(SimRecord record) {
        ExitKiosk kiosk = garage.getExitKiosk(record.kioskId);
        kiosk.pushSignal(new ExitKiosk.ExitKioskSignal(
                "SIM-" + record.carId,
                ExitKiosk.ExitKioskSignal.SignalType.TRANSACTION_CLOSED,
                record.ticketId
        ));
        record.status = SimStatus.WAITING_TO_EXIT;
    }

    public void findSpotAndPark(SimRecord record) {
        if (availableSensors.isEmpty()) return;

        int index = random.nextInt(availableSensors.size());
        String sensorId = availableSensors.remove(index);
        Sensor sensor = garage.getSensor(sensorId);

        if (sensor != null) {
            sensor.pushSignal(new Sensor.SensorSignal(
                    "SIM-" + record.carId,
                    Sensor.SensorSignal.SignalType.STALL_OCCUPIED
            ));
            record.kioskId = null;
            record.sensorId = sensor.getFullId();
            record.status = SimStatus.PARKED;
        }
    }

    public void processActiveCars() {
        Iterator<Map.Entry<String, SimRecord>> it = activeSimulation.entrySet().iterator();
        while (it.hasNext()) {
            SimRecord record = it.next().getValue();
            if(this.runMode == SimRunMode.EMERGENCY) {
                switch (record.status) {
                    case WAITING_FOR_ENTRY_KIOSK:
                    case WAITING_FOR_TICKET:
                        record.status = SimStatus.DENIED_ENTRY;
                        break;

                    case HAS_TICKET:
                    case PARKED:
                    case WAITING_FOR_EXIT_KIOSK:
                    case WAITING_FOR_BILL:
                    case PAYING:
                    case WAITING_TO_EXIT:
                    case EXITING:
                        record.status = SimStatus.EXITING;
                        break;
                }
            }

            switch (record.status) {
                case WAITING_FOR_ENTRY_KIOSK:
                    if (!availableEntryKiosks.isEmpty()) {
                        String kioskId = availableEntryKiosks.remove(random.nextInt(availableEntryKiosks.size()));
                        EntryKiosk kiosk = garage.getEntryKiosk(kioskId);
                        kiosk.pushSignal(new EntryKiosk.EntryKioskSignal(
                                "SIM-" + record.carId,
                                EntryKiosk.EntryKioskSignal.SignalType.TICKET_REQUEST
                        ));
                        record.status = SimStatus.WAITING_FOR_TICKET;
                        record.kioskId = kioskId;
                        System.out.printf("    [SIM-ACT] Car %s found an available entry kiosk: %s.%n", record.carId, kioskId);
                    }
                    break;

                case WAITING_FOR_TICKET:
                    System.out.printf("    [SIM-ACT] Car %s waiting for ticket.%n", record.carId);
                    // Nothing to do but wait for a ticket
                    break;
                    
                case HAS_TICKET:
                    System.out.printf("    [SIM-ACT] Car %s has ticket, looking for parking.%n", record.carId);
                    findSpotAndPark(record);
                    break;

                case PARKED:
                    System.out.printf("    [SIM-ACT] Car %s is parked.%n", record.carId);
                    if(this.running) {
                        if (random.nextDouble() < 0.05) handleExitRequest(record);
                    } else {
                        handleExitRequest(record);
                    }
                    break;

                case WAITING_FOR_EXIT_KIOSK:
                    if (!availableExitKiosks.isEmpty()) {
                        String kioskId = availableExitKiosks.remove(random.nextInt(availableExitKiosks.size()));
                        ExitKiosk kiosk = garage.getExitKiosk(kioskId);
                        kiosk.pushSignal(new ExitKiosk.ExitKioskSignal(
                                "SIM-" + record.carId,
                                ExitKiosk.ExitKioskSignal.SignalType.BILL_REQUEST,
                                record.ticketId
                        ));
                        record.status = SimStatus.WAITING_FOR_BILL;
                        record.kioskId = kioskId;
                        System.out.printf("    [SIM-ACT] Car %s found an available exit kiosk: %s.%n", record.carId, kioskId);
                    }
                    break;

                case WAITING_FOR_BILL:
                    System.out.printf("    [SIM-ACT] Car %s waiting for a bill.%n", record.carId);
                    // Nothing to do but wait for the bill
                    break;

                case PAYING:
                    System.out.printf("    [SIM-ACT] Car %s is paying their bill.%n", record.carId);
                    handlePaymentRequest(record);
                    break;

                case WAITING_TO_EXIT:
                    System.out.printf("    [SIM-ACT] Car %s is waiting for the exit gate to open.%n", record.carId);
                    // Nothing to do but wait for the gate to open
                    break;

                case EXITING:
                case DENIED_ENTRY:
                    System.out.printf("    [SIM-ACT] Car %s is leaving.%n", record.carId);
                    it.remove();
                    break;
            }
        }
    }

    private String generatePlate() {
        return UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    // --- Signal and Helper Classes ---
    public static class SimSignal {
        public enum Type { TICKET_RECEIVED, GARAGE_CLOSED, BILL_DISPLAYED, GATE_OPENED, STALL_VACANT, STALL_OCCUPIED, EMERGENCY_START, EMERGENCY_STOP }
        public String carId;
        public Type type;
        public String data; // Can hold ticketId, amount, etc.

        public SimSignal(String carId, Type type, String data) {
            this.carId = carId;
            this.type = type;
            this.data = data;
        }
    }

    public enum SimStatus { WAITING_FOR_ENTRY_KIOSK, WAITING_FOR_TICKET, HAS_TICKET, PARKED, WAITING_FOR_EXIT_KIOSK, WAITING_FOR_BILL, PAYING, WAITING_TO_EXIT, EXITING, DENIED_ENTRY }

    public class SimRecord {
        public String carId;
        public SimStatus status;
        public String sensorId;
        public String ticketId;
        public String kioskId;
        public SimRecord(String carId, SimStatus status) { this.carId = carId; this.status = status; }
    }

    public enum SimRunMode {
        NORMAL, EMERGENCY
    }
}