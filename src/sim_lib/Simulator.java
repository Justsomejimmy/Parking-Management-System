package sim_lib;

import java.util.HashMap;
import java.util.Queue;
import java.util.LinkedList;

public class Simulator {
    HashMap<String, ParkRecord> parkingMap; // Map of where cars are currently parked, key = carId
    Queue<Car> parkingQueue;                // Queue of cars waiting to enter the lot
    int carCounter;                         // Init at 0, might get replaced with License Plate generator

    public Simulator() {
        parkingMap = new HashMap<>();
        parkingQueue = new LinkedList<>();
        carCounter = 0;
    }
}

class ParkRecord {
    String sectionId;    // The id of the section this car is parked in
    String sensorId;     // The id of the specific sensor this car is parked in front of
    Car car;             // The car that is parked

    public ParkRecord(String inputSectionId, String inputSensorId, Car inputCar) {
        sectionId = inputSectionId;
        sensorId = inputSensorId;
        car = inputCar;
    }
}