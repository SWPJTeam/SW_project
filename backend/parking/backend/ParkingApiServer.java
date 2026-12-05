package parking.backend;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ParkingApiServer {

    private final ParkingStore store;
    private final int port;

    public ParkingApiServer(ParkingStore store, int port) {
        this.store = store;
        this.port = port;
    }

    public void start() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        /*
        server.createContext("/api/health", exchange -> {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"error\":\"허용되지 않는 요청 방식입니다.\"}");
                return;
            }
            */
            sendJson(exchange, 200, "{\"status\":\"ok\"}");
        });

        server.createContext("/api/zones", exchange -> {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"error\":\"허용되지 않는 요청 방식입니다.\"}");
                return;
            }
            Map<String, Integer> summary = store.zoneSummary();
            Map<ZoneType, Integer> capacities = store.zoneCapacities();
            int total = summary.values().stream().mapToInt(Integer::intValue).sum();
            String json = String.format("""
                    {"GENERAL":%d,"LARGE":%d,"EV_CHARGING":%d,"activeCount":%d,
                     "capacity":{"GENERAL":%d,"LARGE":%d,"EV_CHARGING":%d}}
                    """,
                    summary.get("GENERAL"), summary.get("LARGE"), summary.get("EV_CHARGING"), total,
                    capacities.get(ZoneType.GENERAL), capacities.get(ZoneType.LARGE),
                    capacities.get(ZoneType.EV_CHARGING));
            sendJson(exchange, 200, json);
        });

        server.createContext("/api/vehicles", exchange -> {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"error\":\"허용되지 않는 요청 방식입니다.\"}");
                return;
            }
            /*
            Map<String, String> params = parseQuery(exchange.getRequestURI().getRawQuery());
            List<ParkingStore.Ticket> tickets = store.getActiveTickets(params.get("q"));
            StringBuilder sb = new StringBuilder("{\"vehicles\":[");
            for (int i = 0; i < tickets.size(); i++) {
                ParkingStore.Ticket t = tickets.get(i);
                if (i > 0) sb.append(",");
                sb.append(String.format(
                        "{\"plate\":\"%s\",\"type\":\"%s\",\"zone\":\"%s\",\"entryTime\":\"%s\"}",
                        escape(t.plateNumber), t.vehicleType, t.zoneType, t.entryTime
                ));
            }
            sb.append("],\"count\":").append(tickets.size()).append("}");
            sendJson(exchange, 200, sb.toString());
        });
        */

        server.createContext("/api/active-vehicles", exchange -> {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"error\":\"허용되지 않는 요청 방식입니다.\"}");
                return;
            }
            Map<String, String> params = parseQuery(exchange.getRequestURI().getRawQuery());
            List<ParkingStore.Ticket> tickets = store.getActiveTickets(params.get("plateContains"));
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < tickets.size(); i++) {
                ParkingStore.Ticket t = tickets.get(i);
                if (i > 0) sb.append(",");
                sb.append(String.format(
                        "{\"plate\":\"%s\",\"type\":\"%s\",\"zone\":\"%s\",\"entryTime\":\"%s\"}",
                        escape(t.plateNumber), t.vehicleType, t.zoneType, t.entryTime
                ));
            }
            sb.append("]");
            sendJson(exchange, 200, sb.toString());
        });

        server.createContext("/api/checkin", exchange -> {
            Map<String, String> params = parseQuery(exchange.getRequestURI().getRawQuery());
            String plate = params.get("plate");
            try {
                VehicleType type = parseType(params.get("type"));
                ParkingStore.Ticket t = store.checkIn(plate, type);
                String json = String.format(
                        "{\"plate\":\"%s\",\"type\":\"%s\",\"zone\":\"%s\",\"entryTime\":\"%s\"}",
                        escape(t.plateNumber), t.vehicleType, t.zoneType, t.entryTime
                );
                sendJson(exchange, 200, json);
            } catch (Exception e) {
                sendJson(exchange, 400, "{\"error\":\"" + escape(e.getMessage()) + "\"}");
            }
        });

        server.createContext("/api/checkout", exchange -> {
            Map<String, String> params = parseQuery(exchange.getRequestURI().getRawQuery());
            String plate = params.get("plate");
            try {
                DiscountKind discount = parseDiscount(params.get("discount"));
                ParkingStore.Receipt r = store.checkOut(plate, discount);
                String json = String.format(
                        "{\"plate\":\"%s\",\"type\":\"%s\",\"zone\":\"%s\",\"discount\":\"%s\",\"seconds\":%d,\"fee\":%d}",
                        escape(r.plateNumber), r.vehicleType, r.zoneType, r.discountKind, r.seconds, r.fee
                );
                sendJson(exchange, 200, json);
            } catch (Exception e) {
                sendJson(exchange, 400, "{\"error\":\"" + escape(e.getMessage()) + "\"}");
            }
        });

        server.setExecutor(null);
        server.start();
        System.out.println("Backend server started at http://localhost:" + port);
    }

    private static VehicleType parseType(String raw) {
        if (raw == null || raw.isBlank()) return VehicleType.CAR;
        try {
            return VehicleType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("알 수 없는 차량 종류입니다: " + raw);
        }
    }

    private static DiscountKind parseDiscount(String raw) {
        if (raw == null || raw.isBlank()) return DiscountKind.NONE;
        try {
            return DiscountKind.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("알 수 없는 할인 구분입니다: " + raw);
        }
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> map = new HashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) return map;
        for (String pair : rawQuery.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2) {
                String key = URLDecoder.decode(kv[0], StandardCharsets.UTF_8);
                String val = URLDecoder.decode(kv[1], StandardCharsets.UTF_8);
                map.put(key, val);
            }
        }
        return map;
    }

    private static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String escape(String text) {
        return text == null ? "" : text.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
