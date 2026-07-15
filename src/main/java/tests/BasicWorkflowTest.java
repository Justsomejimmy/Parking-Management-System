package tests;

import lib.*;
import lib.kiosk.*;
import lib.model.*;
import lib.status.*;

import java.util.concurrent.TimeUnit;

/**
 * Manual test to verify the full driver oriented workflow
 */
public class BasicWorkflowTest {
    public static void main(String[] args) throws InterruptedException {
        System.out.println("--- Starting Threading Simulation Test: TICKET WORKFLOW ---");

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
        Sensor sensor = garage.getSensor("Section1||1");

        System.out.println("Step 1: Setup complete. Kiosks wired to Garage.");

        // 2. Simulate User Action: Push TICKET_REQUEST to Kiosk buffer
        // Note: In actual simulation, the Simulator would do this.
        EntryKiosk.EntryKioskSignal requestToKiosk = new EntryKiosk.EntryKioskSignal(
                entryKiosk.getEntryKioskId(),
                EntryKiosk.EntryKioskSignal.SignalType.TICKET_REQUEST
        );
        entryKiosk.pushSignal(requestToKiosk);
        System.out.println("Step 2: Pushed TICKET_REQUEST into Kiosk buffer.");

        // 3. Verify Kiosk Received it: Check Kiosk buffer
        // (Normally entryKiosk.run() would poll this)
        // EntryKioskSignal signalFromKioskBuffer = entryKiosk.getBuffer().poll();
        // [Assuming you have a way to access the buffer for testing]

        System.out.println("Step 3: Kiosk is now processing the signal...");
        // This should cause the entry kiosk to process the request and pass
        // a ticket request on to the garage
        entryKiosk.processBuffer(1);

        System.out.println("Step 4: Kiosk pushed ENTRY_KIOSK_REQUEST_TICKET to Garage buffer, process signal.");
        // 4. Garage processes the signal:
        garage.processBuffer(1);

        System.out.println("Step 5: Garage should have returned signal with ticket to entryKiosk, process");

        // 5. Garage sends a TICKET_RESPONSE back to the entryKiosk
        entryKiosk.processBuffer(1);

        // Ticket is now active in Garage system.
        // Instead of manually constructing ID, we can get the only ticket in the map as this is a fresh test.
        Ticket ticket = garage.getTickets().values().iterator().next();
        System.out.println("Step 5: Kiosk processed Ticket Response. Ticket ID: " + ticket.getTicketId());

        // 5.1 Simulate Vehicle Entering: Sensor becomes OCCUPIED
        System.out.println("Step 5.1: Vehicle enters and occupies a spot (Section1||1)");
        sensor.pushSignal(new Sensor.SensorSignal("Simulator", Sensor.SensorSignal.SignalType.STALL_OCCUPIED));
        sensor.processBuffer(1); // Sensor forwards to Garage
        garage.processBuffer(1); // Garage handles the update

        System.out.println("Step 5.2: Sleep for a few seconds to simulate time passed so there's actually a billed amount");
        TimeUnit.SECONDS.sleep(3);

        // 6. Simulate Vehicle Leaving: Sensor becomes VACANT
        System.out.println("Step 6: Vehicle leaves, spot (Section1||1) becomes VACANT");
        sensor.pushSignal(new Sensor.SensorSignal("Simulator", Sensor.SensorSignal.SignalType.STALL_VACANT));
        sensor.processBuffer(1); // Sensor forwards to Garage
        garage.processBuffer(1); // Garage handles the update

        // 7. Exit Kiosk Requests Bill for Ticket from Garage
        System.out.println("Step 7: Driver requests exit at kiosk, process this request");
        ExitKiosk.ExitKioskSignal billRequestSignal = new ExitKiosk.ExitKioskSignal(
                "External",  ExitKiosk.ExitKioskSignal.SignalType.BILL_REQUEST,
                ticket.getTicketId()
        );
        exitKiosk.pushSignal(billRequestSignal);
        exitKiosk.processBuffer(1);

        // 8. Garage received billing request from exit kiosk, process
        System.out.println("Step 8: Garage processes request for ticket bill");
        garage.processBuffer(1);

        // 9. ExitKiosk received billed total from Garage, process and return billed amount to driver
        System.out.println("Step 9: ExitKiosk processes billed total");
        exitKiosk.processBuffer(1);

        // 10. Driver (simulator) completes transaction (just a pass through response)
        System.out.println("Step 10: ExitKiosk Processes Transaction Complete");
        ExitKiosk.ExitKioskSignal transactionCompleteSignal = new ExitKiosk.ExitKioskSignal(
                "External",  ExitKiosk.ExitKioskSignal.SignalType.TRANSACTION_CLOSED,
                ticket.getTicketId()
        );
        exitKiosk.pushSignal(transactionCompleteSignal);
        exitKiosk.processBuffer(1);

        // 11. Garage should receive confirmation from ExitKiosk that transaction is complete and close the ticket
        // and return an OPEN_GATE signal to kiosk
        System.out.println("Step 11: Garage Logs Transaction and ExitKiosk should open");
        garage.processBuffer(1);
        exitKiosk.processBuffer(1);


        System.out.println("--- Test Complete ---");
    }
}