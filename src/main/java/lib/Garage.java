package lib;

import lib.kiosk.EntryKiosk;
import lib.kiosk.ExitKiosk;
import lib.model.Section;
import lib.model.Sensor;
import lib.model.Ticket;
import lib.status.GarageStatus;
import lib.status.SensorStatus;
import lib.status.TicketStatus;
import lib.config.Configuration;
import org.json.JSONException;
import org.json.JSONObject;
import sim_lib.Simulator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;


public class Garage extends Observable implements Runnable, Observer {
    public final int OVERSTAY_TIME = 10;
    private final String garageId;
    private LinkedHashMap<String, Section> sections;
    private HashMap<String, EntryKiosk> entryKiosks;
    private HashMap<String, ExitKiosk> exitKiosks;
    private final int totalSensors;
    private int availableSensors;
    private Queue<GarageSignal> buffer;
    private LinkedHashMap<String, Ticket> activeTickets;
    private boolean running = true;
    private GarageStatus runMode;
    private Simulator simulator;
    public ArrayList<Thread> threads;


    /**
     * Creates a new Garage with empty Hashmaps for Sections, Entry Kiosks, and Exit Kiosks,
     * @param inputGarageId The id of the new Garage
     */
    public Garage(String inputGarageId, int totalSensors) {
        this.garageId = inputGarageId;
        this.sections = new LinkedHashMap<>();
        this.entryKiosks = new HashMap<String, EntryKiosk>();
        this.exitKiosks = new HashMap<String, ExitKiosk>();
        this.totalSensors = totalSensors;
        this.availableSensors = 0;
        this.buffer = new ArrayBlockingQueue<GarageSignal>(Math.max(50, totalSensors * 2));
        this.activeTickets = new LinkedHashMap<String, Ticket>();
        this.runMode = GarageStatus.OPEN;
    }

    public String getGarageId() {
        return this.garageId;
    }

    public HashMap<String, Section> getSections() {
        return this.sections;
    }

    public HashMap<String, EntryKiosk> getEntryKiosks() {
        return this.entryKiosks;
    }

    public HashMap<String, ExitKiosk> getExitKiosks() {
        return this.exitKiosks;
    }

    public int getTotalSensors() {
        return this.totalSensors;
    }

    public int getAvailableSensors() {
        return this.availableSensors;
    }

    public GarageStatus getRunMode() {
        return this.runMode;
    }

    public Simulator getSimulator() {
        return this.simulator;
    }

    public void setSimulator(Simulator simulator) {
        this.simulator = simulator;
    }

    public LinkedHashMap<String, Ticket> getActiveTickets() { return this.activeTickets; }

    /**
     * Adds a Section to the Hashmap of Sections and then returns the Section created
     * @param sectionId The ID of the new Section
     * @param sensors An array of Sensors that belong to that Section
     * @return The Section created
     */
    public Section addSection(String sectionId, String[] sensors) {
        Section output = new Section(sectionId, sensors, this);
        this.sections.put(sectionId, output);
        this.availableSensors += output.getAvailableSensors();
        return output;
    }

    /**
     * Adds a new Entry Kiosk to the system and places it in the Hashmap
     * @param entryKioskId The ID of the new Entry Kiosk
     * @return The Entry Kiosk created
     */
    public EntryKiosk addEntryKiosk(String entryKioskId) {
        EntryKiosk output = new EntryKiosk(entryKioskId, this);
        this.entryKiosks.put(entryKioskId, output);
        return output;
    }

    /**
     * Adds a new Exit Kiosk to the system and places it in the Hashmap
     * @param exitKioskId The ID of the new Exit Kiosk
     * @return The Exit Kiosk created
     */
    public ExitKiosk addExitKiosk(String exitKioskId) {
        ExitKiosk output = new ExitKiosk(exitKioskId, this);
        this.exitKiosks.put(exitKioskId, output);
        return output;
    }

    /**
     * Finds the Section within the structure by passing either the sectionId or full sensorId
     * @param sectionId The individual section ID or the full sensor ID (sectionId || sensorId)
     * @return The Sensor with a matching id, null if none exist
     */
    public Section getSection(String sectionId) {
        String[] parts = sectionId.split("\\|\\|");

        Section section = sections.get(parts[0]);
        if (section == null) {
            return null;
        }

        return section;
    }

