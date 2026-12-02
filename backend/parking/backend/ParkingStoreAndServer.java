package parking.backend;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

public class ParkingStoreAndServer {

    private static final double EV_DISCOUNT_RATE = 0.50;
    private static final long TRUNCATE_UNIT_WON = 100L;

    public static class Ticket {
        public final String plateNumber;
        public final VehicleType vehicleType;
        public final ZoneType zoneType;
        public final Instant entryTime;

        public Ticket(String plateNumber, VehicleType vehicleType, ZoneType zoneType, Instant entryTime) {
            this.plateNumber = plateNumber;
            this.vehicleType = vehicleType;
            this.zoneType = zoneType;
            this.entryTime = entryTime;
        }
    }

    public static class Receipt {
        public final String plateNumber;
        public final VehicleType vehicleType;
        public final ZoneType zoneType;
        public final DiscountKind discountKind;
        public final long seconds;
        public final long fee;
        public final Instant exitTime;

        public Receipt(String plateNumber, VehicleType vehicleType, ZoneType zoneType,
                       DiscountKind discountKind, long seconds, long fee, Instant exitTime) {
            this.plateNumber = plateNumber;
            this.vehicleType = vehicleType;
            this.zoneType = zoneType;
            this.discountKind = discountKind;
            this.seconds = seconds;
            this.fee = fee;
            this.exitTime = exitTime;
        }
    }

    private final Map<String, Ticket> activeTickets = new HashMap<>();
    private final Map<ZoneType, Integer> capacities = Map.of(
            ZoneType.GENERAL, capacity("PARKING_CAPACITY_GENERAL", 20),
            ZoneType.LARGE, capacity("PARKING_CAPACITY_LARGE", 6),
            ZoneType.EV_CHARGING, capacity("PARKING_CAPACITY_EV", 4));
    private final List<Receipt> history = new ArrayList<>();

    public synchronized Ticket checkIn(String plateNumber, VehicleType type) {
        String normalizedPlate = normalizePlate(plateNumber);
        if (type == null) {
            throw new IllegalArgumentException("차량 종류(type)는 비어 있을 수 없습니다.");
        }
        if (activeTickets.containsKey(normalizedPlate)) {
            throw new IllegalStateException("이미 입차 중인 차량입니다: " + normalizedPlate);
        }

        Vehicle vehicle = createVehicle(normalizedPlate, type);
        ZoneType zone = vehicle.targetZone();
        long occupied = activeTickets.values().stream().filter(ticket -> ticket.zoneType == zone).count();
        if (occupied >= capacities.get(zone)) {
            throw new IllegalStateException("해당 구역에 빈 주차 면이 없습니다: " + zone);
        }
        Ticket ticket = new Ticket(normalizedPlate, type, zone, Instant.now());
        activeTickets.put(normalizedPlate, ticket);
        return ticket;
    }

    public synchronized Receipt checkOut(String plateNumber, DiscountKind discountKind) {
        String normalizedPlate = normalizePlate(plateNumber);
        DiscountKind resolvedDiscount = (discountKind == null) ? DiscountKind.NONE : discountKind;

        Ticket ticket = activeTickets.remove(normalizedPlate);
        if (ticket == null) {
            throw new IllegalArgumentException("입차 기록이 없는 차량입니다: " + normalizedPlate);
        }

        Instant now = Instant.now();
        long elapsedSeconds = Math.max(1L, now.getEpochSecond() - ticket.entryTime.getEpochSecond());

        Vehicle vehicle = createVehicle(normalizedPlate, ticket.vehicleType);
        long baseFee = vehicle.calcFee(elapsedSeconds);
        long finalFee = applyDiscount(baseFee, resolvedDiscount);

        Receipt receipt = new Receipt(
                normalizedPlate, ticket.vehicleType, ticket.zoneType,
                resolvedDiscount, elapsedSeconds, finalFee, now
        );
        history.add(receipt);
        return receipt;
    }

    public synchronized Map<String, Integer> zoneSummary() {
        Map<String, Integer> counts = new HashMap<>();
        for (ZoneType zone : ZoneType.values()) {
            counts.put(zone.name(), 0);
        }
        for (Ticket ticket : activeTickets.values()) {
            counts.put(ticket.zoneType.name(), counts.get(ticket.zoneType.name()) + 1);
        }
        return counts;
    }

    public synchronized List<Receipt> getHistory() {
        return new ArrayList<>(history);
    }

    private synchronized List<Ticket> findActiveTickets(String plateContains) {
        String query = searchablePlate(plateContains);
        return activeTickets.values().stream()
                .filter(ticket -> searchablePlate(ticket.plateNumber).contains(query))
                .sorted(Comparator.comparing(ticket -> ticket.plateNumber))
                .toList();
    }

    private static String searchablePlate(String plate) {
        return plate.replaceAll("(?U)\\s+", "").toUpperCase(Locale.ROOT);
    }

