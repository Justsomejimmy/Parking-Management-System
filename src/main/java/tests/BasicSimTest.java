package tests;

import lib.*;
import lib.kiosk.*;
import lib.model.*;
import lib.status.*;
import sim_lib.Simulator;

import java.util.concurrent.TimeUnit;

/**
 * Manual test to verify the full driver oriented workflow using the Simulator
 */
public class BasicSimTest {
    public static void main(String[] args) throws InterruptedException {
        System.out.println("--- Starting Simulator Integration Test: TICKET WORKFLOW ---");

        // 1. Setup: Create Garage and EntryKiosk
        Garage garage = new Garage("GarageA", 50);
        String[] sensorIds = new String[25];
        for(int i = 0; i < 25; i++) {
            sensorIds[i] = String.valueOf(i);
        }
        garage.addSection("Section1", sensorIds);
        garage.addSection("Section2", sensorIds);

        EntryKiosk entryKiosk = garage.addEntryKiosk("Entry-01");
        ExitKiosk exitKiosk = garage.addExitKiosk("Exit-01");

        // Initialize Simulator and inject into kiosks
        Simulator simulator = new Simulator(garage);
        entryKiosk.setSimulator(simulator);
        exitKiosk.setSimulator(simulator);

        System.out.println("Step 1: Setup complete. Kiosks and Simulator wired.");

        // 2. Simulate User Action: Use Simulator to request a ticket
        String carPlate = "TEST-PLATE";
        simulator.handleEntryRequest(carPlate);
        System.out.println("Step 2: Simulator handled entry request for " + carPlate);

        // 3. Process the entry kiosk buffer
        System.out.println("Step 3: Entry Kiosk processing TICKET_REQUEST...");
        entryKiosk.processBuffer(1);

        // 4. Garage processes the signal:
        System.out.println("Step 4: Garage processing ENTRY_KIOSK_REQUEST_TICKET...");
        garage.processBuffer(1);

        // 5. Entry Kiosk processes the TICKET_RESPONSE
        System.out.println("Step 5: Entry Kiosk processing TICKET_RESPONSE...");
        entryKiosk.processBuffer(1);

        // 6. Simulator processes its buffer to receive the ticket ID
        System.out.println("Step 6: Simulator processing TICKET_RECEIVED signal...");
        simulator.processBuffer(1);

        // Verify Simulator record
        var record = simulator.getActiveSimulation().get(carPlate);
        System.out.println("Step 6.1: Simulator record status: " + record.status + ", Ticket ID: " + record.ticketId);

        // 7. Simulator finds a spot and parks
        System.out.println("Step 7: Simulator finding spot and parking car...");
        simulator.processActiveCars();
        System.out.println("Step 7.1: Car parked at sensor: " + record.sensorId);

        // 8. Process Sensor and Garage buffers for the STALL_OCCUPIED signal
        Sensor sensor = garage.getSensor(record.sensorId);
        sensor.processBuffer(1); // Sensor forwards to Garage
        garage.processBuffer(1); // Garage handles the update
        simulator.processActiveCars(); // Ensure sim has car sleep at park

        System.out.println("Step 8: Sleep for a few seconds to simulate time passed so there's actually a billed amount");
        TimeUnit.SECONDS.sleep(3);

        // 9. Simulator handles exit request (car leaves spot, requests bill)
        System.out.println("Step 9: Simulator handling exit request...");
        simulator.processActiveCars(); // Sim vacates parking stall and moved to exit kiosk

        // 10. Process Sensor and Garage for STALL_VACANT
        sensor.processBuffer(1); // Sensor forwards STALL_VACANT to Garage
        garage.processBuffer(1); // Garage handles SENSOR_VACANT

        // 11. Process Exit Kiosk for BILL_REQUEST
        System.out.println("Step 11: Exit Kiosk processing BILL_REQUEST...");
        exitKiosk.processBuffer(1);

        // 12. Garage processes the BILL_REQUEST from kiosk
        System.out.println("Step 12: Garage processing EXIT_KIOSK_REQUEST_BILL...");
        garage.processBuffer(1);

        // 13. Exit Kiosk processes the BILLED_RESPONSE from Garage
        System.out.println("Step 13: Exit Kiosk processing BILLED_RESPONSE...");
        exitKiosk.processBuffer(1);

        // 14. Simulator processes its buffer to receive BILL_DISPLAYED
        System.out.println("Step 14: Simulator processing BILL_DISPLAYED signal...");
        simulator.processBuffer(1);
        System.out.println("Step 14.1: Simulator record status: " + record.status);


        // 15. Simulator handles payment (TRANSACTION_CLOSED)
        System.out.println("Step 15: Simulator handling payment...");
//        simulator.handlePaymentRequest(record);
        simulator.processActiveCars();

        // 16. Exit Kiosk processes TRANSACTION_CLOSED
        System.out.println("Step 16: Exit Kiosk processing TRANSACTION_CLOSED...");
        exitKiosk.processBuffer(1);

        // 17. Garage processes EXIT_KIOSK_TRANSACTION_COMPLETE
        System.out.println("Step 17: Garage processing EXIT_KIOSK_TRANSACTION_COMPLETE...");
        garage.processBuffer(1);

        // 18. Exit Kiosk processes OPEN_GATE
        System.out.println("Step 18: Exit Kiosk processing OPEN_GATE...");
        exitKiosk.processBuffer(1);

        // 19. Simulator processes GATE_OPENED and record should be removed eventually
        System.out.println("Step 19: Simulator processing GATE_OPENED signal...");
        simulator.processBuffer(1);
        System.out.println("Step 19.1: Simulator record status: " + record.status);
        System.out.println("Step 19.2: Check Record Count then processActiveCars to remove: " + simulator.getActiveSimulation().size());
        simulator.processActiveCars();
        System.out.println("Step 19.3: Confirm record removed: " + simulator.getActiveSimulation().size());

        System.out.println("--- Test Complete ---");
    }
}