    /**
     * Finds the Sensor within the structure by passing the Section id and the Sensor id
     * separated by "||"
     * @param sensorID The Section and Sensor id separated by "||"
     * @return The Sensor with a matching id, null if none exist
     */
    public Sensor getSensor(String sensorID) {
        String[] parts = sensorID.split("\\|\\|");
        if (parts.length != 2) {
            return null;
        }

        Section section = sections.get(parts[0]);
        if (section == null) {
            return null;
        }

        return section.getSensorById(parts[1]);
    }

    /**
     * Finds the EntryKiosk with the corresponding ID
     */
    public EntryKiosk getEntryKiosk(String entryKioskId) {
        return this.entryKiosks.get(entryKioskId);
    }

    /**
     * Finds the ExitKiosk with the corresponding ID
     */
    public ExitKiosk getExitKiosk(String exitKioskId) {
        return this.exitKiosks.get(exitKioskId);
    }

    public boolean pushSignal(GarageSignal signal) {
        return this.buffer.offer(signal);
    }

    /**
     * Adds a new Section to the Hashmap
     * @param section The Section added to the Hashmap
     */
    public void addSection(Section section) {
        this.sections.put(section.getSectionId(), section);
    }

    /**
     * Changes the internal record of available Sensors
     * @param availableSensors The new numbers of available Sensors
     */
    public void setAvailableSensors(int availableSensors) {
        this.availableSensors = availableSensors;
    }

    public LinkedHashMap<String, Ticket> getTickets() {
        return this.activeTickets;
    }

    /**
     *
     */
    public Ticket getTicket(String ticketId) {
        return this.activeTickets.get(ticketId);
    }

    /**
     * Appends a JSON string to a target log file.
     * Each call adds a new line to the file, allowing for easy reconstruction of state.
     *
     * @param data The JSON string to log
     * @param targetFilePath The path to the file where data should be appended
     */
    public boolean log(String data, String targetFilePath) {
        try {
            java.nio.file.Path path = java.nio.file.Paths.get(targetFilePath);

            // Ensure the parent directories exist (e.g., the "log" folder)
            if (path.getParent() != null) {
                java.nio.file.Files.createDirectories(path.getParent());
            }

            String entry = data + System.lineSeparator();

            java.nio.file.Files.write(
                    path,
                    entry.getBytes(),
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND
            );
            String logStr;
            try{
                JSONObject json = new JSONObject(data);
                switch(json.getString("action")) {
                    case "sensor_update":
                        logStr = "Sensor Update: " + json.getString("id") + " is now " + json.getString("status");
                        break;

                    case "ticket_issued":
                        logStr = "Ticket Issued: " + json.getString("kiosk") + " issued ticket " + json.getString("ticket");
                        break;

                    case "ticket_closed":
                        logStr = "Ticket Closed: " + json.getString("kiosk") + " closed ticket and billed " + json.optString("billed_total", "unknown amount");
                        break;

                    case "ticket_transaction_complete":
                        logStr = "Ticket Transaction Complete: " + json.getString("ticket") + " billed " + json.getString("billed_total");
                        break;

                    case "emergency_mode":
                        logStr = "Emergency Mode Activated";
                        break;

                    case "emergency_mode_off":
                        logStr = "Emergency Mode Deactivated";
                        break;

                    case "ticket_voided":
                        logStr = "Ticket Voided: " + json.getString("ticket");
                        break;

                    case "sensor_checkin":
                        logStr = "Sensor Check-in: " + json.getString("id");
                        break;

                    case "sensor_overstay":
                        logStr = "Sensor Detecting Overstay: " + json.getString("id");
                        break;

                    default:
                        logStr = data;
                }
            } catch (JSONException e) {
                logStr = data;
            }
            System.out.println("[LOG SUCCESS] " + logStr);
            return true;
        } catch (java.io.IOException e) {
            System.err.println("[LOG ERROR] Could not write to " + targetFilePath + ": " + e.getMessage());
            return false;
        }
    }

