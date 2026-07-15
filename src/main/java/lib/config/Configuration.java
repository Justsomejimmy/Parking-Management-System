package lib.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.Queue;

import lib.model.Section;
import lib.model.Sensor;
import lib.status.SensorStatus;
import lib.Garage;
import org.json.JSONArray;
import org.json.JSONObject;


/**
 * @author Ethan Begay
 * The purpose of this class is to parse a .txt file, and/or main method and
 * creating a data structure that the other code files can interpret
 */
public class Configuration {
    final static String DEFAULT_PATH = "src/main/java/lib/config/DefaultGarage.JSON";
    public enum ParkingSpot {
        Normal, Handicapped
    }
    private static int floorCount = -1;
    /**
     *
     * @param args a String of arguments probably from the command line
     * @return an array of enums (for now)
     */
    public static Garage parse(String [] args){
        String path = (args.length == 1) ? args[0] : DEFAULT_PATH;
        Garage garage = null;

        try {
            garage = buildGarage(path);
        } catch (Exception e) {
            System.err.println("[ERROR] Failed to load configuration from path: " + path);
            e.printStackTrace();

            // Fallback to default if we weren't already trying the default
            if (!path.equals(DEFAULT_PATH)) {
                System.out.println("[INFO] Attempting to fall back to default configuration: " + DEFAULT_PATH);
                try {
                    garage = buildGarage(DEFAULT_PATH);
                } catch (Exception e1) {
                    System.err.println("[CRITICAL] Failed to load default configuration: " + DEFAULT_PATH);
                    e1.printStackTrace();
                }
            }
        }
        return garage;
    }
    
    public static Garage buildGarage(String path) throws IOException {
        Garage garage = null;
        String content = new String(Files.readAllBytes(Paths.get(path)));

        JSONObject structure = new JSONObject(content);

        // Grab garageID and Sensor count and create a Garage with the parameters
        String garageId = structure.getString("garageId");
        int totalSensors = structure.getInt("totalSensors");
        garage = new Garage(garageId, totalSensors);

        // set available sensors
        int availableSensors = structure.getInt("availableSensors");
        garage.setAvailableSensors(availableSensors);
        JSONObject sectionObject = structure.getJSONObject("sections");

        ArrayList<JSONObject> sections = getKeys(sectionObject);
        for (JSONObject joSection : sections) {
            String sectionId = joSection.getString("sectionId");
            int joTotalSensors = joSection.getInt("totalSensors");
            int joAvailableSensors = joSection.getInt("availableSensors");
            // TODO: Figure out why this line is useless
            Queue<String> joAvailableSpacesQueue = initializeAvailableSpaceQueue(joSection);
            ArrayList<JSONObject> sensorsObjects = getKeys(joSection.getJSONObject("sensors"));
            ArrayList<Sensor> sensors = new ArrayList<>();
            for(JSONObject joSensor : sensorsObjects) {
                String sensorId = joSensor.getString("sensorId");
                SensorStatus sensorStatus = joSensor.getString("status").toUpperCase().equals("VACANT") ?
                        SensorStatus.VACANT : SensorStatus.OCCUPIED;
                boolean handicapped = Boolean.parseBoolean(joSensor.getString("handicapped").toLowerCase());
                sensors.add(new Sensor(sensorId, sectionId, handicapped, sensorStatus, garage));
            }
            garage.addSection(new Section(sectionId, joTotalSensors, joAvailableSensors,
                    sensors.toArray(new Sensor[0])));
        }

        JSONArray entryKiosks = structure.getJSONArray("entryKiosks");
        for(int i = 0; i < entryKiosks.length(); i++) {
            String entryKioskId = entryKiosks.getString(i);
            garage.addEntryKiosk(entryKioskId);
        }

        JSONArray exitKiosks = structure.getJSONArray("exitKiosks");
        for(int i = 0; i < exitKiosks.length(); i++) {
            String exitKioskId = exitKiosks.getString(i);
            garage.addExitKiosk(exitKioskId);
        }
        return garage;
    }
    
    private static ArrayList<JSONObject> getKeys(JSONObject objects) {
        ArrayList<String> keyList = new ArrayList<>();

        Iterator<String> keys = objects.keys();
        while (keys.hasNext()) {
            keyList.add(keys.next());
        }

        // Sort properly (Section-1, Section-2, S1-01, S1-02, etc.)
        keyList.sort((a, b) -> {
            try {
                String[] aParts = a.split("-");
                String[] bParts = b.split("-");

                if (aParts.length == 2) {
                    int aNum = Integer.parseInt(aParts[1]);
                    int bNum = Integer.parseInt(bParts[1]);
                    return Integer.compare(aNum, bNum);
                }

                if (aParts.length == 3) {
                    int aNum = Integer.parseInt(aParts[2]);
                    int bNum = Integer.parseInt(bParts[2]);
                    return Integer.compare(aNum, bNum);
                }

            } catch (Exception ignored) {}

            return a.compareTo(b);
        });

        ArrayList<JSONObject> result = new ArrayList<>();
        for (String key : keyList) {
            result.add(objects.getJSONObject(key));
        }

        return result;
    }

    private static Queue<String> initializeAvailableSpaceQueue(JSONObject object) {
        Queue<String> result = new LinkedList<>();

        if (object.has("availableSpacesQueue")) {
            for (Object space : object.getJSONArray("availableSpacesQueue")) {
                result.add(space.toString());
            }
        }

        return result;
    }
}
