package lib.model;

import lib.Garage;
import lib.status.SensorStatus;
import java.util.LinkedHashMap;

public class Section {
    private String sectionId;                   // The display name of this section, used for indexing in the Garage.sections map
    private LinkedHashMap<String, Sensor> sensors;    // A map of the sensors in this section, indexed by their ids
    private int totalSensors;                   // Total number of sensors in this section, used for initialization and sanity checks
    private int availableSensors;               // Number of available stalls in this section, used as a quick check if a car can park here

    public Section(String inputSectionId, String[] inputSensors, Garage garage) {
        this.sectionId = inputSectionId;
        this.sensors = new LinkedHashMap<>();
        for(String sensorId : inputSensors) {
            this.sensors.put(sensorId, new Sensor(sensorId, this.sectionId, false, garage));
        }
        this.totalSensors = this.sensors.size();
        this.availableSensors = this.totalSensors;
    }
    public Section (String inputSectionId, int totalSensors, int availableSensors,
                    Sensor [] inputSensors) {
        this.sectionId = inputSectionId;
        this.sensors = new LinkedHashMap<>();
        for (Sensor sensor : inputSensors) {
            this.sensors.put(sensor.getSensorId(), sensor);
        }
        this.totalSensors = totalSensors;
        this.availableSensors = availableSensors;
    }

    public String getSectionId() {
        return this.sectionId;
    }

    public LinkedHashMap<String, Sensor> getSensors() {
        return this.sensors;
    }

    public int getTotalSensors() {
        return this.totalSensors;
    }

    public int getAvailableSensors() {
        int count = 0;
        for (Sensor sensor : sensors.values()) {
            if (sensor.getStatus() == SensorStatus.VACANT) {
                count++;
            }
        }
        return count;
    }
    
    public int getAvailableHandicappedSensors() {
        int count = 0;

        for (Sensor sensor : this.sensors.values()) {
            if (sensor.isHandicapped() &&
                sensor.getStatus() == SensorStatus.VACANT) {
                count++;
            }
        }

        return count;
    }

    public Sensor getSensorById(String sensorId) {
        return this.sensors.get(sensorId);
    }

    public boolean incrementAvailableSensors() {
        if(this.availableSensors >= this.totalSensors) {
            return false;
        }
        this.availableSensors++;
        return true;
    }

    public boolean decrementAvailableSensors() {
        if(this.availableSensors <= 0) {
            return false;
        }
        this.availableSensors--;
        return true;
    }
}