    /**
     * Fetches and updates the given sensor to the given status
     *
     * @param sensorId The identifier of the sensor in question: "{sectionId}||{sensorId}"
     * @param status The status to set the sensor to
     */
    private int handleSensorUpdate(String sensorId, SensorStatus status) {
        Sensor sensor = getSensor(sensorId);
        if (sensor == null) {
            System.out.printf("        Error sensor with sensor id %s not found %n", sensorId);
            return 404;
        }

        SensorStatus cur_sensor_status = sensor.getStatus();
        sensor.setSensorStatus(status);
        Section section = getSection(sensorId);

        if (status == SensorStatus.VACANT && status != cur_sensor_status) {
            this.availableSensors++;
            section.incrementAvailableSensors();
        }
        else if(status == SensorStatus.OCCUPIED && status != cur_sensor_status){
            this.availableSensors--;
            section.decrementAvailableSensors();
        }

        setChanged();
        notifyObservers();
        log("{\"action\": \"sensor_update\", \"id\": \"" + sensorId + "\", \"status\": \"" + status + "\", \"timestamp\": \"" +sensor.getLastUpdate()+ "\" }", "log/sensor.json");
        return 200;
    }

    /**
     * This function will be calling log in most cases
     * Depending on the signal can call addTicket, closeTicket, calculateBill, getSensor etc.
     */
    public int processSignal(GarageSignal signal) {
        if(this.runMode == GarageStatus.EMERGENCY) {
            System.out.printf("    Garage <%s>: Processing Signal from %s during Emergency%n", this.garageId, signal.getSourceId());
            switch(signal.getType()) {
                case SENSOR_OCCUPIED:
                case SENSOR_VACANT:
                case SENSOR_CHECK_IN:
                    Sensor sensor = getSensor(signal.getSourceId());
                    if (sensor != null) {
                        // Just update the lastUpdate timestamp for the sensor
                        sensor.setSensorStatus(sensor.getStatus());
                    }
                    return 200;

                case EXIT_KIOSK_TRANSACTION_COMPLETE:
                    // Allow to fall through to normal handling
                    break;

                case EXIT_EMERGENCY_MODE:
                    this.runMode = GarageStatus.OPEN;
                    log("{\"action\": \"emergency_mode_off\", \"timestamp\": \"" +signal.getTimestamp()+ "\"}", "log/status.json");
                    // Signal all sensors and kiosks of emergency end
                    for(Section section : this.sections.values()) {
                        for (Map.Entry<String, Sensor> sensorEntry : section.getSensors().entrySet()) {
                            sensorEntry.getValue().pushSignal(new Sensor.SensorSignal(this.garageId, Sensor.SensorSignal.SignalType.EMERGENCY_STOP));
                        }
                    }
                    for(EntryKiosk kiosk : this.entryKiosks.values()) {
                        kiosk.pushSignal(new EntryKiosk.EntryKioskSignal(this.garageId, EntryKiosk.EntryKioskSignal.SignalType.EMERGENCY_STOP));
                    }
                    for(ExitKiosk kiosk : this.exitKiosks.values()) {
                        kiosk.pushSignal(new ExitKiosk.ExitKioskSignal(this.garageId, ExitKiosk.ExitKioskSignal.SignalType.EMERGENCY_STOP));
                    }

                    // If simulator is set notify it as well
                    if(this.simulator != null) {
                        this.simulator.pushSignal(new Simulator.SimSignal(this.garageId, Simulator.SimSignal.Type.EMERGENCY_STOP, null));
                    }
                    System.out.printf("    Garage <%s>: Emergency Mode Deactivated%n", this.garageId);
                    this.availableSensors = this.totalSensors;
                    return 200;

                case ENTER_EMERGENCY_MODE:
                    return 200;

                default:
                    System.out.printf("    Garage <%s>: Ignoring Signal from %s during Emergency%n", this.garageId, signal.getSourceId());
                    return 403;
            }
        }

        System.out.printf("    Garage <%s>: Processing Signal from %s%n", this.garageId, signal.getSourceId());
        switch(signal.getType()) {
            case SENSOR_OCCUPIED:
                System.out.printf("    Garage <%s>: Sensor <%s> Occupied%n", this.garageId, signal.getSourceId());
                return handleSensorUpdate(signal.getSourceId(), SensorStatus.OCCUPIED);

            case SENSOR_VACANT:
                System.out.printf("    Garage <%s>: Sensor <%s> Vacant%n", this.garageId, signal.getSourceId());
                return handleSensorUpdate(signal.getSourceId(), SensorStatus.VACANT);

            case SENSOR_CHECK_IN:
                System.out.printf("    Garage <%s>: Sensor <%s> Check-in%n", this.garageId, signal.getSourceId());
                // Just update the lastUpdate timestamp for the sensor
                Sensor sensor = getSensor(signal.getSourceId());
                if (sensor != null) {
                    sensor.setSensorStatus(sensor.getStatus());
//                    log("{\"action\": \"sensor_checkin\", \"id\": \"" + sensor.getSensorId() + "\", \"status\": \"" + sensor.getStatus() + "\", \"timestamp\": \"" +sensor.getLastUpdate()+ "\" }", "log/sensor.json");
                }
                return 200;

            case ENTRY_KIOSK_REQUEST_TICKET:
                System.out.printf("    Garage <%s>: Entry Kiosk <%s> Requested Ticket%n", this.garageId, signal.getSourceId());
                EntryKiosk entryKiosk = this.getEntryKiosk(signal.getSourceId());
                if(this.availableSensors == 0 || this.activeTickets.size() >= this.totalSensors) {
                    System.out.printf("    Garage <%s>: No Available Stalls, Inform %s%n", this.garageId, signal.getSourceId());
                    entryKiosk.pushSignal(new EntryKiosk.EntryKioskSignal(this.garageId, EntryKiosk.EntryKioskSignal.SignalType.GARAGE_CLOSED));
                    break;
                }
                Ticket newTicket = addTicket(signal.getSourceId());
                this.activeTickets.put(newTicket.getTicketId(), newTicket);
                log("{\"action\": \"ticket_issued\", \"kiosk\": \"" + signal.getSourceId() + "\", \"ticket\": \"" +newTicket.getTicketId()+ "\", \"issued_timestamp\": \"" +newTicket.getStartTimestamp()+ "\"}", "log/ticket.json");
                EntryKiosk.EntryKioskSignal newTicketSignal = new EntryKiosk.EntryKioskSignal(this.garageId, EntryKiosk.EntryKioskSignal.SignalType.TICKET_RESPONSE, newTicket);
                System.out.printf("    Garage <%s>: Sending Ticket %s to %s%n", this.garageId, newTicket.getTicketId(), signal.getSourceId());
                entryKiosk.pushSignal(newTicketSignal);
                return 200;

            case EXIT_KIOSK_REQUEST_BILL:
                if (!(signal instanceof GarageSignal.ExitKioskSignal)) {
                    return 400;
                } else {
                    // Look up ticket based on signal
                    String ticketId = ((GarageSignal.ExitKioskSignal) signal).getTicketId();
                    System.out.printf("    Garage <%s>: Exit Kiosk <%s> Requested Bill for Ticket <%s>%n", this.garageId, signal.getSourceId(), ticketId);
                    Ticket ticket = this.getTicket(ticketId);
                    if(ticket == null) {
                        return 404;
                    }
                    // If ticket is found, calculate its bill
                    BigDecimal billedTotal = calculateBill(ticket, new BigDecimal("0.75")).setScale(2, RoundingMode.HALF_UP);
                    ticket.setBilledTotal(billedTotal);
                    ExitKiosk billRequester = this.getExitKiosk(signal.getSourceId());
                    ExitKiosk.ExitKioskSignal billRequest = new ExitKiosk.ExitKioskSignal(
                            this.garageId,
                            ExitKiosk.ExitKioskSignal.SignalType.BILLED_RESPONSE,
                            ticket.getTicketId(),
                            billedTotal
                    );
                    billRequester.pushSignal(billRequest);
                    return 200;
                }

            case EXIT_KIOSK_TRANSACTION_COMPLETE:
                if (signal instanceof GarageSignal.ExitKioskSignal) {
                    String ticketId = ((GarageSignal.ExitKioskSignal) signal).getTicketId();
                    System.out.printf("    Garage <%s>: Exit Kiosk <%s> Transaction Complete for Ticket <%s>%n", this.garageId, signal.getSourceId(), ticketId);
                    Ticket ticket = this.getTicket(ticketId);
                    if(ticket == null) {
                        return 404;
                    }
                    if(ticket.getStatus() != TicketStatus.OPEN) {
                        return 400;
                    }
                    ticket.closeTicket(signal.getSourceId());
                    this.activeTickets.remove(ticketId);
                    log("{\"action\": \"ticket_transaction_complete\", \"ticket\": \"" + ticketId + "\", \"billed_total\": \"$" +ticket.getBilledTotal().toString()+ "\", \"timestamp\": \"" +signal.getTimestamp()+ "\"}", "log/transaction.json");
                    log("{\"action\": \"ticket_closed\", \"kiosk\": \"" +signal.getSourceId()+ "\", \"ticket\": \"" + ticketId + "\", \"issued_timestamp\": \"" +ticket.getStartTimestamp()+ "\", \"closed_timestamp\": \"" +ticket.getEndTimestamp()+ "\", \"billed_total\": \"$" +ticket.getBilledTotal().toString()+ "\"}", "log/ticket.json");
                    ExitKiosk openExitKiosk = this.getExitKiosk(signal.getSourceId());
                    ExitKiosk.ExitKioskSignal openExitSignal = new ExitKiosk.ExitKioskSignal(
                            this.garageId, ExitKiosk.ExitKioskSignal.SignalType.OPEN_GATE
                    );
                    openExitKiosk.pushSignal(openExitSignal);
                    return 200;
                }
                return 400;

            case ENTER_EMERGENCY_MODE:
                if(this.runMode == GarageStatus.OPEN || this.runMode == GarageStatus.CLOSED) {
                    this.runMode = GarageStatus.EMERGENCY;
                    this.buffer.clear();
                    log("{\"action\": \"emergency_mode\", \"timestamp\": \"" +signal.getTimestamp()+ "\"}", "log/status.json");

                    // Signal all sensors and kiosks of emergency start
                    for(Section section : this.sections.values()) {
                        for (Map.Entry<String, Sensor> sensorEntry : section.getSensors().entrySet()) {
                            sensorEntry.getValue().pushSignal(new Sensor.SensorSignal(this.garageId, Sensor.SensorSignal.SignalType.EMERGENCY_START));
                        }
                    }
                    for(EntryKiosk kiosk : this.entryKiosks.values()) {
                        kiosk.pushSignal(new EntryKiosk.EntryKioskSignal(this.garageId, EntryKiosk.EntryKioskSignal.SignalType.EMERGENCY_START));
                    }
                    for(ExitKiosk kiosk : this.exitKiosks.values()) {
                        kiosk.pushSignal(new ExitKiosk.ExitKioskSignal(this.garageId, ExitKiosk.ExitKioskSignal.SignalType.EMERGENCY_START));
                    }
                    // Void all active tickets
                    for(Ticket ticket : this.activeTickets.values()) {
                        ticket.voidTicket();
                        log("{\"action\": \"ticket_voided\", \"source\": \"" +this.garageId+ "\", \"ticket\": \"" + ticket.getTicketId() + "\", \"timestamp\": \"" +signal.getTimestamp()+ "\"}", "log/ticket.json");
                    }
                    this.activeTickets.clear();

                    // If simulator is set notify it as well
                    if(this.simulator != null) {
                        this.simulator.pushSignal(new Simulator.SimSignal(this.garageId, Simulator.SimSignal.Type.EMERGENCY_START, null));
                    }
                    this.availableSensors = 0;
                    return 200;
                } else if(this.runMode == GarageStatus.EMERGENCY) {
                    return 200;
                }
                System.out.println("ERROR: Cannot enter emergency mode from non-emergency mode.");
                return 400;

            default:
                System.err.println("Unknown SignalType: " + signal.getType());
                return 400;
        }

        return -1;
    }

