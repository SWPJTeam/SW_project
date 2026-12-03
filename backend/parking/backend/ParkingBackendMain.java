package parking.backend;

import java.io.IOException;

public class ParkingBackendMain {

    private static final int DEFAULT_PORT = 8080;

    public static void main(String[] args) throws IOException {
        ParkingStore store = new ParkingStore();
        ParkingApiServer server = new ParkingApiServer(store, DEFAULT_PORT);
        server.start();
    }
}