    private static int capacity(String variable, int fallback) {
        String value = System.getenv(variable);
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            int count = Integer.parseInt(value.trim());
            if (count >= 0 && count <= Integer.MAX_VALUE / ZoneType.values().length) {
                return count;
            }
        } catch (NumberFormatException ignored) {
            // Report the specific configuration field below.
        }
        throw new IllegalArgumentException(variable + "에는 0 이상의 유효한 주차 면수를 입력해야 합니다.");
    }

    // 원주 감면 원칙: 감면율이 가장 높은 사유 1개만 적용, 감면액 100원 미만 절사
    private long applyDiscount(long baseFee, DiscountKind discountKind) {
        if (baseFee <= 0L) {
            return 0L;
        }
        DiscountKind effective = (discountKind == null) ? DiscountKind.NONE : discountKind;

        return switch (effective) {
            case NONE -> baseFee;
            case PASS -> 0L;
            case EV -> {
                double maxDiscountRate = EV_DISCOUNT_RATE;
                long rawDiscount = (long) Math.floor(baseFee * maxDiscountRate);
                long truncatedDiscount = (rawDiscount / TRUNCATE_UNIT_WON) * TRUNCATE_UNIT_WON;
                yield Math.max(0L, baseFee - truncatedDiscount);
            }
        };
    }

    private Vehicle createVehicle(String plateNumber, VehicleType type) {
        if (type == null) {
            throw new IllegalArgumentException("지원하지 않는 차량 종류입니다: null");
        }
        return switch (type) {
            case CAR -> new PassengerCar(plateNumber);
            case TRUCK -> new HeavyTruck(plateNumber);
            case BUS -> new Bus(plateNumber);
            case EV -> new ElectricVehicle(plateNumber);
        };
    }

    private static String normalizePlate(String plateNumber) {
        if (plateNumber == null || plateNumber.isBlank()) {
            throw new IllegalArgumentException("차량 번호는 비어 있을 수 없습니다.");
        }
        return plateNumber.trim();
    }

    public void startServer(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        server.createContext("/api/health", exchange -> sendJson(exchange, 200, "{\"status\":\"ok\"}"));
        server.createContext("/api/zones", exchange -> {
            Map<String, Integer> summary = zoneSummary();
            int total = summary.values().stream().mapToInt(Integer::intValue).sum();
            String json = String.format(
                    """
                    {"GENERAL":%d,"LARGE":%d,"EV_CHARGING":%d,"activeCount":%d,
                     "capacity":{"GENERAL":%d,"LARGE":%d,"EV_CHARGING":%d}}
                    """,
                    summary.get("GENERAL"), summary.get("LARGE"), summary.get("EV_CHARGING"), total,
                    capacities.get(ZoneType.GENERAL), capacities.get(ZoneType.LARGE),
                    capacities.get(ZoneType.EV_CHARGING)
            );
            sendJson(exchange, 200, json);
        });
        server.createContext("/api/active-vehicles", exchange -> {
            if (!"GET".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "GET");
                sendJson(exchange, 405, "{\"error\":\"GET 요청만 지원합니다.\"}");
                return;
            }
            try {
                String filter = parseQuery(exchange.getRequestURI().getRawQuery()).getOrDefault("plateContains", "");
                String json = findActiveTickets(filter).stream()
                        .map(ParkingStoreAndServer::ticketJson)
                        .collect(Collectors.joining(",", "[", "]"));
                sendJson(exchange, 200, json);
            } catch (IllegalArgumentException e) {
                sendJson(exchange, 400, "{\"error\":\"차량 번호 검색 조건을 읽을 수 없습니다.\"}");
            }
        });
        server.createContext("/api/checkin", exchange -> {
            Map<String, String> params = parseQuery(exchange.getRequestURI().getRawQuery());
            String plate = params.get("plate");
            try {
                VehicleType type = parseType(params.get("type"));
                Ticket t = checkIn(plate, type);
                sendJson(exchange, 200, ticketJson(t));
            } catch (Exception e) {
                sendJson(exchange, 400, "{\"error\":\"" + escape(e.getMessage()) + "\"}");
            }
        });
        server.createContext("/api/checkout", exchange -> {
            Map<String, String> params = parseQuery(exchange.getRequestURI().getRawQuery());
            String plate = params.get("plate");
            try {
                DiscountKind discount = parseDiscount(params.get("discount"));
                Receipt r = checkOut(plate, discount);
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

    private static String ticketJson(Ticket ticket) {
        return String.format(
                "{\"plate\":\"%s\",\"type\":\"%s\",\"zone\":\"%s\",\"entryTime\":\"%s\"}",
                escape(ticket.plateNumber), ticket.vehicleType, ticket.zoneType, ticket.entryTime
        );
    }

    private static String escape(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder escaped = new StringBuilder();
        for (char character : text.toCharArray()) {
            if (character == '"' || character == '\\') {
                escaped.append('\\').append(character);
            } else if (character < 0x20) {
                escaped.append(String.format("\\u%04x", (int) character));
            } else {
                escaped.append(character);
            }
        }
        return escaped.toString();
    }

    public static void main(String[] args) throws IOException {
        ParkingStoreAndServer backend = new ParkingStoreAndServer();
        backend.startServer(8080);
    }
}