    public void processBuffer(int step) {
        for(int i = 0; i < step; i++) {
            GarageSignal signal = this.buffer.poll();
            if(signal == null) {
                break;
            }
            this.processSignal(signal);
        }
    }

    /**
     * Calculates the billed total for the given ticket
     * @param ticket A ticket object to calculate the billed total for
     * @param rate The rate at which billed totals scale per half hour
     * @return A simple billed total (halfHours rounded up * rate)
     */
    private BigDecimal calculateBill(Ticket ticket, BigDecimal rate) {
        // TODO Update timeScale and costRate to use a config variables
        return rate.multiply(
                BigDecimal.valueOf(ticket.getHalfHours(900))
        );
    }

    /**
     *  TODO Add addTicket function, which will open and initialize a new ticket then push it to this.activeTickets
     *  Will call log
     */
    private Ticket addTicket(String entryKioskId) {
        return new Ticket(entryKioskId);
    }

    /**
     *  TODO Add closeTicket function, which will close the given ticket and remove from this.activeTickets
     *  Will call log
     */

    /**
     * TODO Add render (or the equivalent name for the library being used) function to update the GUI
     */

    /**
     *  TODO Add sensorCheck (feel free to rename). This function will check sensors based on LRU order, generating an
     *  alert for any sensor that has not updated for more than an hour. Since it's LRU access as soon as a sensor
     *  passes the function can quit
     */
    public void sensorCheck () {
        for (Section section : this.sections.values()) {
            for (Sensor sensor : section.getSensors().values()) {
                sensor.check();
            }
        }
    }

