package tests;

import lib.*;
import lib.kiosk.*;
import lib.model.*;
import lib.status.*;
import sim_lib.Simulator;
import java.util.Map;

/**
 * Test case to verify the Emergency functionality of the Garage system.
 */
public class EmergencySystemTest {
    public static void main(String[] args) {
        System.out.println("--- Starting Emergency System Test ---");

        // 1. Setup: Create Garage, Sections, and Kiosks
        Garage garage = new Garage("Garage-Test", 10);
        String[] sensorIds = {"S1-01", "S1-02", "S1-03", "S1-04", "S1-05"};
        garage.addSection("Section1", sensorIds);
        
        EntryKiosk entryKiosk = garage.addEntryKiosk("Entry-01");
        ExitKiosk exitKiosk = garage.addExitKiosk("Exit-01");
        
        Simulator simulator = new Simulator(garage);
        entryKiosk.setSimulator(simulator);
        exitKiosk.setSimulator(simulator);
        garage.setSimulator(simulator);

        System.out.println("Step 1: Setup complete.");

        // 2. Simulate User Action: Put a couple of cars into the garage
        String car1 = "CAR-01";
        String car2 = "CAR-02";
        String car3 = "CAR-03";
        
        System.out.println("Step 2: Simulating entry for two cars...");
        
        // Car 1 enters
        simulator.handleEntryRequest(car1);
        entryKiosk.processBuffer(1); // TICKET_REQUEST
        garage.processBuffer(1);     // ENTRY_KIOSK_REQUEST_TICKET
        entryKiosk.processBuffer(1); // TICKET_RESPONSE
        simulator.processBuffer(1);  // TICKET_RECEIVED
        simulator.processActiveCars(); // Find spot and park
        
        // Car 2 enters
        simulator.handleEntryRequest(car2);
        entryKiosk.processBuffer(1);
        garage.processBuffer(1);
        entryKiosk.processBuffer(1);
        simulator.processBuffer(1);
        simulator.processActiveCars();

        // Car 3 gets to kiosk
        simulator.handleEntryRequest(car3);
        // Stop here so car is waiting to enter (should go to DENIED_ENTRY)

        // Process sensor updates to ensure Garage knows they are occupied
        for (Sensor sensor : garage.getSection("Section1").getSensors().values()) {
            sensor.processBuffer(1);
        }
        garage.processBuffer(2);

        System.out.println("Step 2.1: Initial State Check:");
        System.out.println("  Active Tickets: " + garage.getActiveTickets().size());
        System.out.println("  Simulator Active Records: " + simulator.getActiveSimulation().size());
        
        if (garage.getActiveTickets().size() != 2 || simulator.getActiveSimulation().size() != 3) {
            System.err.println("FAILED: Initial state setup incorrect.");
            return;
        }

        // 3. Trigger Emergency
        System.out.println("Step 3: Triggering ENTER_EMERGENCY_MODE on Garage...");
        garage.pushSignal(new GarageSignal.EmergencySignal(GarageSignal.SignalType.ENTER_EMERGENCY_MODE, "ADMIN"));
        garage.processBuffer(1);

        // 4. Process all buffers to propagate the emergency
        System.out.println("Step 4: Propagating signals through buffers...");
        
        // Sensors process EMERGENCY_START
        for (Sensor sensor : garage.getSection("Section1").getSensors().values()) {
            sensor.processBuffer(3);
        }
        
        // Kiosks process EMERGENCY_START
        entryKiosk.processBuffer(3);
        exitKiosk.processBuffer(3);
        
        // Simulator processes EMERGENCY_START
        simulator.processBuffer(3);
        simulator.processActiveCars();
        simulator.processActiveCars();

        // 5. Verification
        System.out.println("Step 5: Verifying Results...");
        boolean success = true;

        // (a) All portions enter Emergency mode
        if (garage.getRunMode() != GarageStatus.EMERGENCY) {
            System.err.println("FAILED: Garage is not in EMERGENCY mode.");
            success = false;
        } else {
            System.out.println("CONFIRMED: Garage in EMERGENCY mode.");
        }

        for (Sensor sensor : garage.getSection("Section1").getSensors().values()) {
            if (sensor.getStatus() != SensorStatus.EMERGENCY) {
                System.err.println("FAILED: Sensor " + sensor.getSensorId() + " is not in EMERGENCY mode.");
                success = false;
            }
        }
        System.out.println("CONFIRMED: All sensors in EMERGENCY mode.");

        if (entryKiosk.getStatus() != EntryKioskStatus.EMERGENCY) {
            System.err.println("FAILED: Entry Kiosk is not in EMERGENCY mode.");
            success = false;
        } else {
            System.out.println("CONFIRMED: Entry Kiosk in EMERGENCY mode.");
        }

        if (exitKiosk.getStatus() != ExitKioskStatus.EMERGENCY) {
            System.err.println("FAILED: Exit Kiosk is not in EMERGENCY mode.");
            success = false;
        } else {
            System.out.println("CONFIRMED: Exit Kiosk in EMERGENCY mode.");
        }

        // (b) Each ticket gets voided
        // Note: Garage.java clears activeTickets after voiding them in ENTER_EMERGENCY_MODE
        if (garage.getActiveTickets().size() != 0) {
            System.err.println("FAILED: Active tickets were not cleared.");
            success = false;
        } else {
            System.out.println("CONFIRMED: Active tickets cleared from Garage.");
        }

        // (c) All sim records end up ending
        if (simulator.getActiveSimulation().size() != 0) {
            System.err.println("FAILED: Simulator still has active records: " + simulator.getActiveSimulation().size());
            success = false;
        } else {
            System.out.println("CONFIRMED: Simulator records cleared.");
        }

        // (e) All sensors and kiosks are available in the simulator during emergency
        System.out.println("Step 5.2: Verifying simulator component availability during emergency...");
        if (simulator.getAvailableEntryKiosks().size() != garage.getEntryKiosks().size()) {
            System.err.println("FAILED: Simulator does not have all entry kiosks available. Expected " + garage.getEntryKiosks().size() + " but got " + simulator.getAvailableEntryKiosks().size());
            success = false;
        }
        if (simulator.getAvailableExitKiosks().size() != garage.getExitKiosks().size()) {
            System.err.println("FAILED: Simulator does not have all exit kiosks available. Expected " + garage.getExitKiosks().size() + " but got " + simulator.getAvailableExitKiosks().size());
            success = false;
        }
        int totalSensors = 0;
        for (Section section : garage.getSections().values()) totalSensors += section.getSensors().size();
        if (simulator.getAvailableSensors().size() != totalSensors) {
            System.err.println("FAILED: Simulator does not have all sensors available. Expected " + totalSensors + " but got " + simulator.getAvailableSensors().size());
            success = false;
        }
        System.out.println("CONFIRMED: All components available in Simulator.");

        // (d) Test that signals are ignored during emergency
        System.out.println("Step 5.1: Verifying signals are ignored during emergency...");
        int sensorResult = garage.processSignal(new GarageSignal.SensorSignal(GarageSignal.SignalType.SENSOR_OCCUPIED, "S1-01"));
        int ticketRequestResult = garage.processSignal(new GarageSignal.EntryKioskSignal(GarageSignal.SignalType.ENTRY_KIOSK_REQUEST_TICKET, "Entry-01"));
        
        if (sensorResult != 200) {
            System.err.println("FAILED: SENSOR_OCCUPIED should be accepted (timestamp update) but returned " + sensorResult);
            success = false;
        }
        if (ticketRequestResult != 403) {
            System.err.println("FAILED: ENTRY_KIOSK_REQUEST_TICKET should be ignored (403) but returned " + ticketRequestResult);
            success = false;
        }
        System.out.println("CONFIRMED: Signals correctly handled during emergency.");

        // 6. Return to normal run mode
        System.out.println("Step 6: Returning to normal run mode...");
        garage.pushSignal(new GarageSignal.EmergencySignal(GarageSignal.SignalType.EXIT_EMERGENCY_MODE, "ADMIN"));
        garage.processBuffer(5);

        // 7. Process all buffers to propagate the emergency closure
        System.out.println("Step 7: Propagating signals through buffers...");

        // Sensors process EMERGENCY_STOP
        for (Sensor sensor : garage.getSection("Section1").getSensors().values()) {
            sensor.processBuffer(3);
        }

        // Kiosks process EMERGENCY_STOP
        entryKiosk.processBuffer(3);
        exitKiosk.processBuffer(3);

        // Simulator processes EMERGENCY_STOP
        simulator.processBuffer(3);
        simulator.processActiveCars();

        // 8. Test processing a new car after emergency
        System.out.println("Step 8: Testing a new car (CAR-04) entry after emergency...");
        String car4 = "CAR-04";
        
        simulator.handleEntryRequest(car4);
        entryKiosk.processBuffer(3); // TICKET_REQUEST
        garage.processBuffer(3);     // ENTRY_KIOSK_REQUEST_TICKET
        entryKiosk.processBuffer(3); // TICKET_RESPONSE
        simulator.processBuffer(3);  // TICKET_RECEIVED
        simulator.processActiveCars(); // Find spot and park
        
        // Final verification for Step 8
        System.out.println("Step 8.1: Post-emergency State Check:");
        System.out.println("  Active Tickets: " + garage.getActiveTickets().size());
        System.out.println("  Simulator Active Records: " + simulator.getActiveSimulation().size());

        if (garage.getActiveTickets().size() != 1) {
            System.err.println("FAILED: New car (CAR-04) did not receive a ticket.");
            success = false;
        } else {
            System.out.println("CONFIRMED: New car received a ticket.");
        }

        if (simulator.getActiveSimulation().size() != 1) {
            System.err.println("FAILED: Simulator does not have the new car record.");
            success = false;
        } else {
            System.out.println("CONFIRMED: Simulator record for CAR-04 is active.");
        }

        if (success) {
            System.out.println("--- EMERGENCY SYSTEM TEST PASSED ---");
        } else {
            System.err.println("--- EMERGENCY SYSTEM TEST FAILED ---");
        }
    }
}