    /**
     *  Calling processSignal, render, sensorCheck, ticketCheck
     */
    @Override
    public void run() {
        // Makes the Sensors (the Observables) able to be observed by Garage (the Observer)
        for (Section section : this.getSections().values()) {
            for(Sensor sensor : section.getSensors().values()) {
                sensor.addObserver(this);
            }
        }
        // begin the simulation
        while (running) {
            this.sensorCheck(); // check if there's an overstay somewhere

            // randomly update sensors now
//            Random rng = new Random();
//            int randomValue = rng.nextInt(1,1000);
//            if (randomValue == 17) {
//                Section randomSection = this.getRandomSection();
//                if (randomSection != null) {
//                    this.updateRandomSensor(randomSection);
//                } else throw new RuntimeException("Null Section!");
//            }

            processBuffer(10);

            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                System.out.println("Sleep interrupted!");
            }
        }
    }

    @Override
    public void update(Observable o, Object arg) {
        // if this is actually being observed do something
        if (this.countObservers() > 0) {
            setChanged();
            notifyObservers();
        }
    }



    private Section getRandomSection () {
        Random rng = new Random();
        int targetSection = rng.nextInt(0, this.getSections().size());
        int i = 0;
        for (Section section : this.getSections().values()) {
            if (i++ == targetSection) {
                return section;
            }
        }
        return null;
    }

    private void updateRandomSensor (Section section) {
        Random rng = new Random();
        int targetSensor = rng.nextInt(0, section.getSensors().size());
        int i = 0;
        Sensor randomSensor = null;
        for (Sensor sensor : section.getSensors().values()) {
            if (i++ == targetSensor) {
                randomSensor = sensor;
                break;
            }
        }
        System.out.print(randomSensor.getSensorId() + " was updated to ");
        if (randomSensor != null && randomSensor.getStatus() != SensorStatus.OVERSTAY) {
            randomSensor.setSensorStatus(randomSensor.getStatus() == SensorStatus.VACANT ?
                    SensorStatus.OCCUPIED: SensorStatus.VACANT);
            System.out.println(randomSensor.getStatus());
        } else throw new RuntimeException("Null Sensor!");
    }

    /**
     *  TODO Add ticketCheck (feel free to rename). This function will function similarly to sensorCheck just on a
     *  ticket level.
     */
    public void stopGarage () {
        this.running = false;
        for (Section section : sections.values()) {
            for (Sensor sensor : section.getSensors().values()) {
                sensor.stop();
            }
        }
        for (EntryKiosk kiosk : entryKiosks.values()) {
            kiosk.stop();
        }
        for (ExitKiosk kiosk : exitKiosks.values()) {
            kiosk.stop();
        }
    }

    public ArrayList<Thread> initRun() {
        ArrayList<Thread> threads = new ArrayList<Thread>();
        Thread thread;
        thread = new Thread(this, this.garageId);
        thread.start();
        threads.add(thread);

        //Sensors
        for (Section section : sections.values()) {
            for (Sensor sensor : section.getSensors().values()) {
                thread = new Thread(sensor, sensor.getFullId());
                thread.start();
                threads.add(thread);
            }
        }
        //Kiosks
        for (EntryKiosk entryKiosk : entryKiosks.values()) {
            thread = new Thread(entryKiosk, entryKiosk.getEntryKioskId());
            thread.start();
            threads.add(thread);
        }
        for (ExitKiosk exitKiosk : exitKiosks.values()) {
            thread = new Thread(exitKiosk, exitKiosk.getExitKioskId());
            thread.start();
            threads.add(thread);
        }

        //Simulator
        if (this.simulator != null) {
            this.simulator.start();
            thread = new Thread(this.simulator, "Simulator-Thread");
            threads.add(thread);
        }

        return threads;
    }

    public static void main(String[] args) {
        Garage g = Configuration.parse(new String[]{});
        if (g == null) {
            System.out.println("parse returned null");
            return;
        }
//            new Thread(g).start();
        g.threads = g.initRun();
    }
}
